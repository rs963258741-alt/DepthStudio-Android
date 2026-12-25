package com.bananaflow.depthstudio.hud

import android.graphics.Bitmap
import android.graphics.Canvas
import com.bananaflow.depthstudio.core.DepthHUDItems
import com.bananaflow.depthstudio.core.DiveDataInterpolator
import com.bananaflow.depthstudio.core.DiveReading
import com.bananaflow.depthstudio.core.DiveSample
import com.bananaflow.depthstudio.core.EarlyTurnPlan
import com.bananaflow.depthstudio.core.HUDSpeedFormat
import com.bananaflow.depthstudio.core.HUDCountryOption
import com.bananaflow.depthstudio.core.HUDLayoutSettings
import com.bananaflow.depthstudio.core.HUDMetrics
import com.bananaflow.depthstudio.core.HUDPoint
import com.bananaflow.depthstudio.core.HUDSettings
import com.bananaflow.depthstudio.core.HUDTransform
import com.bananaflow.depthstudio.core.PoolFormat
import com.bananaflow.depthstudio.core.PoolHUDItems
import com.bananaflow.depthstudio.core.PoolHUDSettings
import com.bananaflow.depthstudio.core.PoolReading
import com.bananaflow.depthstudio.core.PoolTimeline
import com.bananaflow.depthstudio.core.TimelineSync
import com.bananaflow.depthstudio.core.fixed
import com.bananaflow.depthstudio.core.twoDigits
import kotlin.math.floor
import kotlin.math.max

/** Text of a HUD field: placeholder, live value, unit and label (mirrors iOS DepthTextSpec / TextSpec). */
data class HudTextSpec<R>(
    val text: String,
    val look: HudTextLook,
    val live: ((R) -> String)? = null,
    val unit: String? = null,
    val label: String? = null,
    val labelFirst: Boolean = true,
)

/** Where a field was drawn, for selecting and dragging it on the stage. */
data class HudPlacement(
    val id: String, val centerX: Float, val centerY: Float, val width: Float, val height: Float,
    val scale: Float, val rotation: Float,
)

/** Flag images by asset name (res/drawable-nodpi/flag_*.png). */
fun interface FlagProvider {
    fun flag(assetName: String): Bitmap?
}

object DepthHudScene {
    fun timeLabel(seconds: Double): String {
        val value = max(0, floor(seconds).toInt())
        return "${(value / 60).twoDigits()}:${(value % 60).twoDigits()}"
    }

    fun textSpec(id: String): HudTextSpec<DiveReading>? = when (id) {
        "depthValue" -> HudTextSpec("--.-", HudTextLook.depthValue, { it.depthMeters.fixed(1) }, unit = "M", label = "DEPTH")
        "elapsedValue" -> HudTextSpec("--:--", HudTextLook.value, { timeLabel(it.elapsedSeconds) }, label = "DIVE TIME")
        "tempValue" -> HudTextSpec("--", HudTextLook.value, { r -> r.temperatureCelsius?.let { it.fixed(1) + "°" } ?: "--" }, label = "WATER TEMP")
        "speedValue" -> HudTextSpec("0.0 m/s", HudTextLook.speed, { HUDSpeedFormat.text(it.verticalSpeedMetersPerSecond) },
            label = "DEPTH / SEC", labelFirst = false)
        else -> null
    }

    /** The reading the HUD shows at a video time (null outside the recorded dive). */
    fun reading(interpolator: DiveDataInterpolator?, sync: TimelineSync, videoTime: Double): DiveReading? =
        interpolator?.reading(sync.watchTime(videoTime))

    /** The depth HUD fields at one moment, in drawing order (bottom to top). */
    /**
     * [plan]: the dive's declared depth and Early Turn (1.8.1); [hiddenIds]: fields without a
     * source (the manual nodes have no water temperature).
     */
    fun items(
        settings: HUDSettings, samples: List<DiveSample>, maximumDepth: Double, reading: DiveReading?,
        width: Float, height: Float, flags: FlagProvider,
        plan: EarlyTurnPlan = EarlyTurnPlan.NONE, hiddenIds: Set<String> = emptySet(),
    ): List<HudItem> {
        val unit = HUDMetrics.unit(width.toDouble(), height.toDouble())
        val maximum = max(maximumDepth, samples.maxOfOrNull { it.depthMeters } ?: 0.0)
        return DepthHUDItems.drawOrder.mapNotNull { def ->
            if (settings.visibility[def.id] == false || def.id in hiddenIds) return@mapNotNull null
            if (def.id in DepthHUDItems.liveIds && reading == null) return@mapNotNull null
            val style = settings.style(def.id)
            when (def.id) {
                "identityGroup" -> HudItems.identity(settings.displayName, settings.divingType,
                    HUDCountryOption.assetName(settings.country)?.let { flags.flag(it) }, settings.identityScale, style, unit)
                "profileBlock" -> HudItems.depthProfile(samples, reading, maximum, width, height, unit, style,
                    settings.transforms["profileBlock"])
                "depthGauge" -> HudItems.depthGauge(
                    maximum, reading?.depthMeters, unit, style, mirrored = settings.gaugeMirrored,
                    declaredDepth = plan.declaredDepth, earlyTurnDepth = if (plan.showsTurn(reading)) plan.turnDepth else null,
                )
                else -> {
                    val spec = textSpec(def.id) ?: return@mapNotNull null
                    val text = reading?.let { spec.live?.invoke(it) } ?: spec.text
                    if (spec.label != null) HudItems.labeled(def.id, text, spec.look, spec.label, HudTextLook.label, spec.labelFirst, style, unit, spec.unit)
                    else HudItems.text(def.id, text, spec.look, style, unit, spec.unit)
                }
            }
        }
    }
}

object PoolHudScene {
    fun textSpec(id: String, timeline: PoolTimeline?): HudTextSpec<PoolReading>? {
        if (timeline == null) {
            return when (id) {
                "distanceValue" -> HudTextSpec("0.0", HudTextLook.distanceValue, unit = "M", label = "DISTANCE")
                "profileTitle" -> HudTextSpec("DISTANCE  /  SPEED PROFILE", HudTextLook.title)
                "averageSpeed" -> HudTextSpec("AVG 0.00 M/S", HudTextLook.small)
                else -> null
            }
        }
        return when (id) {
            "hudClock" -> HudTextSpec("00:00", HudTextLook.clock, { PoolFormat.clock(it.videoTime) })
            "distanceValue" -> HudTextSpec("0.0", HudTextLook.distanceValue, { PoolFormat.distance(it.distance) }, unit = "M", label = "DISTANCE")
            "elapsedValue" -> HudTextSpec("00:00", HudTextLook.value, { PoolFormat.clock(it.elapsedSeconds) }, label = "DIVE TIME")
            "lapValue" -> HudTextSpec("01 / 01", HudTextLook.value, { PoolFormat.lap(it) }, label = "LAP")
            "speedValue" -> HudTextSpec("0.00 m/s", HudTextLook.speed, { "${PoolFormat.speed(it.speed)} m/s" }, label = "SPEED")
            "profileTitle" -> HudTextSpec("DISTANCE  /  SPEED PROFILE", HudTextLook.title)
            "averageSpeed" -> HudTextSpec("AVG ${PoolFormat.speed(timeline.averageSpeed)} M/S", HudTextLook.small)
            else -> null
        }
    }

    private fun placeholder(id: String, spec: HudTextSpec<PoolReading>): String = when (id) {
        "distanceValue" -> "--.-"
        "elapsedValue" -> "--:--"
        "lapValue" -> "-- / --"
        else -> spec.text
    }

    /** The pool HUD fields at one moment, in drawing order (bottom to top). */
    fun items(
        settings: PoolHUDSettings, timeline: PoolTimeline?, reading: PoolReading?,
        width: Float, height: Float, flags: FlagProvider,
    ): List<HudItem> {
        val unit = HUDMetrics.unit(width.toDouble(), height.toDouble())
        return PoolHUDItems.drawOrder.mapNotNull { def ->
            if (settings.visibility[def.id] == false) return@mapNotNull null
            if (def.id in PoolHUDItems.liveIds && reading == null) return@mapNotNull null
            val style = settings.style(def.id)
            when (def.id) {
                "identityGroup" -> HudItems.identity(settings.displayName, settings.discipline,
                    HUDCountryOption.assetName(settings.country)?.let { flags.flag(it) }, settings.identityScale, style, unit)
                "profileBlock" -> HudItems.poolProfile(timeline, reading, width, height, unit, style)
                else -> {
                    val spec = textSpec(def.id, timeline) ?: return@mapNotNull null
                    val text = reading?.let { spec.live?.invoke(it) } ?: placeholder(def.id, spec)
                    if (spec.label != null) HudItems.labeled(def.id, text, spec.look, spec.label, HudTextLook.label, spec.labelFirst, style, unit, spec.unit)
                    else HudItems.text(def.id, text, spec.look, style, unit, spec.unit)
                }
            }
        }
    }
}

/** Draws HUD fields at their positions with the user's size, rotation and opacity. */
object HudPainter {
    fun draw(
        canvas: Canvas, width: Float, height: Float, items: List<HudItem>, layout: HUDLayoutSettings<*>,
        livePosition: Pair<String, HUDPoint>? = null,
    ): List<HudPlacement> {
        val placements = ArrayList<HudPlacement>(items.size)
        val alpha = (layout.opacity.coerceIn(0.0, 1.0) * 255).toInt()
        for (item in items) {
            val point = if (livePosition?.first == item.id) livePosition.second else layout.positions[item.id] ?: HUDPoint(50.0, 50.0)
            val transform = layout.transforms[item.id] ?: HUDTransform()
            val cx = width * (point.x / 100).toFloat()
            val cy = height * ((point.y + layout.verticalOffset).coerceIn(0.0, 100.0) / 100).toFloat()
            val scale = (transform.scale * layout.fontScale).toFloat()
            val rotation = transform.rotation.toFloat()
            // restoreToCount undoes the opacity layer and this field's move, rotation and scale
            // together (a single restore() left the transform in place for the next fields).
            val saveCount = canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(rotation)
            canvas.scale(scale, scale)
            if (alpha < 255) canvas.saveLayerAlpha(null, alpha)
            try {
                item.render(canvas)
            } finally {
                canvas.restoreToCount(saveCount)
            }
            placements.add(HudPlacement(item.id, cx, cy, item.width, item.height, scale, rotation))
        }
        return placements
    }
}
