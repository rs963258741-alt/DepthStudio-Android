package com.bananaflow.depthstudio.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.R

/** Title row of a mode screen: app name, mode switch, 「?」 and the logo. */
@Composable
fun ModeHeader(modeTitle: String, onSwitchMode: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("DEPTH STUDIO", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, maxLines = 1)
            Text("DIVE DATA · VIDEO STUDIO", color = DepthStudioColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp)
        }
        ModeSwitchButton(title = modeTitle, onClick = onSwitchMode)
        HelpToggleButton()
        Image(painterResource(R.drawable.jiaoliu_logo), "蕉流自潛", modifier = Modifier.size(width = 46.dp, height = 40.dp))
    }
}

/** One of the two import cards (潛水紀錄 / 影片). */
@Composable
fun ImportCard(title: String, subtitle: String, subtitleIsHelp: Boolean, icon: ImageVector, loading: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DepthStudioColors.Background)
            .border(1.dp, DepthStudioColors.Cyan.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .clickable(enabled = !loading, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = DepthStudioColors.Cyan, modifier = Modifier.size(26.dp))
            Box(Modifier.weight(1f))
            if (loading) CircularProgressIndicator(color = DepthStudioColors.Cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        }
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        HelpText(subtitle, isHelp = subtitleIsHelp, size = 11.sp)
    }
}

/** The empty stage before a video is imported. */
@Composable
fun EmptyStageBackground() {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0.04f, 0.20f, 0.28f), Color(0.015f, 0.055f, 0.085f)))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.VideoCall, null, tint = DepthStudioColors.Cyan, modifier = Modifier.size(34.dp))
            Text("匯入潛水影片以開始預覽", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            HelpText("HUD 位置可先在畫面上調整", size = 12.sp)
        }
    }
}

/** Semi-transparent floating preview (預覽影像) at the top right. */
@Composable
fun FloatingPreviewPanel(aspect: Double, onClose: () -> Unit, content: @Composable () -> Unit) {
    val (w, h) = if (aspect >= 1) 250.0 to 250.0 / aspect else minOf(170.0, 300 * aspect).let { it to it / aspect }
    Box(Modifier.padding(top = 8.dp, end = 12.dp)) {
        Box(
            Modifier
                .size(w.dp, h.dp)
                .shadow(10.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, DepthStudioColors.Cyan.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .alpha(0.88f),
        ) { content() }
        Icon(
            Icons.Filled.Cancel, "關閉預覽影像", tint = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClose),
        )
    }
}

/** A compact copy of the preview pinned at the top while the sync settings fill the screen. */
@Composable
fun DockedPreviewPanel(aspect: Double, playback: PlaybackController, content: @Composable () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(10.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(DepthStudioColors.Card)
            .border(1.dp, DepthStudioColors.Cyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val height = 200.0
        val width = height * aspect
        Box(
            Modifier
                .size(width = width.coerceAtMost(340.0).dp, height = (width.coerceAtMost(340.0) / aspect).dp)
                .clip(RoundedCornerShape(10.dp)),
        ) { content() }
        PlaybackControls(playback)
    }
}

/** Shares an exported video (分享／另存輸出影片). */
fun shareVideo(context: android.content.Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "分享輸出影片"))
}

@Composable
fun rememberContext() = LocalContext.current
