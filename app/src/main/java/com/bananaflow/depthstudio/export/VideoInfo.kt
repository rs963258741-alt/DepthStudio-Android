package com.bananaflow.depthstudio.export

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns

/** What the app needs to know about the imported video (display size after rotation). */
data class VideoInfo(
    val uri: Uri,
    val displayName: String?,
    val width: Int,
    val height: Int,
    val durationSeconds: Double,
    val frameRate: Double?,
    val hasAudio: Boolean,
) {
    val aspect: Double get() = if (height > 0) width.toDouble() / height else 9.0 / 16.0
    val frameDuration: Double get() = 1.0 / (frameRate?.takeIf { it >= 1 } ?: 30.0)

    companion object {
        fun load(context: Context, uri: Uri): VideoInfo? = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val duration = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
                val audio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                val rotated = rotation % 180 != 0
                VideoInfo(
                    uri = uri,
                    displayName = displayName(context, uri),
                    width = if (rotated) h else w,
                    height = if (rotated) w else h,
                    durationSeconds = duration,
                    frameRate = frameRate(context, uri),
                    hasAudio = audio,
                )
            } finally {
                retriever.release()
            }
        }.getOrNull()?.takeIf { it.width > 0 && it.height > 0 }

        fun displayName(context: Context, uri: Uri): String? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment

        private fun frameRate(context: Context, uri: Uri): Double? = runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (!mime.startsWith("video/")) continue
                    if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        return@runCatching runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble() }
                            .getOrElse { format.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble() }
                    }
                }
                null
            } finally {
                extractor.release()
            }
        }.getOrNull()
    }
}

/** Frame rate and codec of an export (mirrors iOS `ExportFrameRate`). */
object ExportFrameRate {
    private const val LARGE_OUTPUT_PIXELS = 2_500_000.0
    private const val H264_MACROBLOCKS_PER_SECOND = 522_240.0

    fun maximumFrameRate(width: Int, height: Int): Double = if (width.toDouble() * height > LARGE_OUTPUT_PIXELS) 60.0 else 120.0

    /** HEVC where H.264 cannot carry this size at this rate (4K above 30 fps). */
    fun needsHevc(width: Int, height: Int, frameRate: Double): Boolean {
        val rate = minOf(frameRate, maximumFrameRate(width, height))
        val macroblocks = kotlin.math.ceil(width / 16.0) * kotlin.math.ceil(height / 16.0)
        return rate > 30.5 && macroblocks * rate > H264_MACROBLOCKS_PER_SECOND
    }

    /** 「59.94 FPS」, 「60 FPS」. */
    fun label(framesPerSecond: Double): String {
        val rounded = Math.round(framesPerSecond * 100) / 100.0
        return if (rounded == Math.rint(rounded)) "${rounded.toInt()} FPS" else String.format(java.util.Locale.US, "%.2f FPS", rounded)
    }
}
