package com.bananaflow.depthstudio.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.bananaflow.depthstudio.core.HUDDragTuning
import com.bananaflow.depthstudio.core.HUDItemDefinition
import com.bananaflow.depthstudio.core.HUDLayoutSettings
import com.bananaflow.depthstudio.core.HUDPoint
import com.bananaflow.depthstudio.core.HUDSnapping
import com.bananaflow.depthstudio.hud.FlagProvider
import com.bananaflow.depthstudio.hud.HudItem
import com.bananaflow.depthstudio.hud.HudPainter
import com.bananaflow.depthstudio.hud.HudPlacement
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Flag images from res/drawable-nodpi, decoded once. */
class ResourceFlags(private val context: Context) : FlagProvider {
    private val cache = HashMap<String, Bitmap?>()

    override fun flag(assetName: String): Bitmap? = synchronized(cache) {
        cache.getOrPut(assetName) {
            val id = context.resources.getIdentifier(assetName, "drawable", context.packageName)
            if (id == 0) null else BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false })
        }
    }
}

/**
 * The HUD drawn over [background], with the same code as the export. While [editing], a
 * touch on a field selects it and moving drags it (snapping to the stage centre, then to
 * other fields), like iOS `DiveHUDOverlay` / `PoolHUDOverlay`. The position is saved a few
 * times a second and when the finger lifts.
 */
@Composable
fun HudStage(
    modifier: Modifier,
    layout: HUDLayoutSettings<*>,
    definitions: List<HUDItemDefinition>,
    editing: Boolean,
    selectedId: String,
    onSelect: (String) -> Unit,
    onMove: (String, HUDPoint) -> Unit,
    buildItems: (Float, Float) -> List<HudItem>,
    background: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    var liveDrag by remember { mutableStateOf<Pair<String, HUDPoint>?>(null) }
    val placements = remember { ArrayList<HudPlacement>() }
    val currentLayout by rememberUpdatedState(layout)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentMove by rememberUpdatedState(onMove)
    val currentDefinitions by rememberUpdatedState(definitions)

    Box(modifier) {
        background()
        Canvas(
            Modifier
                .matchParentSize()
                .pointerInput(editing) {
                    if (!editing) return@pointerInput
                    val hitPadding = HUDDragTuning.HIT_PADDING * density
                    fun hit(point: Offset): String? = synchronized(placements) {
                        placements.asReversed().firstOrNull { p ->
                            val dx = point.x - p.centerX
                            val dy = point.y - p.centerY
                            val angle = -p.rotation * PI / 180
                            val lx = (dx * cos(angle) - dy * sin(angle)) / p.scale
                            val ly = (dx * sin(angle) + dy * cos(angle)) / p.scale
                            val pad = if (p.id in HUDDragTuning.largeIds) 0f else hitPadding
                            abs(lx) <= p.width / 2 + pad && abs(ly) <= p.height / 2 + pad
                        }?.id
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val id = hit(down.position) ?: return@awaitEachGesture
                        down.consume()
                        currentSelect(id)
                        val origin = currentLayout.positions[id] ?: HUDPoint(50.0, 50.0)
                        var lastSave = 0L
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val total = change.position - down.position
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            if ((abs(total.x) >= 0.5f || abs(total.y) >= 0.5f) && w > 0 && h > 0) {
                                val layoutNow = currentLayout
                                val others = currentDefinitions
                                    .filter { it.id != id && layoutNow.visibility[it.id] != false }
                                    .mapNotNull { layoutNow.positions[it.id] }
                                val point = HUDSnapping.snap(
                                    origin.x + total.x / w * 100, origin.y + total.y / h * 100,
                                    layoutNow.verticalOffset, others, (w / density).toDouble(), (h / density).toDouble(),
                                )
                                liveDrag = id to point
                                val now = SystemClock.uptimeMillis()
                                if (now - lastSave >= (HUDDragTuning.SAVE_INTERVAL * 1000).toLong()) {
                                    currentMove(id, point)
                                    lastSave = now
                                }
                            }
                            change.consume()
                            if (!change.pressed) break
                        }
                        liveDrag?.let { (dragged, point) -> if (dragged == id) currentMove(id, point) }
                        liveDrag = null
                    }
                },
        ) {
            val items = buildItems(size.width, size.height)
            var placed: List<HudPlacement> = emptyList()
            drawIntoCanvas { placed = HudPainter.draw(it.nativeCanvas, size.width, size.height, items, layout, liveDrag) }
            synchronized(placements) {
                placements.clear()
                placements.addAll(placed)
            }
            if (!editing) return@Canvas
            val cyan = DepthStudioColors.Cyan
            val selectedPoint = liveDrag?.takeIf { it.first == selectedId }?.second ?: layout.positions[selectedId]
            if (selectedPoint != null && layout.visibility[selectedId] != false) {
                val shownY = (selectedPoint.y + layout.verticalOffset).coerceIn(0.0, 100.0)
                val x = size.width * (selectedPoint.x / 100).toFloat()
                val y = size.height * (shownY / 100).toFloat()
                val dash = PathEffect.dashPathEffect(floatArrayOf(3 * density, 5 * density))
                drawLine(cyan.copy(alpha = 0.2f), Offset(x, 0f), Offset(x, size.height), 0.7f * density, pathEffect = dash)
                drawLine(cyan.copy(alpha = 0.2f), Offset(0f, y), Offset(size.width, y), 0.7f * density, pathEffect = dash)
                if (HUDSnapping.isCentered(selectedPoint.x)) {
                    drawLine(cyan.copy(alpha = 0.85f), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), density)
                }
                if (HUDSnapping.isCentered(shownY)) {
                    drawLine(cyan.copy(alpha = 0.85f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), density)
                }
            }
            placed.firstOrNull { it.id == selectedId }?.let { p ->
                translate(p.centerX, p.centerY) {
                    rotate(p.rotation, pivot = Offset.Zero) {
                        scale(p.scale, pivot = Offset.Zero) {
                            val pad = 5 * density / p.scale
                            drawRoundRect(
                                color = cyan.copy(alpha = 0.9f),
                                topLeft = Offset(-p.width / 2 - pad, -p.height / 2 - pad),
                                size = Size(p.width + pad * 2, p.height + pad * 2),
                                cornerRadius = CornerRadius(5 * density / p.scale),
                                style = Stroke(width = density / p.scale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * density / p.scale, 3 * density / p.scale))),
                            )
                        }
                    }
                }
            }
        }
    }
}
