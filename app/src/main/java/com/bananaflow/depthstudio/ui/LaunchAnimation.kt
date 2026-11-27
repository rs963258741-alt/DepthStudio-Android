package com.bananaflow.depthstudio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** Full-screen launch animation (mirrors iOS `DepthStudioLaunchAnimation`). */
@Composable
fun LaunchAnimation() {
    val ring = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { ring.animateTo(1f, tween(1_150, easing = FastOutSlowInEasing)) }
        delay(250)
        title.animateTo(1f, tween(1_000))
    }
    val infinite = rememberInfiniteTransition(label = "launch")
    val glow by infinite.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_800), RepeatMode.Reverse), label = "glow",
    )
    val wavePhase by infinite.animateFloat(
        initialValue = 0f, targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3_200, easing = LinearEasing)), label = "wave",
    )
    val cyan = DepthStudioColors.Cyan

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DepthStudioColors.Background)
            .background(Brush.radialGradient(listOf(cyan.copy(alpha = 0.16f), Color.Transparent), radius = 900f))
            .clearAndSetSemantics { contentDescription = "蕉流自潛 Depth Studio 啟動畫面" },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.jiaoliu_logo),
                contentDescription = null,
                modifier = Modifier.size(width = 56.dp, height = 46.dp).alpha(0.15f + 0.85f * title.value),
            )

            Box(Modifier.size(156.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(156.dp)) {
                    val stroke = 2.2.dp.toPx()
                    drawCircle(cyan.copy(alpha = 0.10f), style = Stroke(width = 1.dp.toPx()))
                    drawArc(
                        brush = Brush.sweepGradient(
                            listOf(Color.White.copy(alpha = 0.9f), cyan, Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.9f)),
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * ring.value,
                        useCenter = false,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    val glowRadius = 70.dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(cyan.copy(alpha = 0.05f + 0.13f * glow), Color.Transparent),
                            center = center, radius = glowRadius,
                        ),
                        radius = glowRadius,
                    )
                    drawCircle(cyan, radius = 3.dp.toPx(), center = center + Offset(71.dp.toPx(), -31.dp.toPx()))
                }
                Icon(Icons.Filled.Pool, contentDescription = null, tint = Color.White, modifier = Modifier.size(68.dp))
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.alpha(title.value).offset(y = (10 * (1 - title.value)).dp),
            ) {
                Text("DEPTH STUDIO", color = cyan, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 4.5.sp)
                Text("DIVE DATA · VIDEO STUDIO", color = DepthStudioColors.Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.4.sp)
            }

            Canvas(Modifier.padding(top = 4.dp).width(215.dp).height(38.dp)) {
                drawPath(wavePath(wavePhase, 6.dp.toPx(), closed = true), cyan.copy(alpha = 0.16f))
                drawPath(wavePath(wavePhase + 1.1f, 4.5.dp.toPx(), closed = false), cyan.copy(alpha = 0.75f), style = Stroke(width = 1.4.dp.toPx()))
            }
        }
    }
}

private fun DrawScope.wavePath(phase: Float, amplitude: Float, closed: Boolean): Path {
    val path = Path()
    val steps = 64
    for (step in 0..steps) {
        val progress = step / steps.toFloat()
        val x = progress * size.width
        val y = size.height / 2 + sin(progress * 2 * PI.toFloat() + phase) * amplitude
        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    if (closed) {
        path.lineTo(size.width, size.height)
        path.lineTo(0f, size.height)
        path.close()
    }
    return path
}
