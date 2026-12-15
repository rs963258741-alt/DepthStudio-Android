package com.bananaflow.depthstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.core.DepthDataSource
import com.bananaflow.depthstudio.core.DepthEntry
import com.bananaflow.depthstudio.core.DepthManualNodes
import com.bananaflow.depthstudio.core.DiveAverageSpeeds
import com.bananaflow.depthstudio.core.EarlyTurnPlan
import com.bananaflow.depthstudio.core.EarlyTurnRules
import com.bananaflow.depthstudio.core.PoolFormat
import com.bananaflow.depthstudio.core.WatchTurnInputs

private val Orange = Color(1f, 0.62f, 0.2f)
private val Yellow = Color(1f, 0.85f, 0.2f)

/** 手錶數據 / 手動節點（無需手錶） (1.8). Entering the manual nodes always asks first; 取消 keeps the current source. */
@Composable
fun DataSourcePicker(source: DepthDataSource, onChange: (DepthDataSource) -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DepthDataSource.entries.forEach { option ->
            val selected = option == source
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) DepthStudioColors.Cyan else Color.White.copy(alpha = 0.10f))
                    .clickable {
                        if (option == DepthDataSource.MANUAL && source != DepthDataSource.MANUAL) confirming = true
                        else onChange(option)
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(option.title, color = if (selected) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("手動節點（無需手錶）") },
            text = { Text(DepthDataSource.MANUAL_REMINDER) },
            confirmButton = { TextButton({ confirming = false; onChange(DepthDataSource.MANUAL) }) { Text("繼續") } },
            dismissButton = { TextButton({ confirming = false }) { Text("取消") } },
        )
    }
}

/** One optional depth field (m) with its own error line (iOS `OptionalDepthField`). */
@Composable
fun OptionalDepthField(title: String, text: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(104.dp))
            DecimalField(text, onChange, "選填", focus::clearFocus)
            Text("m", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Box(Modifier.weight(1f))
            if (text.isNotEmpty()) SmallButton("清除", { onChange("") }, color = DepthStudioColors.Muted)
        }
        if (DepthEntry.of(text) == DepthEntry.Invalid) {
            Text("請輸入大於 0 的數字（公尺，可含小數）；這一欄目前不套用。", color = Orange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DecimalField(value: String, onChange: (String) -> Unit, placeholder: String, onDone: () -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(placeholder, fontSize = 12.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.width(96.dp),
        textStyle = TextStyle(fontSize = 13.sp, color = Color.White),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = DepthStudioColors.Cyan),
    )
}

/** 02 (watch log): 宣告深度 and Early Turn 深度, shared by the three sync modes (1.8.1). */
@Composable
fun WatchEarlyTurnFields(inputs: WatchTurnInputs, plan: EarlyTurnPlan, onChange: (WatchTurnInputs) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("宣告深度與 Early Turn", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        OptionalDepthField("宣告深度", inputs.declaredText) { onChange(inputs.copy(declaredText = it)) }
        OptionalDepthField("Early Turn 深度", inputs.earlyTurnText) { onChange(inputs.copy(earlyTurnText = it)) }
        plan.messages.forEach { Text(it, color = Orange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
        HelpText("宣告深度是本次目標，會標在垂直深度指示計上；手錶下潛到 Early Turn 深度時出現黃色標記並保留到潛水結束。不會改變實際最大深度、曲線或平均速率。")
    }
}

/** 下潛平均速率、上升平均速率、整體平均速率 (1.8). */
@Composable
fun AverageSpeedsRow(speeds: DiveAverageSpeeds, estimated: Boolean = false) {
    Row {
        listOf("下潛平均速率" to speeds.descent, "上升平均速率" to speeds.ascent, "整體平均速率" to speeds.overall).forEach { (title, value) ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (estimated) "$title（推算）" else title, color = DepthStudioColors.Muted, fontSize = 10.sp, maxLines = 1)
                Text(DiveAverageSpeeds.text(value), color = DepthStudioColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * 02 in 「手動節點（無需手錶）」 (1.8, mirrors iOS `ManualNodesPanel`): the real maximum depth and
 * the three times (marked from the video or typed).
 */
@Composable
fun ManualNodesPanel(nodes: DepthManualNodes, onChange: (DepthManualNodes) -> Unit, playback: PlaybackController) {
    val focus = LocalFocusManager.current
    var depthText by remember { mutableStateOf(nodes.maximumDepth?.let { DepthManualNodes.depthString(it) } ?: "") }
    var entryField by remember { mutableStateOf<DepthManualNodes.Field?>(null) }
    var entryText by remember { mutableStateOf("") }
    var entryError by remember { mutableStateOf<String?>(null) }
    val duration = if (playback.hasVideo && playback.duration > 0) playback.duration else null
    val problems = nodes.problems(duration)
    val profile = nodes.profile(duration)

    fun set(value: Double?, field: DepthManualNodes.Field) {
        entryError = null
        onChange(nodes.withTime(value?.let { Math.round(it * 1000) / 1000.0 }, field))
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("手動節點摘要", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("推算", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.clip(CircleShape).background(Orange).padding(horizontal = 7.dp, vertical = 2.dp))
        }
        HelpText("HUD 的深度與速率依你輸入的最大深度和三個時間推算，不是手錶實測；水溫沒有來源，不會顯示。")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("實際最大深度", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(104.dp))
            DecimalField(depthText, { text ->
                depthText = text
                val trimmed = text.trim().replace(',', '.')
                onChange(nodes.copy(maximumDepth = if (trimmed.isEmpty()) null else trimmed.toDoubleOrNull() ?: Double.NaN))
            }, "例如 30", focus::clearFocus)
            Text("m", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        OptionalDepthField("宣告深度", nodes.declaredText) { onChange(nodes.copy(declaredText = it)) }
        val turn = EarlyTurnRules.manualPlan(DepthEntry.of(nodes.declaredText), profile)
        turn.messages.forEach {
            Text(it, color = if (turn.turnDepth != null) Yellow else DepthStudioColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        listOf(DepthManualNodes.Field.START, DepthManualNodes.Field.BOTTOM, DepthManualNodes.Field.SURFACE).forEach { field ->
            val time = nodes.time(field)
            val depth = nodes.maximumDepth?.takeIf { it.isFinite() && it > 0 }
                ?.let { if (field == DepthManualNodes.Field.BOTTOM) "${DepthManualNodes.depthString(it)} m" else "0 m" } ?: "—"
            val start = nodes.startTime
            val since = if (time != null && start != null && time >= start) "${DepthManualNodes.secondsString(time - start)} 秒" else "—"
            val hasProblem = problems.any { it.field == field }
            var menu by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(field.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("$depth・自下潛 $since", color = DepthStudioColors.Muted, fontSize = 11.sp)
                }
                Text(
                    time?.let { PoolFormat.preciseClock(it) } ?: "未標記",
                    color = when { time == null -> DepthStudioColors.Muted; hasProblem -> Orange; else -> Color.White },
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape)
                        .border(1.dp, (if (hasProblem) Orange else DepthStudioColors.Cyan).copy(alpha = 0.5f), CircleShape)
                        .clickable(enabled = time != null && playback.hasVideo) { playback.seek(time!!) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
                PillButton("標記", { set(playback.preciseTime, field) }, selected = playback.hasVideo, enabled = playback.hasVideo)
                Box {
                    Icon(Icons.Filled.MoreVert, "「${field.title}」的時間選項", tint = DepthStudioColors.Muted,
                        modifier = Modifier.size(28.dp).clip(CircleShape).clickable { menu = true }.padding(2.dp))
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("輸入時間…") }, onClick = { menu = false; entryText = ""; entryField = field })
                        listOf(-0.1 to "−0.1 秒", 0.1 to "+0.1 秒", -1.0 to "−1 秒", 1.0 to "+1 秒").forEach { (delta, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                menu = false
                                time?.let { set(maxOf(0.0, it + delta), field) }
                            })
                        }
                        if (time != null) {
                            DropdownMenuItem(text = { Text("重設此點", color = Color(0xFFFF6B6B)) }, onClick = { menu = false; set(null, field) })
                        }
                    }
                }
            }
        }
        problems.forEach { Text("⚠︎ ${it.message}", color = Orange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
        entryError?.let { Text(it, color = Orange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
        AverageSpeedsRow(profile?.averageSpeeds ?: DiveAverageSpeeds(null, null, null), estimated = true)
    }

    entryField?.let { field ->
        AlertDialog(
            onDismissRequest = { entryField = null },
            title = { Text("輸入影片時間") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("「${field.title}」：格式為 分:秒 或 分:秒.小數（例如 00:30.5），也可以直接輸入秒數。" +
                        (duration?.let { "影片長度 ${PoolFormat.preciseClock(it)}。" } ?: ""), fontSize = 13.sp)
                    OutlinedTextField(entryText, { entryText = it }, singleLine = true, placeholder = { Text("例如 00:30.5") })
                }
            },
            confirmButton = {
                TextButton({
                    entryField = null
                    val seconds = PoolFormat.parseTime(entryText, duration)
                    if (seconds == null) entryError = "無法辨識時間「$entryText」，請輸入例如 00:30.5（分:秒.小數）或 30.5（秒）。"
                    else set(seconds, field)
                }) { Text("確定") }
            },
            dismissButton = { TextButton({ entryField = null }) { Text("取消") } },
        )
    }
}
