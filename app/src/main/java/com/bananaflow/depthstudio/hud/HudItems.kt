package com.bananaflow.depthstudio.hud

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.bananaflow.depthstudio.core.DiveReading
import com.bananaflow.depthstudio.core.DiveSample
import com.bananaflow.depthstudio.core.HUDColor
import com.bananaflow.depthstudio.core.HUDItemStyle
import com.bananaflow.depthstudio.core.HUDMetrics
import com.bananaflow.depthstudio.core.PoolFormat
import com.bananaflow.depthstudio.core.PoolReading
import com.bananaflow.depthstudio.core.PoolTimeline
import com.bananaflow.depthstudio.core.fixed
import com.bananaflow.depthstudio.core.roundedAway
import com.bananaflow.depthstudio.core.twoDigits
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Builders of the HUD fields (mirrors iOS HUDLayerFactory / HUDTextView / charts / DepthGauge). */
object HudItems {
    private fun glowOf(style: HUDItemStyle, base: Double, radius: Double, point: Double) =
        HudShadow(style.glow(HUDColor.CYAN).withAlpha(style.glowOpacity(base)), (radius * point).toFloat())

    private fun itemShadows(style: HUDItemStyle, point: Double, darkShadow: Boolean = false, groupGlow: HudShadow? = null): List<HudShadow> =
        listOfNotNull(style.dropShadowSpec(point), if (darkShadow) darkShadowSpec(point) else null, groupGlow)

    /**
     * One text field (HUDTextView / HUDLayerFactory.textItem). With [unitLabel] the unit sits
     * on the value's baseline at its bottom right, in its own look, as part of the same field.
     */
    fun text(
        id: String, text: String, look: HudTextLook, style: HUDItemStyle, unit: Double,
        unitLabel: String? = null, unitLook: HudTextLook = HudTextLook.unitLetter,
    ): HudItem {
        val point = HUDMetrics.point(unit)
        val valuePaint = look.paint(unit)
        val unitPaint = unitLook.paint(unit)
        val valueWidth = valuePaint.measureText(text)
        val gapWidth = if (unitLabel != null) unitPaint.measureText(" ") else 0f
        val unitWidth = if (unitLabel != null) unitPaint.measureText(unitLabel) else 0f
        val lineWidth = valueWidth + gapWidth + unitWidth
        val height = valuePaint.lineHeight()
        val valueGlow = glowOf(style, look.glow, look.glowRadius, point)
        val unitGlow = glowOf(style, unitLook.glow, unitLook.glowRadius, point)
        return HudItem(id, lineWidth, height, itemShadows(style, point, look.darkShadow),
            key = "$text|$look|$style|$unit|$unitLabel|$unitLook") { canvas ->
            val baseline = valuePaint.baselineCentered(0f)
            val left = -lineWidth / 2
            valuePaint.textAlign = Paint.Align.LEFT
            valuePaint.color = style.text(look.color).argb
            valuePaint.setShadowLayer(valueGlow.radius.coerceAtLeast(0.01f), 0f, 0f, valueGlow.color)
            canvas.drawText(text, left, baseline, valuePaint)
            if (unitLabel != null) {
                unitPaint.textAlign = Paint.Align.LEFT
                unitPaint.color = style.text(unitLook.color).argb
                unitPaint.setShadowLayer(unitGlow.radius.coerceAtLeast(0.01f), 0f, 0f, unitGlow.color)
                canvas.drawText(unitLabel, left + valueWidth + gapWidth, baseline, unitPaint)
            }
        }
    }

    /**
     * A value with its label as one block (HUDLabeledValueView): centred, one above the other.
     * With [unitLabel] the value line is "value unit" (the unit on the value's baseline at its
     * bottom right, in [unitLook]), so value, unit and label move together.
     */
    fun labeled(
        id: String, value: String, look: HudTextLook, label: String, labelLook: HudTextLook,
        labelFirst: Boolean, style: HUDItemStyle, unit: Double,
        unitLabel: String? = null, unitLook: HudTextLook = HudTextLook.unitLetter,
    ): HudItem {
        val point = HUDMetrics.point(unit)
        val valuePaint = look.paint(unit)
        val labelPaint = labelLook.paint(unit)
        val unitPaint = unitLook.paint(unit)
        val labelHeight = labelPaint.lineHeight()
        val valueHeight = valuePaint.lineHeight()
        val gap = (unit * 0.006).toFloat()
        val height = labelHeight + gap + valueHeight
        val valueWidth = valuePaint.measureText(value)
        val unitGap = if (unitLabel != null) unitPaint.measureText(" ") else 0f
        val unitWidth = if (unitLabel != null) unitPaint.measureText(unitLabel) else 0f
        val lineWidth = valueWidth + unitGap + unitWidth
        val width = max(lineWidth, labelPaint.measureText(label))
        val labelCenter = if (labelFirst) labelHeight / 2 else valueHeight + gap + labelHeight / 2
        val valueCenter = if (labelFirst) labelHeight + gap + valueHeight / 2 else valueHeight / 2
        val valueGlow = glowOf(style, look.glow, look.glowRadius, point)
        val unitGlow = glowOf(style, unitLook.glow, unitLook.glowRadius, point)
        return HudItem(id, width, height, itemShadows(style, point, look.darkShadow),
            key = "$value|$look|$label|$labelLook|$labelFirst|$style|$unit|$unitLabel|$unitLook") { canvas ->
            val top = -height / 2
            HudDraw.centeredText(canvas, label, 0f, top + labelCenter, labelPaint, style.text(labelLook.color).argb,
                glowOf(style, labelLook.glow, labelLook.glowRadius, point))
            if (unitLabel == null) {
                HudDraw.centeredText(canvas, value, 0f, top + valueCenter, valuePaint, style.text(look.color).argb, valueGlow)
            } else {
                val baseline = valuePaint.baselineCentered(top + valueCenter)
                val left = -lineWidth / 2
                valuePaint.textAlign = Paint.Align.LEFT
                valuePaint.color = style.text(look.color).argb
                valuePaint.setShadowLayer(valueGlow.radius.coerceAtLeast(0.01f), 0f, 0f, valueGlow.color)
                canvas.drawText(value, left, baseline, valuePaint)
                unitPaint.textAlign = Paint.Align.LEFT
                unitPaint.color = style.text(unitLook.color).argb
                unitPaint.setShadowLayer(unitGlow.radius.coerceAtLeast(0.01f), 0f, 0f, unitGlow.color)
                canvas.drawText(unitLabel, left + valueWidth + unitGap, baseline, unitPaint)
            }
        }
    }

    /** Flag + name + type (CWTB / DYNB …) as one group (HUDIdentityView). */
    fun identity(
        name: String, type: String, flag: Bitmap?, identityScale: Double, style: HUDItemStyle, unit: Double,
    ): HudItem {
        val point = HUDMetrics.point(unit)
        val scale = identityScale
        val nameSize = max(11 * point, unit * 0.036 * scale).toFloat()
        val typeSize = max(10 * point, unit * 0.034 * scale).toFloat()
        val spacing = max(5 * point, unit * 0.012).toFloat()
        val flagHeight = max(12 * point, unit * 0.040 * scale).toFloat()
        val typeTracking = (0.8 * point).toFloat()
        val typePadding = (5 * point).toFloat()
        val separatorWidth = max(0.5, point).toFloat()
        val namePaint = textPaint(nameSize, 800, HudFontDesign.ROUNDED)
        val typePaint = textPaint(typeSize, 900, HudFontDesign.ROUNDED, tracking = typeTracking)
        val displayName = name.ifEmpty { "name" }
        val nameWidth = namePaint.measureText(displayName) + 2
        val typeWidth = typePaint.measureText(type) + 2
        val flagWidth = flag?.let { flagHeight * it.width / max(1, it.height) } ?: 0f
        val height = maxOf(flagHeight, namePaint.lineHeight(), typePaint.lineHeight())
        var width = nameWidth + spacing + typePadding + typeWidth
        if (flagWidth > 0) width += flagWidth + spacing
        val typeColor = style.text(HUDColor.CYAN)
        val glow = glowOf(style, 0.6, 7.0, point)
        return HudItem("identityGroup", width, height, itemShadows(style, point, groupGlow = glow),
            key = "$displayName|$type|${flag?.let { System.identityHashCode(it) }}|$identityScale|$style|$unit") { canvas ->
            var x = -width / 2
            if (flag != null) {
                val rect = RectF(x, -flagHeight / 2, x + flagWidth, flagHeight / 2)
                canvas.save()
                canvas.clipPath(HudDraw.roundRect(rect, point.toFloat()))
                canvas.drawBitmap(flag, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                canvas.restore()
                x += flagWidth + spacing
            }
            namePaint.color = style.text(HUDColor.WHITE).argb
            namePaint.textAlign = Paint.Align.LEFT
            canvas.drawText(displayName, x, namePaint.baselineCentered(0f), namePaint)
            x += nameWidth + spacing
            val separator = HudDraw.stroke(typeColor.copy(alpha = typeColor.alpha * 0.55).argb, separatorWidth, round = false)
            canvas.drawLine(x, -height / 2 + 2 * point.toFloat(), x, height / 2 - 2 * point.toFloat(), separator)
            typePaint.color = typeColor.argb
            typePaint.textAlign = Paint.Align.LEFT
            canvas.drawText(type, x + typePadding, typePaint.baselineCentered(0f), typePaint)
        }
    }

    // MARK: Depth profile chart

    /** Geometry of the depth profile (mirrors iOS `DepthProfileGeometry`). */
    class DepthProfileGeometry(val samples: List<DiveSample>, maximumDepth: Double, val width: Float, val height: Float, val unit: Double) {
        val plot = RectF(width * 0.135f, height * 0.06f, width * 0.135f + width * 0.84f, height * 0.06f + height * 0.70f)
        val first = samples.firstOrNull()?.elapsedSeconds ?: 0.0
        val last = max(samples.lastOrNull()?.elapsedSeconds ?: 0.0, first + 0.001)
        val depthLimit = max(10.0, ceil(maximumDepth / 10) * 10)
        val depthGrid: List<Double> = generateSequence(10.0) { it + 10 }.takeWhile { it <= depthLimit + 1e-9 }.toList()
        val point = HUDMetrics.point(unit)
        val depthLabelFont = max(7 * point, unit * 0.0218).toFloat()
        val timeLabelFont = max(6 * point, unit * 0.0182).toFloat()

        fun x(time: Double): Float = plot.left + ((time - first) / (last - first)).coerceIn(0.0, 1.0).toFloat() * plot.width()
        fun y(depth: Double): Float = plot.top + (max(0.0, depth) / depthLimit).toFloat() * plot.height()
        val curve: List<Pair<Float, Float>> get() = samples.map { x(it.elapsedSeconds) to y(it.depthMeters) }

        fun timeLabel(part: Int): String {
            val value = max(0, floor((last - first) * part / 3).toInt())
            return "${(value / 60).twoDigits()}:${(value % 60).twoDigits()}"
        }
    }

    fun depthProfile(
        samples: List<DiveSample>, reading: DiveReading?, maximumDepth: Double, frameWidth: Float, frameHeight: Float,
        unit: Double, style: HUDItemStyle,
    ): HudItem {
        val w = frameWidth * 0.91f
        val h = frameHeight * 0.18f
        val point = HUDMetrics.point(unit)
        val glow = HudShadow(style.accent(HUDColor.CYAN).withAlpha(style.glowOpacity(0.38)), (5 * point).toFloat())
        val chart = if (samples.size >= 2) DepthProfileGeometry(samples, maximumDepth, w, h, unit) else null
        val curveColor = style.accent(HUDColor.CHART_CYAN)
        val marker: ((Canvas) -> Unit)? = if (chart != null && reading != null &&
            reading.elapsedSeconds >= chart.first && reading.elapsedSeconds <= chart.last
        ) { canvas ->
            val pt = point.toFloat()
            val x = chart.x(reading.elapsedSeconds) - w / 2
            val y = chart.y(reading.depthMeters) - h / 2
            val guide = HudDraw.stroke(curveColor.opacity(0.75).argb, pt, floatArrayOf(3 * pt, 3 * pt), round = false)
            guide.setShadowLayer(glow.radius, 0f, 0f, glow.color)
            canvas.drawLine(x, chart.plot.top - h / 2, x, chart.plot.bottom - h / 2, guide)
            HudDraw.dot(canvas, x, y, 8 * pt, android.graphics.Color.WHITE, curveColor.argb, 1.5f * pt, glow)
        } else null
        return HudItem("profileBlock", w, h, itemShadows(style, point, groupGlow = glow),
            key = "${System.identityHashCode(samples)}|${samples.size}|$maximumDepth|$style|$unit", overlay = marker) { canvas ->
            if (chart == null) return@HudItem
            val pt = point.toFloat()
            canvas.save()
            canvas.translate(-w / 2, -h / 2)
            val plot = chart.plot
            val grid = HudDraw.stroke(style.accent(HUDColor.GRID_LINE).argb, 0.7f * pt, floatArrayOf(2 * pt, 3 * pt), round = false)
            val depthPaint = textPaint(chart.depthLabelFont, 600, HudFontDesign.STANDARD)
            val timePaint = textPaint(chart.timeLabelFont, 600, HudFontDesign.MONOSPACED)
            for (depth in chart.depthGrid) {
                val y = chart.y(depth)
                canvas.drawLine(plot.left, y, plot.right, y, grid)
                HudDraw.centeredText(canvas, "${depth.toInt()}m", w * 0.06f, y, depthPaint, style.text(HUDColor.WHITE.opacity(0.85)).argb)
            }
            for (part in 1..3) {
                val x = plot.left + part / 3f * plot.width()
                canvas.drawLine(x, plot.top, x, plot.bottom, grid)
                HudDraw.centeredText(canvas, chart.timeLabel(part), x, h * 0.91f, timePaint, style.text(HUDColor.WHITE.opacity(0.8)).argb)
            }
            canvas.drawPath(HudDraw.polyline(chart.curve), HudDraw.stroke(curveColor.argb, 2 * pt))
            canvas.restore()
        }
    }

    // MARK: Vertical depth gauge

    /** Geometry of the gauge in a 170 × 400 design box (mirrors iOS `DepthGaugeGeometry`). */
    class GaugeGeometry(val unit: Double, val maximumDepth: Double) {
        val factor = (unit * 0.56 / 400).toFloat()
        fun d(v: Float) = v * factor
        val width = d(170f)
        val height = d(400f)
        val panel = RectF(d(52f), d(1f), d(152f), d(399f))
        val bar = RectF(d(64f), d(34f), d(82f), d(382f))
        val scaleTop = d(44f)
        val scaleBottom = d(372f)
        val scale: Pair<Double, Double> = scale(maximumDepth)

        fun y(depth: Double): Float {
            val fraction = ((if (depth.isFinite()) depth else 0.0) / scale.first).coerceIn(0.0, 1.0).toFloat()
            return scaleTop + fraction * (scaleBottom - scaleTop)
        }

        val majorDepths: List<Double> get() = (0..(scale.first / scale.second).roundedAway().toInt()).map { it * scale.second }
        val minorDepths: List<Double> get() = majorDepths.map { it + scale.second / 2 }.filter { it < scale.first }

        fun badgeText(depth: Double) = "${(if (depth.isFinite()) max(0.0, depth) else 0.0).roundedAway().toInt()}"

        val badgeHeight = d(30f)
        val badgeBody = d(50f)
        val badgeTip = d(12f)
        val badgeTipX = bar.left + d(3f)

        fun badgePath(centerY: Float): Path {
            val h = badgeHeight
            val r = min(d(6f), h / 2)
            val left = badgeTipX - badgeBody - badgeTip
            val top = centerY - h / 2
            return Path().apply {
                moveTo(left + r, top)
                lineTo(left + badgeBody, top)
                lineTo(left + badgeBody + badgeTip, top + h / 2)
                lineTo(left + badgeBody, top + h)
                lineTo(left + r, top + h)
                quadTo(left, top + h, left, top + h - r)
                lineTo(left, top + r)
                quadTo(left, top, left + r, top)
                close()
            }
        }

        companion object {
            fun scale(maximumDepth: Double): Pair<Double, Double> {
                val depth = if (maximumDepth.isFinite()) max(0.0, maximumDepth) else 0.0
                val table = listOf(10.0 to 1.0, 20.0 to 2.0, 30.0 to 5.0, 40.0 to 5.0, 50.0 to 5.0, 60.0 to 10.0, 80.0 to 10.0,
                    100.0 to 10.0, 120.0 to 20.0, 150.0 to 25.0, 200.0 to 20.0, 300.0 to 50.0)
                table.firstOrNull { depth <= it.first + 1e-9 }?.let { return it }
                val limit = ceil(depth / 50) * 50
                return limit to max(50.0, ceil(limit / 100) * 10)
            }
        }
    }

    fun depthGauge(maximumDepth: Double, depth: Double?, unit: Double, style: HUDItemStyle): HudItem {
        val g = GaugeGeometry(unit, maximumDepth)
        val point = HUDMetrics.point(unit)
        val depthKey = depth?.let { "${g.badgeText(it)}@${g.y(it).roundToInt()}" }
        return HudItem("depthGauge", g.width, g.height, itemShadows(style, point),
            key = "$maximumDepth|$depthKey|$style|$unit") { canvas ->
            canvas.save()
            canvas.translate(-g.width / 2, -g.height / 2)
            val panel = HudDraw.roundRect(g.panel, g.d(14f))
            canvas.drawPath(panel, HudDraw.fill(style.accent(HUDColor(0.03, 0.09, 0.17, 0.80)).argb))
            canvas.drawPath(panel, HudDraw.stroke(style.accent(HUDColor(0.50, 0.74, 0.96, 0.60)).argb, g.d(1.5f)))

            val titlePaint = textPaint(g.d(10f), 800, HudFontDesign.STANDARD, tracking = g.d(1.3f))
            titlePaint.color = style.text(HUDColor.WHITE.opacity(0.88)).argb
            canvas.drawText("METERS", g.d(64f), titlePaint.baselineForDigits(g.d(18f)), titlePaint)

            val bar = HudDraw.roundRect(g.bar, g.bar.width() / 2)
            val stops = listOf(0f to HUDColor(0.95, 0.98, 1.0), 0.4f to HUDColor(0.55, 0.80, 0.94), 1f to HUDColor(0.10, 0.27, 0.42))
            val gradient = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(g.bar.centerX(), g.bar.top, g.bar.centerX(), g.bar.bottom,
                    stops.map { style.accent(it.second).argb }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
            }
            canvas.drawPath(bar, gradient)
            canvas.drawPath(bar, HudDraw.stroke(style.accent(HUDColor.WHITE.opacity(0.30)).argb, g.d(1f)))

            val tick = style.accent(HUDColor.WHITE.opacity(0.85)).argb
            val major = HudDraw.stroke(tick, g.d(1.6f), round = false)
            val minor = HudDraw.stroke(tick, g.d(1f), round = false)
            for (d in g.majorDepths) g.y(d).let { canvas.drawLine(g.d(87f), it, g.d(99f), it, major) }
            for (d in g.minorDepths) g.y(d).let { canvas.drawLine(g.d(87f), it, g.d(94f), it, minor) }

            val labelPaint = textPaint(g.d(23f), 700, HudFontDesign.CONDENSED)
            labelPaint.color = style.text(HUDColor.WHITE).argb
            for (d in g.majorDepths) {
                canvas.drawText("${d.roundedAway().toInt()}", g.d(104f), labelPaint.baselineForDigits(g.y(d)), labelPaint)
            }

            fun badge(text: String, centerY: Float, fill: HUDColor, stroke: HUDColor) {
                val path = g.badgePath(centerY)
                canvas.drawPath(path, HudDraw.fill(style.accent(fill).argb))
                canvas.drawPath(path, HudDraw.stroke(style.accent(stroke).argb, g.d(1.5f)))
                val paint = textPaint(g.d(22f), 700, HudFontDesign.CONDENSED)
                paint.color = style.accent(HUDColor(0.02, 0.09, 0.18)).argb
                paint.textAlign = Paint.Align.CENTER
                val left = g.badgeTipX - g.badgeBody - g.badgeTip
                canvas.drawText(text, left + g.badgeBody / 2 + g.d(1f), paint.baselineForDigits(centerY), paint)
            }
            badge(g.badgeText(g.maximumDepth), g.y(g.maximumDepth), HUDColor(0.97, 0.98, 1.0), HUDColor(0.45, 0.58, 0.72))
            if (depth != null) badge(g.badgeText(depth), g.y(depth), HUDColor(0.42, 0.86, 0.98), HUDColor(0.04, 0.22, 0.38))
            canvas.restore()
        }
    }

    // MARK: Pool distance / speed chart

    /** Geometry of the two-curve chart (mirrors iOS `PoolProfileGeometry`). */
    class PoolProfileGeometry(val timeline: PoolTimeline, val width: Float, val height: Float, val unit: Double) {
        val plot = RectF(width * 0.12f, height * 0.08f, width * 0.12f + width * 0.76f, height * 0.08f + height * 0.66f)
        val point = HUDMetrics.point(unit)
        val labelFont = max(6 * point, unit * 0.020).toFloat()
        val distanceLimit = max(timeline.poolLength, ceil(timeline.finalDistance / timeline.poolLength - 1e-9) * timeline.poolLength)
        val speedLimit = max(0.5, ceil(timeline.maximumSpeed * 1.2 * 2) / 2)

        fun x(time: Double): Float {
            val span = max(0.001, timeline.totalTime)
            return plot.left + ((time - timeline.startTime) / span).coerceIn(0.0, 1.0).toFloat() * plot.width()
        }

        fun yDistance(distance: Double): Float = plot.bottom - (distance / distanceLimit).coerceIn(0.0, 1.0).toFloat() * plot.height()
        fun ySpeed(speed: Double): Float = plot.bottom - (speed / speedLimit).coerceIn(0.0, 1.0).toFloat() * plot.height()

        private fun <T> thinned(items: List<T>, limit: Int = 400): List<T> {
            if (items.size <= limit) return items
            val stride = ceil(items.size.toDouble() / limit).toInt()
            return items.indices.step(stride).map { items[it] } + items.last()
        }

        val distancePoints: List<Pair<Float, Float>> get() = thinned(timeline.distanceSeries).map { x(it.time) to yDistance(it.distance) }
        val speedPoints: List<Pair<Float, Float>> get() = thinned(timeline.speedSeries).map { x(it.first) to ySpeed(it.second) }
    }

    fun poolProfile(
        timeline: PoolTimeline?, reading: PoolReading?, frameWidth: Float, frameHeight: Float, unit: Double, style: HUDItemStyle,
    ): HudItem {
        val w = frameWidth * 0.91f
        val h = frameHeight * 0.18f
        val point = HUDMetrics.point(unit)
        val glow = HudShadow(style.accent(HUDColor.CYAN).withAlpha(style.glowOpacity(0.38)), (5 * point).toFloat())
        val chart = timeline?.let { PoolProfileGeometry(it, w, h, unit) }
        val cyanColor = style.accent(HUDColor.CHART_CYAN).argb
        val yellowColor = style.accent(HUDColor.YELLOW).argb
        val markers: ((Canvas) -> Unit)? = if (chart != null && reading != null) { canvas ->
            val pt = point.toFloat()
            val x = chart.x(reading.videoTime) - w / 2
            val guide = HudDraw.stroke(style.accent(HUDColor.WHITE).opacity(0.55).argb, pt, floatArrayOf(3 * pt, 3 * pt), round = false)
            guide.setShadowLayer(glow.radius, 0f, 0f, glow.color)
            canvas.drawLine(x, chart.plot.top - h / 2, x, chart.plot.bottom - h / 2, guide)
            HudDraw.dot(canvas, x, chart.yDistance(reading.distance) - h / 2, 8 * pt, cyanColor, android.graphics.Color.WHITE, 1.2f * pt, glow)
            HudDraw.dot(canvas, x, chart.ySpeed(reading.speed) - h / 2, 8 * pt, yellowColor, android.graphics.Color.WHITE, 1.2f * pt, glow)
        } else null
        return HudItem("profileBlock", w, h, itemShadows(style, point, groupGlow = glow),
            key = "${timeline?.let { System.identityHashCode(it) }}|$style|$unit", overlay = markers) { canvas ->
            if (timeline == null || chart == null) return@HudItem
            val pt = point.toFloat()
            canvas.save()
            canvas.translate(-w / 2, -h / 2)
            val plot = chart.plot
            val cyan = style.accent(HUDColor.CHART_CYAN).argb
            val yellow = style.accent(HUDColor.YELLOW).argb
            val grid = HudDraw.stroke(style.accent(HUDColor.GRID_LINE).argb, 0.7f * pt, floatArrayOf(2 * pt, 3 * pt), round = false)
            val labelPaint = textPaint(chart.labelFont, 600, HudFontDesign.STANDARD)
            val timePaint = textPaint(chart.labelFont, 600, HudFontDesign.MONOSPACED)
            for (fraction in listOf(0.25, 0.5, 0.75, 1.0)) {
                val y = plot.bottom - fraction.toFloat() * plot.height()
                canvas.drawLine(plot.left, y, plot.right, y, grid)
                HudDraw.centeredText(canvas, "${(chart.distanceLimit * fraction).roundedAway().toInt()}m", plot.left * 0.5f, y,
                    labelPaint, style.text(HUDColor.CHART_CYAN.opacity(0.9)).argb)
                HudDraw.centeredText(canvas, (chart.speedLimit * fraction).fixed(1), plot.right + (w - plot.right) * 0.5f, y,
                    labelPaint, style.text(HUDColor.YELLOW.opacity(0.9)).argb)
            }
            for (part in 1..3) {
                val x = plot.left + part / 3f * plot.width()
                canvas.drawLine(x, plot.top, x, plot.bottom, grid)
                HudDraw.centeredText(canvas, PoolFormat.clock(timeline.totalTime * part / 3), x, h * 0.88f, timePaint,
                    style.text(HUDColor.WHITE.opacity(0.8)).argb)
            }
            canvas.drawPath(HudDraw.polyline(chart.speedPoints), HudDraw.stroke(yellow, 1.6f * pt))
            canvas.drawPath(HudDraw.polyline(chart.distancePoints), HudDraw.stroke(cyan, 2 * pt))
            canvas.restore()
        }
    }
}
