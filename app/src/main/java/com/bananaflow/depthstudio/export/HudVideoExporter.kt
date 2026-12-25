package com.bananaflow.depthstudio.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.bananaflow.depthstudio.core.DiveSurfacing
import com.bananaflow.depthstudio.core.ExportNaming
import com.bananaflow.depthstudio.core.KeyValueStore
import com.bananaflow.depthstudio.core.PixelSize
import com.bananaflow.depthstudio.hud.HudBitmapCache
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.floor

/** Draws the HUD of one moment (video seconds) onto a transparent canvas of the output size. */
fun interface HudFrameDrawer {
    fun draw(canvas: Canvas, videoTime: Double)

    /**
     * 1.11 (iOS 1.9, V2 item 02): the video time from which no HUD is drawn
     * (「出水後隱藏所有數據」), judged for every frame; null = never.
     */
    fun hiddenFrom(): Double? = null

    companion object {
        /** [drawer] with nothing drawn from [from] on (the drawer itself when null). */
        fun hiding(from: Double?, drawer: HudFrameDrawer): HudFrameDrawer = if (from == null) drawer else object : HudFrameDrawer {
            override fun draw(canvas: Canvas, videoTime: Double) = drawer.draw(canvas, videoTime)
            override fun hiddenFrom(): Double = from
        }
    }
}

class ExportFailure(message: String) : Exception(message)

/** A checked MP4 in the app's cache, not yet in the album. */
data class RenderedVideo(val file: File, val fileName: String, val sourceName: String?, val size: PixelSize, val summary: String)

enum class ExportStage { ENCODING, VALIDATING }

/**
 * Exports the source video in the chosen shape at the source's quality, with the HUD drawn on
 * every frame (mirrors iOS `DiveVideoExporter.exportVideo`): Media3 Transformer crops the
 * video to the output frame (centre crop, like the preview) and an overlay draws the HUD of
 * each frame's time with the same code as the preview. The audio is kept. The result is
 * saved as a new video in Movies/DepthStudio; the source is never changed.
 */
@OptIn(UnstableApi::class)
class HudVideoExporter(private val context: Context) {
    /** How often the HUD is redrawn (video seconds); values change at most every 0.1 s. */
    private val hudStep = 1.0 / 20

    /**
     * Renders and checks the MP4 in the app's cache (1.8.2: stage by stage, cancellable at any
     * point by cancelling the coroutine — the unfinished file is removed). Save it with [save].
     */
    suspend fun render(
        info: VideoInfo,
        size: PixelSize,
        drawer: HudFrameDrawer,
        store: KeyValueStore,
        onStage: (ExportStage) -> Unit,
        progress: (Double) -> Unit,
    ): RenderedVideo {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = ExportNaming.nextFileName(info.displayName, store) { name -> existsInMovies(name) || File(exportDir, name).exists() }
        val output = File(exportDir, fileName)
        output.delete()
        HudBitmapCache.clear()
        var done = false
        try {
            onStage(ExportStage.ENCODING)
            runTransformer(info, size, drawer, output, progress)
            progress(1.0)
            onStage(ExportStage.VALIDATING)
            val summary = withContext(Dispatchers.IO) { validate(output, size, info.hasAudio) }
            done = true
            return RenderedVideo(output, fileName, info.displayName, size, summary)
        } finally {
            if (!done) output.delete()
        }
    }

    /** Saves a checked MP4 as a new video in Movies/DepthStudio; the cache file is kept when this fails (重試儲存). */
    suspend fun save(video: RenderedVideo, store: KeyValueStore): Uri {
        val uri = withContext(Dispatchers.IO) { saveToMovies(video.file, video.fileName) }
        ExportNaming.recordExport(video.fileName, video.sourceName, store)
        video.file.delete()
        return uri
    }

    private suspend fun runTransformer(
        info: VideoInfo, size: PixelSize, drawer: HudFrameDrawer, output: File, progress: (Double) -> Unit,
    ) = withContext(Dispatchers.Main) {
        val overlay = HudOverlay(size, drawer, hudStep)
        val videoEffects = listOf(
            Presentation.createForWidthAndHeight(size.width, size.height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP),
            OverlayEffect(ImmutableList.of<TextureOverlay>(overlay)),
        )
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(info.uri))
            .setEffects(Effects(emptyList(), videoEffects))
            .build()
        val mime = if (ExportFrameRate.needsHevc(size.width, size.height, info.frameRate ?: 30.0)) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            val holder = ProgressHolder()
            lateinit var transformer: Transformer
            val poll = object : Runnable {
                override fun run() {
                    if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        progress(holder.progress / 100.0 * 0.98)
                    }
                    handler.postDelayed(this, 250)
                }
            }
            transformer = Transformer.Builder(context)
                .setVideoMimeType(mime)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        handler.removeCallbacks(poll)
                        if (continuation.isActive) continuation.resume(Unit)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        handler.removeCallbacks(poll)
                        if (continuation.isActive) continuation.resumeWithException(ExportFailure(describe(exportException)))
                    }
                })
                .build()
            continuation.invokeOnCancellation {
                handler.removeCallbacks(poll)
                transformer.cancel()
            }
            // HDR phone videos (HDR10+/HLG) are tone-mapped to SDR, so the export works on every
            // encoder and the HUD keeps the preview's colours.
            val composition = Composition.Builder(EditedMediaItemSequence(edited))
                .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build()
            transformer.start(composition, output.absolutePath)
            handler.post(poll)
        }
    }

    /** Checks the written file (mirrors iOS validateOutput) and describes it. */
    private fun validate(output: File, size: PixelSize, sourceHadAudio: Boolean): String {
        if (!output.exists() || output.length() < 1024) throw ExportFailure("輸出影片是空的，請再試一次。")
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.absolutePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val (dw, dh) = if (rotation % 180 != 0) h to w else w to h
            if (dw <= 0 || dh <= 0) throw ExportFailure("輸出影片無法讀取影像軌。")
            if (retriever.getFrameAtTime(0) == null) throw ExportFailure("輸出影片無法解碼首個影格。")
            val audio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            if (sourceHadAudio && !audio) throw ExportFailure("來源影片含有音訊，但輸出影片沒有保留音訊軌。")
            val note = if (dw != size.width || dh != size.height) "（裝置編碼器改用 ${dw}×${dh}）" else ""
            return "${dw}×${dh}$note"
        } finally {
            retriever.release()
        }
    }

    private fun existsInMovies(name: String): Boolean = runCatching {
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Video.Media._ID),
            "${MediaStore.Video.Media.DISPLAY_NAME} = ?", arrayOf(name), null,
        )?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    /** Saves the export as a new video in Movies/DepthStudio (the source is never touched). */
    private fun saveToMovies(file: File, name: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/DepthStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "DepthStudio").apply { mkdirs() }
                @Suppress("DEPRECATION")
                put(MediaStore.Video.Media.DATA, File(dir, name).absolutePath)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw ExportFailure("無法在相簿建立影片項目。")
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw ExportFailure("無法寫入相簿影片。")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            }
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw if (e is ExportFailure) e else ExportFailure("存入相簿失敗：${e.message}")
        }
    }

    companion object {
        fun describe(error: ExportException): String = when (error.errorCode) {
            ExportException.ERROR_CODE_DECODER_INIT_FAILED, ExportException.ERROR_CODE_DECODING_FAILED,
            ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "此裝置無法解碼這部影片的影像（${error.errorCodeName}）。"
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED, ExportException.ERROR_CODE_ENCODING_FAILED,
            ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ->
                "此裝置的編碼器無法輸出這個尺寸或影格率（${error.errorCodeName}）。請改用較小的版型或較低影格率的影片。"
            ExportException.ERROR_CODE_IO_FILE_NOT_FOUND, ExportException.ERROR_CODE_IO_NO_PERMISSION ->
                "無法讀取來源影片，請重新選擇影片。"
            else -> "輸出工作失敗：${error.errorCodeName}（${error.message ?: ""}）"
        }
    }
}

/**
 * The HUD as a Media3 overlay: a transparent bitmap of the output size, redrawn when the HUD
 * time (quantized to [step]) changes. Media3 re-uploads it when its generation id changes.
 * A failure while drawing (also running out of memory) ends the export with a message
 * instead of closing the app.
 */
@OptIn(UnstableApi::class)
private class HudOverlay(private val size: PixelSize, private val drawer: HudFrameDrawer, private val step: Double) : BitmapOverlay() {
    private var bitmap: Bitmap? = null
    private var pixels: IntBuffer? = null
    private var lastKey = Long.MIN_VALUE

    private val hiddenFrom = drawer.hiddenFrom()

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val seconds = presentationTimeUs / 1_000_000.0
        // 1.11: from the surfacing frame on (this frame's own time, not the HUD step) the
        // overlay is empty; the same bitmap is cleared once, so no memory is added.
        val key = if (DiveSurfacing.hides(seconds, hiddenFrom)) HIDDEN_KEY else floor(seconds / step).toLong()
        bitmap?.let { if (key == lastKey) return it }
        try {
            val target = bitmap ?: Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).also { bitmap = it }
            if (key == HIDDEN_KEY) {
                target.eraseColor(Color.TRANSPARENT)
                lastKey = key
                return target
            }
            target.eraseColor(Color.TRANSPARENT)
            drawer.draw(Canvas(target), key * step)
            unpremultiply(target)
            lastKey = key
            return target
        } catch (e: Throwable) {
            HudBitmapCache.clear()
            throw VideoFrameProcessingException(
                if (e is OutOfMemoryError) "記憶體不足，無法繪製 ${size.width}×${size.height} 的 HUD" else "HUD 繪製失敗：${e.message}", e,
            )
        }
    }

    /**
     * Media3's overlay shader mixes `overlay.rgb * a + video * (1 - a)` (straight alpha), but
     * Android bitmaps hold premultiplied colour and are uploaded as they are. Stores the straight
     * colour in the bitmap's memory so semi-transparent parts (glows, the HUD's opacity) are not
     * darkened in the export. Only partly transparent pixels change.
     */
    private companion object {
        const val HIDDEN_KEY = Long.MIN_VALUE + 1
    }

    private fun unpremultiply(bitmap: Bitmap) {
        val count = bitmap.width * bitmap.height
        val buffer = pixels?.takeIf { it.capacity() == count }
            ?: ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asIntBuffer().also { pixels = it }
        buffer.rewind()
        bitmap.copyPixelsToBuffer(buffer)
        for (i in 0 until count) {
            val v = buffer.get(i)
            val a = v ushr 24
            if (a == 0 || a == 255) continue
            // Memory order of ARGB_8888 is R, G, B, A: as a little-endian int, 0xAABBGGRR.
            val r = minOf(255, (v and 0xFF) * 255 / a)
            val g = minOf(255, ((v shr 8) and 0xFF) * 255 / a)
            val b = minOf(255, ((v shr 16) and 0xFF) * 255 / a)
            buffer.put(i, (a shl 24) or (b shl 16) or (g shl 8) or r)
        }
        buffer.rewind()
        bitmap.copyPixelsFromBuffer(buffer)
    }
}
