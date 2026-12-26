package com.bananaflow.depthstudio.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.bananaflow.depthstudio.core.DepthProfileResize
import com.bananaflow.depthstudio.core.HUDResize
import com.bananaflow.depthstudio.core.HUDResizeHandle
import com.bananaflow.depthstudio.core.HUDTransform
import com.bananaflow.depthstudio.core.ReelsSafeArea
import kotlin.math.hypot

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
 *
 * 1.11 (iOS 1.9, V2): the selected [resizableId] (the depth chart) gets eight handles — edge
 * midpoints change only its width or height, corners and a two-finger pinch keep the ratio
 * ([onResize]); [hidesAll] (read while drawing, so playback does not recompose the screen)
 * hides the whole HUD after the surfacing; [showsSafeArea] draws the Reels safe area and an
 * orange outline around fields outside it. Handles, guide and outlines are editing aids only.
 */
@Composable
fun <T : HUDLayoutSettings<T>> HudStage(
    modifier: Modifier,
    layout: T,
    definitions: List<HUDItemDefinition>,
    editing: Boolean,
    selectedId: String,
    onSelect: (String) -> Unit,
    onMove: (String, HUDPoint) -> Unit,
    buildItems: (Float, Float, T) -> List<HudItem>,
    resizableId: String? = null,
    onResize: (String, HUDTransform, HUDPoint) -> Unit = { _, _, _ -> },
    hidesAll: () -> Boolean = { false },
    showsSafeArea: Boolean = false,
    background: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    var liveDrag by remember { mutableStateOf<Pair<String, HUDPoint>?>(null) }
    var liveResize by remember { mutableStateOf<Triple<String, HUDTransform, HUDPoint>?>(null) }
    val placements = remember { ArrayList<HudPlacement>() }
    val currentLayout by rememberUpdatedState(layout)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentMove by rememberUpdatedState(onMove)
    val currentResize by rememberUpdatedState(onResize)
    val currentDefinitions by rememberUpdatedState(definitions)
    val currentSelected by rememberUpdatedState(selectedId)

    Box(modifier) {
        background()
        Canvas(
            Modifier
                .matchParentSize()
                .pointerInput(editing, resizableId) {
                    if (!editing) return@pointerInput
                    val hitPadding = HUDDragTuning.HIT_PADDING * density
                    val handleRadius = HANDLE_HIT_RADIUS * density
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
                    // The handle under the finger (the nearest), above every field.
                    fun handle(point: Offset): HUDResizeHandle? {
                        val id = resizableId ?: return null
                        if (currentSelected != id) return null
                        val p = synchronized(placements) { placements.firstOrNull { it.id == id } } ?: return null
                        return HUDResizeHandle.entries.map { h ->
                            val at = HUDResize.point(h, p.centerX.toDouble(), p.centerY.toDouble(),
                                (p.width * p.scale).toDouble(), (p.height * p.scale).toDouble(), p.rotation.toDouble())
                            h to hypot(point.x - at.x, point.y - at.y)
                        }.filter { it.second <= handleRadius }.minByOrNull { it.second }?.first
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val grabbed = handle(down.position)
                        if (grabbed != null && resizableId != null) {
                            down.consume()
                            val id = resizableId
                            val now0 = currentLayout
                            val resize = DepthProfileResize(w.toDouble(), h.toDouble(), now0.fontScale,
                                now0.transforms[id] ?: HUDTransform(), now0.positions[id] ?: HUDPoint(50.0, 50.0))
                            var lastSave = 0L
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val total = change.position - down.position
                                val (t, p) = resize.apply(grabbed, total.x.toDouble(), total.y.toDouble())
                                liveResize = Triple(id, t, p)
                                val now = SystemClock.uptimeMillis()
                                if (now - lastSave >= (HUDDragTuning.SAVE_INTERVAL * 1000).toLong()) {
                                    currentResize(id, t, p)
                                    lastSave = now
                                }
                                change.consume()
                                if (!change.pressed) break
                            }
                            liveResize?.let { (_, t, p) -> currentResize(id, t, p) }
                            liveResize = null
                            return@awaitEachGesture
                        }
                        val id = hit(down.position) ?: return@awaitEachGesture
                        down.consume()
                        currentSelect(id)
                        val origin = currentLayout.positions[id] ?: HUDPoint(50.0, 50.0)
                        var lastSave = 0L
                        var pinchDistance: Float? = null
                        var pinchStart: Pair<HUDTransform, HUDPoint>? = null
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val pressed = event.changes.filter { it.pressed }
                            if (id == resizableId && pressed.size >= 2) {
                                // Two fingers on the chart: 大小 with the ratio kept; the move stops.
                                val distance = (pressed[0].position - pressed[1].position).getDistance()
                                val start = pinchStart
                                if (start == null || pinchDistance == null) {
                                    val point = liveDrag?.takeIf { it.first == id }?.second ?: origin
                                    liveDrag = null
                                    pinchDistance = distance
                                    pinchStart = (currentLayout.transforms[id] ?: HUDTransform()) to point
                                } else if (pinchDistance!! > 0f) {
                                    val t = DepthProfileResize.pinch(start.first, (distance / pinchDistance!!).toDouble())
                                    liveResize = Triple(id, t, start.second)
                                    val now = SystemClock.uptimeMillis()
                                    if (now - lastSave >= (HUDDragTuning.SAVE_INTERVAL * 1000).toLong()) {
                                        currentResize(id, t, start.second)
                                        lastSave = now
                                    }
                                }
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            val total = change.position - down.position
                            if (pinchStart == null && (abs(total.x) >= 0.5f || abs(total.y) >= 0.5f) && w > 0 && h > 0) {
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
                        liveResize?.let { (resized, t, p) -> if (resized == id) currentResize(id, t, p) }
                        liveResize = null
                        liveDrag?.let { (dragged, point) -> if (dragged == id) currentMove(id, point) }
                        liveDrag = null
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            if (showsSafeArea) drawSafeArea(w, h, density)
            if (hidesAll()) {
                // 1.11: after the surfacing nothing of the HUD is drawn or can be touched.
                synchronized(placements) { placements.clear() }
                return@Canvas
            }
            var shown: T = layout
            liveResize?.let { (id, t, p) -> shown = shown.withTransform(id, t).withPosition(id, p) }
            liveDrag?.let { (id, p) -> shown = shown.withPosition(id, p) }
            val items = buildItems(w, h, shown)
            var placed: List<HudPlacement> = emptyList()
            drawIntoCanvas { placed = HudPainter.draw(it.nativeCanvas, w, h, items, shown) }
            synchronized(placements) {
                placements.clear()
                placements.addAll(placed)
            }
            if (showsSafeArea) {
                val orange = Color(ReelsSafeArea.WARNING_COLOR.argb)
                for (p in placed) {
                    val bw = p.width * p.scale
                    val bh = p.height * p.scale
                    if (ReelsSafeArea.contains(p.centerX.toDouble(), p.centerY.toDouble(), bw.toDouble(), bh.toDouble(),
                            p.rotation.toDouble(), w.toDouble(), h.toDouble(), 0.5 * density)) continue
                    translate(p.centerX, p.centerY) {
                        rotate(p.rotation, pivot = Offset.Zero) {
                            drawRect(orange, Offset(-bw / 2, -bh / 2), Size(bw, bh), style = Stroke(width = 1.5f * density))
                        }
                    }
                }
            }
            if (!editing) return@Canvas
            val cyan = DepthStudioColors.Cyan
            val selectedPoint = shown.positions[selectedId]
            if (selectedPoint != null && layout.visibility[selectedId] != false) {
                val shownY = (selectedPoint.y + layout.verticalOffset).coerceIn(0.0, 100.0)
                val x = w * (selectedPoint.x / 100).toFloat()
                val y = h * (shownY / 100).toFloat()
                val dash = PathEffect.dashPathEffect(floatArrayOf(3 * density, 5 * density))
                drawLine(cyan.copy(alpha = 0.2f), Offset(x, 0f), Offset(x, h), 0.7f * density, pathEffect = dash)
                drawLine(cyan.copy(alpha = 0.2f), Offset(0f, y), Offset(w, y), 0.7f * density, pathEffect = dash)
                if (HUDSnapping.isCentered(selectedPoint.x)) {
                    drawLine(cyan.copy(alpha = 0.85f), Offset(w / 2, 0f), Offset(w / 2, h), density)
                }
                if (HUDSnapping.isCentered(shownY)) {
                    drawLine(cyan.copy(alpha = 0.85f), Offset(0f, h / 2), Offset(w, h / 2), density)
                }
            }
            placed.firstOrNull { it.id == selectedId }?.let { p ->
                if (p.id == resizableId) {
                    drawResizeHandles(p, density, cyan)
                    return@let
                }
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

/** Half of a handle's touch area (dp). */
private const val HANDLE_HIT_RADIUS = 20f

/** The selected chart's frame and its eight handles (corners: squares, edges: bars along the side). */
private fun DrawScope.drawResizeHandles(p: HudPlacement, density: Float, cyan: Color) {
    val bw = p.width * p.scale
    val bh = p.height * p.scale
    translate(p.centerX, p.centerY) {
        rotate(p.rotation, pivot = Offset.Zero) {
            drawRect(cyan.copy(alpha = 0.9f), Offset(-bw / 2, -bh / 2), Size(bw, bh), style = Stroke(width = density))
            for (handle in HUDResizeHandle.entries) {
                val c = Offset(bw / 2 * handle.dx, bh / 2 * handle.dy)
                if (handle.isCorner) {
                    val s = 11 * density
                    drawRoundRect(Color.White, c - Offset(s / 2, s / 2), Size(s, s), CornerRadius(2 * density))
                    drawRoundRect(cyan, c - Offset(s / 2, s / 2), Size(s, s), CornerRadius(2 * density), style = Stroke(1.5f * density))
                } else {
                    val long = 18 * density
                    val short = 6 * density
                    val bar = if (handle.dx != 0) Size(short, long) else Size(long, short)
                    drawRoundRect(Color.White, c - Offset(bar.width / 2, bar.height / 2), bar, CornerRadius(short / 2))
                    drawRoundRect(cyan, c - Offset(bar.width / 2, bar.height / 2), bar, CornerRadius(short / 2), style = Stroke(1.5f * density))
                }
            }
        }
    }
}

/** The Reels safe area (an L, 1.11.1): a thin dashed frame and a translucent mask outside it, under the HUD. */
private fun DrawScope.drawSafeArea(w: Float, h: Float, density: Float) {
    val area = ReelsSafeArea.rect(w.toDouble(), h.toDouble())
    val shape = Path().apply {
        ReelsSafeArea.outline(w.toDouble(), h.toDouble()).forEachIndexed { i, p ->
            if (i == 0) moveTo(p.x.toFloat(), p.y.toFloat()) else lineTo(p.x.toFloat(), p.y.toFloat())
        }
        close()
    }
    val mask = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(0f, 0f, w, h))
        addPath(shape)
    }
    drawPath(mask, Color.Black.copy(alpha = 0.42f))
    drawPath(shape, Color.White.copy(alpha = 0.85f),
        style = Stroke(width = density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5 * density, 3 * density))))
    drawIntoCanvas { canvas ->
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(204, 255, 255, 255)
            textSize = 9 * density
            isFakeBoldText = true
        }
        canvas.nativeCanvas.drawText("Reels 安全區", area.left.toFloat() + 4 * density, area.top.toFloat() + 12 * density, paint)
    }
}
