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
        /**
         * Reads the video's size, rotation, length, frame rate and audio in one pass over the
         * file's header (MediaExtractor on one file descriptor), falling back to
         * MediaMetadataRetriever only for what the header did not give. Nothing is decoded and
         * the file is not copied, so a large 4K file loads as fast as a small one.
         */
        fun load(context: Context, uri: Uri): VideoInfo? {
            val fromExtractor = runCatching { readWithExtractor(context, uri) }.getOrNull()
            val info = if (fromExtractor != null && fromExtractor.width > 0 && fromExtractor.height > 0 && fromExtractor.durationSeconds > 0) {
                fromExtractor
            } else {
                runCatching { readWithRetriever(context, uri, fromExtractor) }.getOrNull() ?: fromExtractor
            }
            return info?.takeIf { it.width > 0 && it.height > 0 }
        }

        private fun readWithExtractor(context: Context, uri: Uri): VideoInfo? {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            descriptor.use { pfd ->
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(pfd.fileDescriptor)
                    var video: MediaFormat? = null
                    var hasAudio = false
                    for (i in 0 until extractor.trackCount) {
                        val format = extractor.getTrackFormat(i)
                        val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                        if (mime.startsWith("video/") && video == null) video = format
                        if (mime.startsWith("audio/")) hasAudio = true
                    }
                    val format = video ?: return null
                    val w = format.intOrNull(MediaFormat.KEY_WIDTH) ?: 0
                    val h = format.intOrNull(MediaFormat.KEY_HEIGHT) ?: 0
                    val rotation = format.intOrNull(MediaFormat.KEY_ROTATION) ?: 0
                    val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                    val rotated = rotation % 180 != 0
                    return VideoInfo(
                        uri = uri,
                        displayName = displayName(context, uri),
                        width = if (rotated) h else w,
                        height = if (rotated) w else h,
                        durationSeconds = durationUs / 1_000_000.0,
                        frameRate = frameRateOf(format),
                        hasAudio = hasAudio,
                    )
                } finally {
                    extractor.release()
                }
            }
        }

        private fun readWithRetriever(context: Context, uri: Uri, partial: VideoInfo?): VideoInfo? {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val duration = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
                val audio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                val rotated = rotation % 180 != 0
                return VideoInfo(
                    uri = uri,
                    displayName = partial?.displayName ?: displayName(context, uri),
                    width = if (rotated) h else w,
                    height = if (rotated) w else h,
                    durationSeconds = duration,
                    frameRate = partial?.frameRate,
                    hasAudio = audio || partial?.hasAudio == true,
                )
            } finally {
                retriever.release()
            }
        }

        fun displayName(context: Context, uri: Uri): String? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment

        private fun MediaFormat.intOrNull(key: String): Int? =
            if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

        private fun frameRateOf(format: MediaFormat): Double? {
            if (!format.containsKey(MediaFormat.KEY_FRAME_RATE)) return null
            return runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble() }
                .recoverCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble() }
                .getOrNull()
        }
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
