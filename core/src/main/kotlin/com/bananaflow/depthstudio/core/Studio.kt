package com.bananaflow.depthstudio.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Shape of the exported video (mirrors iOS `OutputAspect`). The source fills the frame (centre crop). */
enum class OutputAspect(val title: String) {
    ORIGINAL("原始"),
    SQUARE("1:1"),
    PORTRAIT45("4:5"),
    VERTICAL916("9:16"),
    LANDSCAPE169("16:9");

    /** Width ÷ height of the output frame. [source] is the source video's display aspect. */
    fun ratio(source: Double?): Double {
        val r = when (this) {
            ORIGINAL -> if (source != null && source.isFinite() && source > 0) source else 9.0 / 16.0
            SQUARE -> 1.0
            PORTRAIT45 -> 4.0 / 5.0
            VERTICAL916 -> 9.0 / 16.0
            LANDSCAPE169 -> 16.0 / 9.0
        }
        return r.clamp(0.4, 2.5)
    }
}

data class PixelSize(val width: Int, val height: Int)

object ExportSizing {
    const val MAXIMUM_PIXEL_COUNT = 3840.0 * 2160.0
    const val FALLBACK_PIXEL_COUNT = 1920.0 * 1080.0

    /** Output frame for the chosen shape at the source video's quality (same pixel count, at most 4K UHD). */
    fun renderSize(ratio: Double, sourceWidth: Int?, sourceHeight: Int?): PixelSize {
        val r = if (ratio.isFinite() && ratio > 0) ratio else 9.0 / 16.0
        val pixels = pixelCount(sourceWidth, sourceHeight)
        return PixelSize(multipleOf8(sqrt(pixels * r)), multipleOf8(sqrt(pixels / r)))
    }

    fun pixelCount(width: Int?, height: Int?): Double {
        if (width == null || height == null || width < 16 || height < 16) return FALLBACK_PIXEL_COUNT
        return min(MAXIMUM_PIXEL_COUNT, width.toDouble() * height)
    }

    /** 「4K」「1080P」…: the quality class of an output frame. */
    fun qualityLabel(size: PixelSize): String {
        val pixels = size.width.toDouble() * size.height
        if (pixels >= 3840 * 2160 * 0.97) return "4K"
        if (pixels >= 2560 * 1440 * 0.97) return "2K"
        if (pixels >= 1920 * 1080 * 0.97) return "1080P"
        if (pixels >= 1280 * 720 * 0.97) return "720P"
        return "${min(size.width, size.height)}P"
    }

    private fun multipleOf8(value: Double): Int = max(16, (value / 8).roundedAway().toInt() * 8)
}

/** Centre snapping while dragging a HUD field (positions are % of the stage). */
object HUDSnapping {
    const val CENTER = 50.0
    /** The same pull in every output shape: a fixed distance on the screen (1.7). */
    const val THRESHOLD_POINTS = 6.0

    fun snap(x: Double, y: Double, verticalOffset: Double, others: List<HUDPoint>, width: Double, height: Double): HUDPoint {
        val tx = THRESHOLD_POINTS / max(1.0, width) * 100
        val ty = THRESHOLD_POINTS / max(1.0, height) * 100
        var nx = x
        var ny = y
        var snappedX = false
        var snappedY = false
        if (abs(nx - CENTER) < tx) { nx = CENTER; snappedX = true }
        if (abs(ny + verticalOffset - CENTER) < ty) { ny = CENTER - verticalOffset; snappedY = true }
        for (other in others) {
            if (!snappedX && abs(nx - other.x) < tx) { nx = other.x; snappedX = true }
            if (!snappedY && abs(ny - other.y) < ty) { ny = other.y; snappedY = true }
        }
        return HUDPoint(nx.clamp(1.0, 99.0), ny.clamp(1.0, 99.0))
    }

    fun isCentered(value: Double): Boolean = abs(value - CENTER) < 0.001
}

object HUDDragTuning {
    /** Extra touch area (dp) around small text fields. */
    const val HIT_PADDING = 18f
    /** Seconds between saves of the position while dragging. */
    const val SAVE_INTERVAL = 0.12
    /** Large fields that need no extra touch area. */
    val largeIds = setOf("profileBlock", "depthGauge")
}

object HUDMetrics {
    /** HUD sizes scale with the frame's short side. */
    fun unit(width: Double, height: Double): Double = max(1.0, min(width, height))

    /** One preview "point" at the reference stage width of 360. */
    fun point(unit: Double): Double = unit / 360
}

object StudioFormat {
    fun clock(seconds: Double): String {
        val value = max(0, if (seconds.isFinite()) floor(seconds).toInt() else 0)
        return "${(value / 60).twoDigits()}:${(value % 60).twoDigits()}"
    }

    /** "45 秒" / "2 分 05 秒". */
    fun duration(seconds: Double): String {
        val total = max(0, seconds.roundedAway().toInt())
        if (total < 60) return "$total 秒"
        return "${total / 60} 分 ${(total % 60).twoDigits()} 秒"
    }
}

/** Progress text with a time-remaining estimate for an export. */
class ExportProgressClock(private val startedAtMillis: Long = System.currentTimeMillis()) {
    fun label(progress: Double, nowMillis: Long = System.currentTimeMillis()): String {
        val p = progress.clamp(0.0, 1.0)
        val percent = floor(p * 100).toInt()
        if (p >= 0.995) return "輸出進度 $percent%，正在檢查輸出影片…"
        val elapsed = (nowMillis - startedAtMillis) / 1000.0
        if (p < 0.02 || elapsed < 2) return "輸出進度 $percent%，正在估算剩餘時間…"
        val remaining = elapsed * (1 - p) / p
        return "輸出進度 $percent%，預估剩餘 ${StudioFormat.duration(remaining)}"
    }
}

object ExportHelp {
    const val DEFAULT_INFO = "依來源影片畫質輸出 MP4（4K 來源輸出 4K、1080P 來源輸出 1080P）；完成後另存為新的相簿影片，原始影片不變。"
}

/** A small key-value store (SharedPreferences on the phone, a map in tests). */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

class MemoryStore : KeyValueStore {
    private val map = HashMap<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) { map[key] = value }
    override fun remove(key: String) { map.remove(key) }
}
