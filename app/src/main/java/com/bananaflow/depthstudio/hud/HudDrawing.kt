package com.bananaflow.depthstudio.hud

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import com.bananaflow.depthstudio.core.HUDColor
import com.bananaflow.depthstudio.core.HUDItemStyle
import com.bananaflow.depthstudio.core.HUDMetrics
import kotlin.math.ceil
import kotlin.math.max

// Drawing primitives shared by the on-screen preview and the exported video. Everything is
// sized from the frame's short side (HUDMetrics.unit) and reference points
// (HUDMetrics.point), like iOS, so the preview and the export have the same proportions.

enum class HudFontDesign { ROUNDED, MONOSPACED, STANDARD, CONDENSED }

object HudFonts {
    // Used by the preview (main thread) and the export (video thread) at the same time.
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

    fun typeface(weight: Int, design: HudFontDesign): Typeface = cache.getOrPut("$weight-$design") {
        val base = when (design) {
            HudFontDesign.MONOSPACED -> Typeface.MONOSPACE
            HudFontDesign.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            else -> Typeface.SANS_SERIF
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(base, weight.coerceIn(1, 1000), false)
        } else {
            Typeface.create(base, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}

/** Font, colour and glow of one HUD text (mirrors iOS `HUDTextLook`). */
data class HudTextLook(
    val size: Double,
    val minimum: Double,
    val weight: Int,
    val design: HudFontDesign,
    val monospacedDigits: Boolean = false,
    val tracking: Double = 0.0,
    val color: HUDColor,
    val glow: Double,
    val glowRadius: Double,
    val darkShadow: Boolean = false,
) {
    fun fontSize(unit: Double): Float = max(minimum * HUDMetrics.point(unit), unit * size).toFloat()

    fun paint(unit: Double): Paint = textPaint(fontSize(unit), weight, design, monospacedDigits, (tracking * HUDMetrics.point(unit)).toFloat())

    companion object {
        private const val SEMIBOLD = 600
        private const val BOLD = 700
        private const val HEAVY = 800
        private const val BLACK = 900

        val brand = HudTextLook(0.027, 8.0, BOLD, HudFontDesign.ROUNDED, tracking = 1.3, color = HUDColor.MUTED, glow = 0.55, glowRadius = 5.0)
        val clock = HudTextLook(0.030, 9.0, SEMIBOLD, HudFontDesign.MONOSPACED, color = HUDColor.WHITE, glow = 0.55, glowRadius = 6.0)
        val depthValue = HudTextLook(0.14, 30.0, BLACK, HudFontDesign.ROUNDED, tracking = -1.7, color = HUDColor.WHITE, glow = 0.95, glowRadius = 13.0, darkShadow = true)
        val distanceValue = HudTextLook(0.13, 28.0, BLACK, HudFontDesign.ROUNDED, monospacedDigits = true, tracking = -1.5, color = HUDColor.WHITE, glow = 0.95, glowRadius = 13.0, darkShadow = true)
        val unitLetter = HudTextLook(0.038, 10.0, HEAVY, HudFontDesign.STANDARD, color = HUDColor.CYAN, glow = 0.6, glowRadius = 6.0)
        val value = HudTextLook(0.055, 13.0, HEAVY, HudFontDesign.ROUNDED, monospacedDigits = true, color = HUDColor.WHITE, glow = 0.5, glowRadius = 6.0)
        val speed = HudTextLook(0.050, 12.0, HEAVY, HudFontDesign.ROUNDED, monospacedDigits = true, color = HUDColor.WHITE, glow = 0.5, glowRadius = 6.0)
        val label = HudTextLook(0.023, 7.0, BOLD, HudFontDesign.ROUNDED, tracking = 1.1, color = HUDColor.MUTED, glow = 0.45, glowRadius = 4.0)
        val small = HudTextLook(0.025, 8.0, BOLD, HudFontDesign.ROUNDED, tracking = 1.0, color = HUDColor.MUTED, glow = 0.45, glowRadius = 4.0)
        val title = HudTextLook(0.025, 8.0, BOLD, HudFontDesign.ROUNDED, tracking = 1.0, color = HUDColor.MUTED, glow = 0.5, glowRadius = 4.0)
    }
}

fun textPaint(size: Float, weight: Int, design: HudFontDesign, tabular: Boolean = false, tracking: Float = 0f): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = HudFonts.typeface(weight, design)
        textSize = size
        if (tabular) fontFeatureSettings = "tnum"
        if (tracking != 0f && size > 0) letterSpacing = tracking / size
    }

/** Height of one line of the paint's font (like UIFont.lineHeight). */
fun Paint.lineHeight(): Float = fontMetrics.let { it.descent - it.ascent }

/** Baseline that centres the font's line box on [centerY]. */
fun Paint.baselineCentered(centerY: Float): Float = fontMetrics.let { centerY - (it.ascent + it.descent) / 2 }

/** Baseline that centres the digits (cap height) on [centerY]. */
fun Paint.baselineForDigits(centerY: Float): Float {
    val bounds = android.graphics.Rect()
    getTextBounds("0", 0, 1, bounds)
    return centerY + bounds.height() / 2f
}

/** A glow (or shadow) behind a drawing: colour with alpha, blur radius and vertical offset, in pixels. */
data class HudShadow(val color: Int, val radius: Float, val offsetY: Float = 0f)

fun HUDColor.withAlpha(alpha: Double): Int = copy(alpha = HUDColor.unit(alpha)).argb

/** The field's 「陰影」 as a [HudShadow], scaled like every other HUD size. */
fun HUDItemStyle.dropShadowSpec(point: Double): HudShadow? = dropShadow?.let { (opacity, radius, offset) ->
    HudShadow(HUDColor.BLACK.withAlpha(opacity), (radius * point).toFloat(), (offset * point).toFloat())
}

fun darkShadowSpec(point: Double) = HudShadow(HUDColor.BLACK.withAlpha(0.65), (3 * point).toFloat(), (2 * point).toFloat())

/**
 * One HUD field ready to draw: its box size and a function that draws it with the box's
 * centre at the canvas origin. [shadows] are cast by everything [draw] draws (group glow,
 * dark shadow, the user's 「陰影」); that part is rendered once into a bitmap and cached
 * under [key] (it must describe everything [draw] depends on). [overlay] draws what moves
 * every frame (chart playhead and markers) on top, without the cache.
 */
class HudItem(
    val id: String,
    val width: Float,
    val height: Float,
    val shadows: List<HudShadow> = emptyList(),
    val key: String = "",
    val overlay: ((Canvas) -> Unit)? = null,
    val draw: (Canvas) -> Unit,
) {
    /** Draws the field centred at the origin, with its shadows. */
    fun render(canvas: Canvas) {
        val visibleShadows = shadows.filter { it.radius > 0.01f && android.graphics.Color.alpha(it.color) > 0 }
        if (visibleShadows.isEmpty()) {
            val saveCount = canvas.save()
            try {
                draw(canvas)
            } finally {
                canvas.restoreToCount(saveCount)
            }
        } else {
            val cacheKey = "$id|$width|$height|$visibleShadows|$key"
            val composite = HudBitmapCache.get(cacheKey) ?: compose(visibleShadows).also { HudBitmapCache.put(cacheKey, it) }
            canvas.drawBitmap(composite, -composite.width / 2f, -composite.height / 2f, BITMAP_PAINT)
        }
        overlay?.invoke(canvas)
    }

    /** The field with its shadows in one bitmap, centred like the field. */
    private fun compose(visibleShadows: List<HudShadow>): Bitmap {
        val margin = visibleShadows.maxOf { it.radius * 2.5f + kotlin.math.abs(it.offsetY) } + 2f
        val w = ceil(width + margin * 2).toInt().coerceIn(1, 8192)
        val h = ceil(height + margin * 2).toInt().coerceIn(1, 8192)
        val content = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(content).apply {
            translate(w / 2f, h / 2f)
            val saveCount = save()
            draw(this)
            restoreToCount(saveCount)
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val out = Canvas(result)
        for (shadow in visibleShadows) {
            val blur = Paint().apply { maskFilter = BlurMaskFilter(shadow.radius, BlurMaskFilter.Blur.NORMAL) }
            val offset = IntArray(2)
            val alpha = content.extractAlpha(blur, offset)
            val tint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shadow.color }
            out.drawBitmap(alpha, offset[0].toFloat(), offset[1] + shadow.offsetY, tint)
            alpha.recycle()
        }
        out.drawBitmap(content, 0f, 0f, null)
        content.recycle()
        return result
    }

    private companion object {
        val BITMAP_PAINT = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
}

/** Rendered fields with their shadows, reused while nothing about them changes. */
object HudBitmapCache {
    private val cache = object : android.util.LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(key: String): Bitmap? = synchronized(cache) { cache.get(key) }
    fun put(key: String, bitmap: Bitmap) { synchronized(cache) { cache.put(key, bitmap) } }
    fun clear() = synchronized(cache) { cache.evictAll() }
}

object HudDraw {
    fun stroke(color: Int, width: Float, dash: FloatArray? = null, round: Boolean = true): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            strokeWidth = width
            strokeCap = if (round) Paint.Cap.ROUND else Paint.Cap.BUTT
            strokeJoin = Paint.Join.ROUND
            if (dash != null) pathEffect = DashPathEffect(dash, 0f)
        }

    fun fill(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = color }

    fun polyline(points: List<Pair<Float, Float>>): Path = Path().apply {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
    }

    /** Text centred on (cx, cy) with an optional glow (setShadowLayer). */
    fun centeredText(canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint, color: Int, glow: HudShadow? = null) {
        paint.color = color
        paint.textAlign = Paint.Align.CENTER
        if (glow != null && glow.radius > 0.01f) paint.setShadowLayer(glow.radius, 0f, glow.offsetY, glow.color) else paint.clearShadowLayer()
        canvas.drawText(text, cx, paint.baselineCentered(cy), paint)
        paint.clearShadowLayer()
    }

    fun dot(canvas: Canvas, cx: Float, cy: Float, diameter: Float, fill: Int, stroke: Int, strokeWidth: Float, glow: HudShadow?) {
        val r = diameter / 2
        val f = fill(fill)
        if (glow != null) f.setShadowLayer(glow.radius, 0f, 0f, glow.color)
        canvas.drawCircle(cx, cy, r, f)
        canvas.drawCircle(cx, cy, r, stroke(stroke, strokeWidth))
    }

    fun roundRect(rect: RectF, r: Float): Path = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
}
