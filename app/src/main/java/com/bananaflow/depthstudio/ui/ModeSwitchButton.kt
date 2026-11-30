package com.bananaflow.depthstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Small capsule showing the current mode; tapping returns to the picker (mirrors iOS `ModeSwitchButton`). */
@Composable
fun ModeSwitchButton(title: String, onClick: () -> Unit) {
    val cyan = DepthStudioColors.Cyan
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(cyan.copy(alpha = 0.12f))
            .border(1.dp, cyan.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "目前為${title}模式，點一下切換模式" }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = cyan, modifier = Modifier.size(14.dp))
        Text(title, color = cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

