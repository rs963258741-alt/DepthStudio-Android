package com.bananaflow.depthstudio.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.bananaflow.depthstudio.core.GrayFrame
import com.bananaflow.depthstudio.core.MotionAccumulator
import com.bananaflow.depthstudio.core.PoolMotionSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.max

/**
 * On-device estimate of how the swimmer's speed varies (泳池平潛 V1.1, mirrors iOS
 * `PoolMotionAnalyzer`): frames between the start and finish marks are sampled and compared
 * pair by pair ([com.bananaflow.depthstudio.core.FrameMotion]). Only the signal's shape is
 * used; each segment keeps the distance of its marks.
 */
class PoolMotionAnalyzer(private val context: Context, private val uri: Uri, private val startTime: Double, private val endTime: Double) {
    class AnalysisException(message: String) : Exception(message)

    private val sampleRate = 5.0
    private val frameWidth = 160

    suspend fun analyze(progress: (Double) -> Unit): PoolMotionSignal = withContext(Dispatchers.Default) {
        if (!(endTime > startTime) || startTime < 0) throw AnalysisException("請先標記出發與結束出水時間，再進行 AI 分析。")
        val count = max(2, ceil((endTime - startTime) * sampleRate).toInt() + 1)
        val step = (endTime - startTime) / (count - 1)
        val accumulator = MotionAccumulator()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            for (i in 0 until count) {
                coroutineContext.ensureActive()
                val time = startTime + i * step
                val bitmap = retriever.getFrameAtTime((time * 1_000_000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)
                accumulator.add(bitmap?.let { gray(it) }, time)
                bitmap?.recycle()
                withContext(Dispatchers.Main) { progress((i + 1).toDouble() / count) }
            }
        } finally {
            retriever.release()
        }
        accumulator.signal() ?: throw AnalysisException("無法分析影片影格（${accumulator.failureReason}）。")
    }

    private fun gray(source: Bitmap): GrayFrame {
        val height = max(16, (frameWidth * source.height / max(1, source.width)) / 8 * 8)
        val scaled = Bitmap.createScaledBitmap(source, frameWidth, height, true)
        val pixels = IntArray(frameWidth * height)
        scaled.getPixels(pixels, 0, frameWidth, 0, 0, frameWidth, height)
        if (scaled !== source) scaled.recycle()
        val luma = IntArray(pixels.size) { i ->
            val p = pixels[i]
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        return GrayFrame(frameWidth, height, luma)
    }
}
