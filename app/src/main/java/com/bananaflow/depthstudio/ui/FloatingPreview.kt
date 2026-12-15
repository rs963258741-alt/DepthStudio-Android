package com.bananaflow.depthstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.core.StudioFormat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 「預覽影像」 sizes (1.8, as iOS): small is the size of 1.7, medium and large are 1.35 and
 * 1.70 times as wide. When the screen cannot hold the large one, medium and large shrink.
 */
enum class FloatingPreviewSize(val factor: Float, val title: String) {
    SMALL(1f, "小"), MEDIUM(1.35f, "中"), LARGE(1.70f, "大"),
}

/** Size and place of the floating preview (dp; origin null = top-right corner). Kept while the screen is open. */
data class FloatingPreviewPlacement(val size: FloatingPreviewSize = FloatingPreviewSize.SMALL, val origin: Offset? = null)

private const val MARGIN = 8f
private const val BAR_HEIGHT = 30f
private const val CONTROLS_HEIGHT = 36f

/** The video's size (dp) for [size] in a screen area of [containerW] × [containerH] (iOS `videoSize`). */
fun floatingVideoSize(aspect: Double, size: FloatingPreviewSize, containerW: Float, containerH: Float): Pair<Float, Float> {
    val a = aspect.toFloat()
    val baseW = if (a >= 1) 250f else min(170f, 300f * a)
    val baseH = baseW / a
    val availableW = max(80f, containerW - 2 * MARGIN)
    val availableH = max(80f, containerH * 0.75f - BAR_HEIGHT - CONTROLS_HEIGHT)
    val room = min(availableW / baseW, availableH / baseH)
    val largest = FloatingPreviewSize.LARGE.factor
    val factor = when {
        room >= largest -> size.factor
        room >= 1.2f -> listOf(1f, 1 + (room - 1) / 2, room)[size.ordinal]
        else -> size.factor * room / largest
    }
    return (baseW * factor).roundToInt().toFloat() to (baseH * factor).roundToInt().toFloat()
}

/**
 * Semi-transparent floating preview (1.8): three sizes (小／中／大); dragging the video or the
 * top bar moves the window, which stays where it is let go and is kept inside the screen; its
 * own play button and timeline drive the same player as the main preview. The HUD in the
 * window is locked (edit it in 「影像與 HUD 預覽」). Place it in a full-screen Box.
 */
@Composable
fun FloatingPreviewPanel(
    aspect: Double,
    playback: PlaybackController,
    placement: FloatingPreviewPlacement,
    onPlacement: (FloatingPreviewPlacement) -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val containerW = maxWidth.value
        val containerH = maxHeight.value
        val (videoW, videoH) = floatingVideoSize(aspect, placement.size, containerW, containerH)
        val panelW = max(videoW, 176f)
        val panelH = BAR_HEIGHT + videoH + CONTROLS_HEIGHT
        fun clamped(point: Offset): Offset = Offset(
            point.x.coerceIn(MARGIN, max(MARGIN, containerW - panelW - MARGIN)),
            point.y.coerceIn(MARGIN, max(MARGIN, containerH - panelH - MARGIN)),
        )
        var live by remember { mutableStateOf<Offset?>(null) }
        val origin = clamped(live ?: placement.origin ?: Offset(containerW - panelW - 12, MARGIN))
        val currentOrigin by rememberUpdatedState(origin)
        val currentPlacement by rememberUpdatedState(placement)
        val clampFn: (Offset) -> Offset = { clamped(it) }
        val clamp by rememberUpdatedState(clampFn)
        val move = Modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragEnd = {
                    live?.let { onPlacement(currentPlacement.copy(origin = it)) }
                    live = null
                },
                onDragCancel = { live = null },
            ) { change, drag ->
                change.consume()
                live = clamp((live ?: currentOrigin) + Offset(drag.x / density, drag.y / density))
            }
        }

        Column(
            Modifier
                .offset(origin.x.dp, origin.y.dp)
                .size(panelW.dp, panelH.dp)
                .shadow(10.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .border(1.dp, DepthStudioColors.Cyan.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.height(BAR_HEIGHT.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.width(96.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.12f))) {
                    FloatingPreviewSize.entries.forEach { option ->
                        val selected = option == placement.size
                        Box(
                            Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(7.dp))
                                .background(if (selected) DepthStudioColors.Cyan else Color.Transparent)
                                .clickable { onPlacement(placement.copy(size = option)) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(option.title, color = if (selected) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                // The empty part of the bar moves the window too.
                Box(Modifier.weight(1f).fillMaxHeight().then(move))
                Icon(
                    Icons.Filled.Cancel, "關閉預覽影像", tint = Color.White,
                    modifier = Modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f)).clickable(onClick = onClose),
                )
            }
            Box(Modifier.size(videoW.dp, videoH.dp).clip(RoundedCornerShape(8.dp))) {
                Box(Modifier.fillMaxSize().alpha(0.92f)) { content() }
                // The HUD here is locked: touches only move the window.
                Box(Modifier.fillMaxSize().then(move))
            }
            Row(
                Modifier.height(CONTROLS_HEIGHT.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))
                        .clickable(enabled = playback.hasVideo) { playback.togglePlayback() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playback.isPlaying) "暫停" else "播放",
                        tint = DepthStudioColors.Cyan, modifier = Modifier.size(16.dp))
                }
                val end = maxOf(playback.duration, 0.1).toFloat()
                Slider(
                    value = playback.currentTime.toFloat().coerceIn(0f, end),
                    onValueChange = { playback.seek(it.toDouble()) },
                    valueRange = 0f..end, enabled = playback.hasVideo,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = DepthStudioColors.Cyan, activeTrackColor = DepthStudioColors.Cyan),
                )
                Text(StudioFormat.clock(playback.currentTime), color = DepthStudioColors.Muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}
