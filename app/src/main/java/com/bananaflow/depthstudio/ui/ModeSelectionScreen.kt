package com.bananaflow.depthstudio.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.DiveMode
import com.bananaflow.depthstudio.R

val DiveMode.icon: ImageVector
    get() = when (this) {
        DiveMode.DEPTH -> Icons.Filled.VerticalAlignBottom
        DiveMode.POOL -> Icons.Filled.Pool
    }

/** First screen after the launch animation: pick 深度潛水 or 泳池平潛 (mirrors iOS `ModeSelectionView`). */
@Composable
fun ModeSelectionScreen(onSelect: (DiveMode) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DepthStudioColors.Background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 34.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        AppHeader()

        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("選擇潛水模式", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "兩種模式使用不同的數據與 HUD 介面。進入後可從右上角的模式按鈕回到這裡。",
                color = DepthStudioColors.Muted, fontSize = 13.sp,
            )
        }

        DiveMode.entries.forEach { mode ->
            ModeCard(mode = mode, onClick = { onSelect(mode) })
        }

        PrivacyPolicyLink()
    }
}

/** Public privacy policy page (required by Google Play in the app and in the store listing). */
const val PRIVACY_POLICY_URL = "https://bananaflow-freediving.vercel.app/depthstudio/privacy/"

@Composable
fun PrivacyPolicyLink() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Text(
        "隱私權政策 Privacy Policy",
        color = DepthStudioColors.Muted,
        fontSize = 12.sp,
        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(PRIVACY_POLICY_URL)),
                    )
                }
            }
            .padding(vertical = 12.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun AppHeader() {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("DEPTH STUDIO", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
            Text("DIVE DATA · VIDEO STUDIO", color = DepthStudioColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp)
        }
        Image(
            painter = painterResource(R.drawable.jiaoliu_logo),
            contentDescription = "蕉流自潛",
            modifier = Modifier.size(width = 54.dp, height = 46.dp),
        )
    }
}

@Composable
private fun ModeCard(mode: DiveMode, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val cyan = DepthStudioColors.Cyan
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DepthStudioColors.Card)
            .border(1.dp, cyan.copy(alpha = 0.22f), shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "進入${mode.title}模式" }
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(cyan.copy(alpha = 0.14f))
                    .border(1.dp, cyan.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(mode.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(mode.tag, color = cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                Text(mode.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = DepthStudioColors.Muted)
        }

        Text(mode.subtitle, color = DepthStudioColors.Muted, fontSize = 13.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            mode.highlights.forEach { item ->
                Text(
                    item,
                    color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.07f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }
}

