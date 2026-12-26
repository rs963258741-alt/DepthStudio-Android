package com.bananaflow.depthstudio.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 1.11 (iOS 1.9, V2 item 01): the depth chart's own width and height.
 *
 * The chart box is stored per item in [HUDTransform.width] / [HUDTransform.height] as fractions
 * of the frame's width and height, before the HUD's 字體大小 and the item's 大小 (the uniform
 * scale, which keeps the ratio). Settings saved before have neither: the chart keeps the size
 * it always had (0.91 × 0.18 of the frame), so its shown size is the old one and the old 大小
 * is not applied twice. Only the box changes: texts keep their size and the marker stays
 * round; depths, times and speeds are not touched. (Mirrors iOS `DepthProfileBox`.)
 */
object DepthProfileBox {
    const val DEFAULT_WIDTH = 0.91
    const val DEFAULT_HEIGHT = 0.18
    /** One side may shrink to half of its default and grow to three times it. */
    const val MINIMUM_FACTOR = 0.5
    const val MAXIMUM_FACTOR = 3.0
    val widthRange = (DEFAULT_WIDTH * MINIMUM_FACTOR)..(DEFAULT_WIDTH * MAXIMUM_FACTOR)
    val heightRange = (DEFAULT_HEIGHT * MINIMUM_FACTOR)..(DEFAULT_HEIGHT * MAXIMUM_FACTOR)

    fun clampedWidth(value: Double): Double =
        if (value.isFinite()) value.clamp(widthRange.start, widthRange.endInclusive) else DEFAULT_WIDTH

    fun clampedHeight(value: Double): Double =
        if (value.isFinite()) value.clamp(heightRange.start, heightRange.endInclusive) else DEFAULT_HEIGHT

    /** Width and height fractions of a transform (the defaults when not set), within range. */
    fun fractions(transform: HUDTransform?): Pair<Double, Double> =
        clampedWidth(transform?.width ?: DEFAULT_WIDTH) to clampedHeight(transform?.height ?: DEFAULT_HEIGHT)

    /** The chart's unscaled size in a frame (before 字體大小 × 大小). */
    fun size(transform: HUDTransform?, frameWidth: Double, frameHeight: Double): Pair<Double, Double> {
        val (w, h) = fractions(transform)
        return frameWidth * w to frameHeight * h
    }

    /** The default chart size: the label column and the time row keep it when the box is stretched. */
    fun reference(frameWidth: Double, frameHeight: Double): Pair<Double, Double> =
        frameWidth * DEFAULT_WIDTH to frameHeight * DEFAULT_HEIGHT
}

/** Handles of a resizable HUD box: edge midpoints change one side, corners keep the ratio. */
enum class HUDResizeHandle(val dx: Int, val dy: Int, val title: String) {
    LEFT(-1, 0, "左邊（調整寬度）"),
    RIGHT(1, 0, "右邊（調整寬度）"),
    TOP(0, -1, "上邊（調整高度）"),
    BOTTOM(0, 1, "下邊（調整高度）"),
    TOP_LEFT(-1, -1, "左上角（等比例）"),
    TOP_RIGHT(1, -1, "右上角（等比例）"),
    BOTTOM_LEFT(-1, 1, "左下角（等比例）"),
    BOTTOM_RIGHT(1, 1, "右下角（等比例）");

    val isCorner: Boolean get() = dx != 0 && dy != 0
}

data class HUDVector(val x: Double, val y: Double)

data class HUDResizeResult(val width: Double, val height: Double, val centerShift: HUDVector, val scaleFactor: Double)

/** Pure geometry of the handles (mirrors iOS `HUDResize`); sizes and moves in screen pixels. */
object HUDResize {
    /** A screen translation in the box's own axes (the box is rotated clockwise by [degrees]). */
    fun local(tx: Double, ty: Double, degrees: Double): HUDVector {
        val a = degrees * PI / 180
        return HUDVector(tx * cos(a) + ty * sin(a), -tx * sin(a) + ty * cos(a))
    }

    /** A vector in the box's own axes on screen. */
    fun screen(x: Double, y: Double, degrees: Double): HUDVector {
        val a = degrees * PI / 180
        return HUDVector(x * cos(a) - y * sin(a), x * sin(a) + y * cos(a))
    }

    /**
     * Dragging [handle] by a screen translation from a box of shown size. Edges: one side
     * follows the finger, the opposite side stays, within min…max (never past the opposite
     * side, never zero). Corners: the ratio stays; the factor is kept within [factorRange].
     */
    fun resize(
        handle: HUDResizeHandle, width: Double, height: Double, rotationDegrees: Double, tx: Double, ty: Double,
        minWidth: Double, minHeight: Double, maxWidth: Double, maxHeight: Double,
        factorRange: ClosedFloatingPointRange<Double> = 0.0..Double.MAX_VALUE,
    ): HUDResizeResult {
        if (width <= 0 || height <= 0) return HUDResizeResult(width, height, HUDVector(0.0, 0.0), 1.0)
        val move = local(tx, ty, rotationDegrees)
        var w = width
        var h = height
        var factor = 1.0
        if (handle.isCorner) {
            // The corner's new place, projected on the box's diagonal: the same ratio.
            val targetW = width + handle.dx * move.x
            val targetH = height + handle.dy * move.y
            factor = ((targetW * width + targetH * height) / (width * width + height * height))
                .clamp(factorRange.start, factorRange.endInclusive)
            factor = max(factor, 0.01)
            w = width * factor
            h = height * factor
        } else if (handle.dx != 0) {
            w = (width + handle.dx * move.x).clamp(minWidth, maxWidth)
        } else {
            h = (height + handle.dy * move.y).clamp(minHeight, maxHeight)
        }
        val shift = screen((w - width) / 2 * handle.dx, (h - height) / 2 * handle.dy, rotationDegrees)
        return HUDResizeResult(w, h, shift, factor)
    }

    /** The handle's place on screen for a box centred at (cx, cy). */
    fun point(handle: HUDResizeHandle, cx: Double, cy: Double, width: Double, height: Double, rotationDegrees: Double): HUDVector {
        val offset = screen(width / 2 * handle.dx, height / 2 * handle.dy, rotationDegrees)
        return HUDVector(cx + offset.x, cy + offset.y)
    }

    /** The four corners of a rotated box. */
    fun corners(cx: Double, cy: Double, width: Double, height: Double, rotationDegrees: Double): List<HUDVector> =
        listOf(HUDResizeHandle.TOP_LEFT, HUDResizeHandle.TOP_RIGHT, HUDResizeHandle.BOTTOM_RIGHT, HUDResizeHandle.BOTTOM_LEFT)
            .map { point(it, cx, cy, width, height, rotationDegrees) }
}

/** The depth chart's new size and place after dragging one of its handles, in settings terms. */
class DepthProfileResize(
    val frameWidth: Double, val frameHeight: Double, val fontScale: Double,
    val start: HUDTransform, val startPoint: HUDPoint,
) {
    private val k: Double get() = fontScale * start.scale

    /** Shown size at the start (fractions × frame × 字體大小 × 大小). */
    val startShownSize: Pair<Double, Double>
        get() {
            val (w, h) = DepthProfileBox.size(start, frameWidth, frameHeight)
            return w * k to h * k
        }

    fun apply(handle: HUDResizeHandle, tx: Double, ty: Double): Pair<HUDTransform, HUDPoint> {
        if (frameWidth <= 0 || frameHeight <= 0 || fontScale <= 0 || start.scale <= 0) return start to startPoint
        val (w, h) = startShownSize
        val result = HUDResize.resize(
            handle, w, h, start.rotation, tx, ty,
            minWidth = frameWidth * DepthProfileBox.widthRange.start * k,
            minHeight = frameHeight * DepthProfileBox.heightRange.start * k,
            maxWidth = frameWidth * DepthProfileBox.widthRange.endInclusive * k,
            maxHeight = frameHeight * DepthProfileBox.heightRange.endInclusive * k,
            factorRange = (SCALE_MIN / start.scale)..(SCALE_MAX / start.scale),
        )
        val transform = when {
            // The stored box stays; the uniform scale grows or shrinks it with its ratio.
            handle.isCorner -> start.copy(scale = (start.scale * result.scaleFactor).clamp(SCALE_MIN, SCALE_MAX))
            handle.dx != 0 -> start.copy(width = DepthProfileBox.clampedWidth(result.width / (frameWidth * k)))
            else -> start.copy(height = DepthProfileBox.clampedHeight(result.height / (frameHeight * k)))
        }
        val point = HUDPoint(
            startPoint.x + result.centerShift.x / frameWidth * 100,
            startPoint.y + result.centerShift.y / frameHeight * 100,
        )
        return transform to point
    }

    companion object {
        /** Range of 「項目大小」. */
        const val SCALE_MIN = 0.3
        const val SCALE_MAX = 3.0

        /** Two-finger pinch on the chart: the ratio stays, within 30–300 %. */
        fun pinch(start: HUDTransform, factor: Double): HUDTransform =
            if (!factor.isFinite() || factor <= 0) start else start.copy(scale = (start.scale * factor).clamp(SCALE_MIN, SCALE_MAX))
    }
}

/**
 * 1.11 (iOS 1.9, V2 item 03): the Instagram Reels safe area, to keep the HUD clear of the Reels
 * title at the top, the buttons on the right and the account name and caption at the bottom.
 *
 * 1.11.1 (iOS 1.9.1): what Instagram covers on an ordinary (not ad) 9:16 Reel, in pixels of a
 * 1080 × 1920 frame. The free area is an L: the like / comment / share buttons only start about
 * halfway down, so the upper part is almost the full width. These are the strictest of the
 * measured layouts (Instagram publishes none; Meta's 14 % / 35 % / 6 % rectangle, used in 1.11.0,
 * is its rule for ads). Left and right also cover the sides a taller phone crops. Same numbers as
 * iOS and the web. The guide, its mask and the orange outlines are editing aids only, never in
 * the export.
 */
object ReelsSafeArea {
    const val TOP_MARGIN = 250.0 / 1920
    const val BOTTOM_MARGIN = 420.0 / 1920
    const val LEFT_MARGIN = 70.0 / 1080
    const val RIGHT_MARGIN = 55.0 / 1080
    /** The column of buttons at the lower right: its width and where it starts. */
    const val RAIL_WIDTH = 200.0 / 1080
    const val RAIL_TOP = 860.0 / 1920
    const val RATIO = 9.0 / 16.0
    /** The orange of the outlines (iOS `warningColor`). */
    val WARNING_COLOR = HUDColor(1.0, 0.58, 0.10)

    const val TITLE = "顯示 Reels 安全區"
    const val OTHER_RATIO_HINT = "Reels 安全區適用 9:16 直式畫面；請把輸出版型選為 9:16 或使用直式影片。不會自動裁切或改變輸出尺寸。"

    /** True for a 9:16 frame (within 1 %). */
    fun applies(ratio: Double): Boolean = ratio.isFinite() && abs(ratio - RATIO) <= RATIO * 0.01

    data class Area(val left: Double, val top: Double, val right: Double, val bottom: Double)

    /** The outer rectangle; the button column ([notch]) is cut out of its lower right corner. */
    fun rect(width: Double, height: Double): Area =
        Area(width * LEFT_MARGIN, height * TOP_MARGIN, width * (1 - RIGHT_MARGIN), height * (1 - BOTTOM_MARGIN))

    /** The inner corner of the L: right of `x` and below `y` are Instagram's buttons. */
    fun notch(width: Double, height: Double): HUDVector = HUDVector(width * (1 - RAIL_WIDTH), height * RAIL_TOP)

    /** The L's six corners, clockwise from the top left. */
    fun outline(width: Double, height: Double): List<HUDVector> {
        val area = rect(width, height)
        val inner = notch(width, height)
        return listOf(
            HUDVector(area.left, area.top), HUDVector(area.right, area.top), HUDVector(area.right, inner.y),
            inner, HUDVector(inner.x, area.bottom), HUDVector(area.left, area.bottom),
        )
    }

    /** True when the whole rotated box is inside the L ([slack] for rounding). */
    fun contains(
        cx: Double, cy: Double, width: Double, height: Double, rotationDegrees: Double,
        frameWidth: Double, frameHeight: Double, slack: Double = 0.5,
    ): Boolean {
        val area = rect(frameWidth, frameHeight)
        val corners = HUDResize.corners(cx, cy, width, height, rotationDegrees)
        if (!corners.all {
                it.x >= area.left - slack && it.x <= area.right + slack && it.y >= area.top - slack && it.y <= area.bottom + slack
            }) return false
        // The part of the box right of the notch (its corners, and where its edges cross) must be above it.
        val inner = notch(frameWidth, frameHeight)
        val x = inner.x + slack
        val y = inner.y + slack
        return corners.indices.all { i ->
            val p = corners[i]
            val q = corners[(i + 1) % corners.size]
            !(p.x > x && p.y > y) && ((p.x > x) == (q.x > x) || p.y + (q.y - p.y) * (x - p.x) / (q.x - p.x) <= y)
        }
    }
}

/**
 * 1.11 (iOS 1.9, V2 item 02): the surfacing of the dive the HUD shows, for 「出水後隱藏所有數據」.
 *
 * Watch log: the surfacing of the selected dive in log time, turned into video time by the
 * current sync — never the raw watch time or the file's last sample. Manual nodes: the
 * 「回到水面」 node. No reliable end: null (the HUD keeps showing and 03 says so). The HUD is
 * hidden from that time on, frame by frame, in the preview and the export alike. (Mirrors iOS
 * `DiveSurfacing`.)
 */
object DiveSurfacing {
    const val SURFACE_DEPTH = DiveLogLandmarks.SURFACE_DEPTH
    /** The shallow stretch must last this long, unless the log ends in it (suggested value). */
    const val HOLD_SECONDS = 1.0
    /** A dive needs a real descent first (the dive split's start depth). */
    const val DESCENT_DEPTH = DiveSessionSplitter.START_DEPTH
    const val FRAME_TOLERANCE = 1e-6

    const val SWITCH_TITLE = "出水後隱藏所有數據"
    const val UNKNOWN_MESSAGE = "尚未確認出水時間，請檢查同步或出水節點"

    /**
     * After a descent to at least 1.2 m and the deepest point: the first sample at 0.5 m or
     * shallower whose shallow stretch lasts at least 1 s or reaches the end of the log. Gaps
     * are not filled in: only recorded samples count.
     */
    fun logTime(unsorted: List<DiveSample>): Double? {
        val samples = unsorted.filter { it.elapsedSeconds.isFinite() && it.depthMeters.isFinite() }.sortedBy { it.elapsedSeconds }
        if (samples.size < 2) return null
        val deepest = samples.maxOf { it.depthMeters }
        if (deepest < DESCENT_DEPTH) return null
        var index = samples.indexOfFirst { it.depthMeters >= deepest } + 1
        while (index < samples.size) {
            if (samples[index].depthMeters > SURFACE_DEPTH) {
                index += 1
                continue
            }
            var last = index
            while (last + 1 < samples.size && samples[last + 1].depthMeters <= SURFACE_DEPTH) last += 1
            if (last == samples.size - 1 || samples[last].elapsedSeconds - samples[index].elapsedSeconds >= HOLD_SECONDS - FRAME_TOLERANCE) {
                return samples[index].elapsedSeconds
            }
            index = last + 1
        }
        return null
    }

    /** The watch log's surfacing in video time through [sync] (data time = video time + offset). */
    fun videoTime(samples: List<DiveSample>, sync: TimelineSync): Double? = logTime(samples)?.let { it - sync.offsetSeconds }

    /** True when a frame at [time] is hidden by a surfacing at [hiddenFrom]. */
    fun hides(time: Double, hiddenFrom: Double?): Boolean =
        hiddenFrom != null && time.isFinite() && hiddenFrom.isFinite() && time >= hiddenFrom - FRAME_TOLERANCE

    /** "01:12.000" (a time before the video starts gets "−"). */
    fun clock(seconds: Double): String {
        val millis = Math.round(abs(seconds) * 1000)
        val sign = if (seconds < -0.0005) "−" else ""
        return sign + "%02d:%02d.%03d".format(millis / 60000, (millis / 1000) % 60, millis % 1000)
    }
}
