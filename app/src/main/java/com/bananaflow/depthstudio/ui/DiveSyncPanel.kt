package com.bananaflow.depthstudio.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.core.DiveLogLandmarks
import com.bananaflow.depthstudio.core.DiveSample
import com.bananaflow.depthstudio.core.DiveSyncMode
import com.bananaflow.depthstudio.core.DiveSyncState
import com.bananaflow.depthstudio.core.MaximumDepthEvent
import com.bananaflow.depthstudio.core.PoolFormat
import com.bananaflow.depthstudio.core.SyncPoint
import com.bananaflow.depthstudio.core.fixed
import com.bananaflow.depthstudio.core.roundedAway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

private val SyncOrange = Color(1.0f, 0.58f, 0.15f)
private val SyncBlue = Color(0.30f, 0.62f, 1.0f)
private val SyncGreen = Color(0.30f, 0.85f, 0.40f)
private val WarningOrange = Color(1.0f, 0.62f, 0.2f)

private sealed interface SyncEntry {
    data class Video(val anchor: SyncPoint) : SyncEntry
    data object WatchPoint : SyncEntry
}

/**
 * 時間同步: the sync mode picker and the chosen mode's settings (mirrors iOS `DiveSyncPanel`).
 * Every change goes through [DiveSyncState], the one sync the preview and the export use.
 */
@Composable
fun DiveSyncPanel(
    state: DiveSyncState,
    onState: (DiveSyncState) -> Unit,
    landmarks: DiveLogLandmarks?,
    samples: List<DiveSample>,
    playback: PlaybackController,
    videoUri: Uri?,
) {
    val help = LocalHelp.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var entry by remember { mutableStateOf<SyncEntry?>(null) }
    var entryText by remember { mutableStateOf("") }
    var delayText by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var pickingWatchPoint by remember { mutableStateOf(false) }
    val hasVideo = playback.hasVideo
    val videoDuration = playback.duration.takeIf { it > 0 }

    fun show(text: String, isError: Boolean = false) {
        message = text
        messageIsError = isError
    }

    fun apply(time: Double, anchor: SyncPoint) {
        state.problem(time, anchor, videoDuration)?.let {
            show(it + "未套用。", isError = true)
            return
        }
        val next = state.set(anchor, time, landmarks)
        onState(next)
        var text = "已將「${anchor.title}」設為 ${DiveSyncState.clock(time)}。"
        if (anchor == SyncPoint.MAXIMUM && next.mode != DiveSyncMode.MANUAL && next.computedDelay(landmarks) != null) {
            text += "已套用偏移 ${DiveSyncState.signedSeconds(next.delay)}（${DiveSyncState.describe(next.delay)}）。"
        }
        show(text)
    }

    fun capture(anchor: SyncPoint) {
        playback.pause()
        apply(playback.preciseTime, anchor)
    }

    fun beginEntry(target: SyncEntry, current: Double?) {
        entryText = current?.let { DiveSyncState.clock(it) } ?: ""
        entry = target
    }

    fun applyTypedDelay() {
        focusManager.clearFocus()
        val value = DiveSyncState.parseDelay(delayText)
        if (value == null) {
            show("無法辨識「${delayText}」，請輸入秒數，例如 +7.3 或 -12（範圍 ±3600 秒）。", isError = true)
            return
        }
        val next = state.withDelay(value)
        onState(next)
        delayText = ""
        show("已套用偏移 ${DiveSyncState.signedSeconds(next.delay)}。")
    }

    @Composable
    fun anchorRow(anchor: SyncPoint, title: String, required: Boolean) {
        val time = state.videoTime(anchor)
        var menuOpen by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(if (required) "必填" else "選填", color = if (required) DepthStudioColors.Cyan else DepthStudioColors.Muted, fontSize = 11.sp)
            }
            Text(
                time?.let { DiveSyncState.clock(it) } ?: "未設定",
                color = when {
                    time == null -> DepthStudioColors.Muted
                    anchor == SyncPoint.MAXIMUM -> SyncOrange
                    else -> Color.White
                },
                fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .border(1.dp, DepthStudioColors.Cyan.copy(alpha = 0.35f), CircleShape)
                    .clickable(enabled = time != null && hasVideo) {
                        playback.pause()
                        playback.seek(time!!)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
            SmallButton(if (time == null) "擷取時間" else "重新擷取", { capture(anchor) }, enabled = hasVideo, filled = true)
            Box {
                Icon(Icons.Filled.MoreVert, "${title}選項", tint = DepthStudioColors.Muted,
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable { menuOpen = true }.padding(2.dp))
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("輸入時間…") }, onClick = {
                        menuOpen = false
                        beginEntry(SyncEntry.Video(anchor), time)
                    })
                    if (time != null) {
                        DropdownMenuItem(text = { Text("清除", color = Color(0xFFFF6B6B)) }, onClick = {
                            menuOpen = false
                            onState(state.set(anchor, null, landmarks))
                            show("已清除「${anchor.title}」。")
                        })
                    }
                }
            }
        }
    }

    @Composable
    fun watchMaximumInfo() {
        val marks = landmarks ?: return
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "手錶最大深度 ${marks.maximumDepth.fixed(1)} m｜手錶時間 ${DiveSyncState.clock(marks.maximumTime(state.maximumEvent))}",
                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            )
            if (marks.holdDuration > 0.05) {
                HelpText("最大深度停留 ${marks.holdDuration.fixed(0)} 秒（${DiveSyncState.clock(marks.firstMaximumTime)}–${DiveSyncState.clock(marks.lastMaximumTime)}）。影片時間請標記同一個事件：")
                MenuPicker("手錶基準點", MaximumDepthEvent.entries, state.maximumEvent, { it.title }) {
                    onState(state.withMaximumEvent(it, landmarks))
                }
            }
        }
    }

    @Composable
    fun pendingNotice() {
        val pending = state.pendingCalculation(landmarks)
        if (pending != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("目前套用的偏移為 ${DiveSyncState.signedSeconds(state.delay)}（手動調整），依最大深度計算為 ${DiveSyncState.signedSeconds(pending)}。",
                    color = WarningOrange, fontSize = 12.sp)
                SmallButton("套用計算結果", {
                    state.applyCalculation(landmarks)?.let {
                        onState(it)
                        show("已套用最大深度計算的偏移 ${DiveSyncState.signedSeconds(it.delay)}。")
                    }
                })
            }
        } else if (state.videoMaximum == null && abs(state.delay) > 0.004) {
            Text("尚未設定影片抵達最大深度時間；目前沿用偏移 ${DiveSyncState.signedSeconds(state.delay)}。", color = DepthStudioColors.Muted, fontSize = 11.sp)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MenuPicker("同步模式", DiveSyncMode.entries, state.mode, { "${it.title} ${it.englishTitle}" }) {
            onState(state.select(it))
            pickingWatchPoint = false
            message = null
        }
        if (landmarks == null) {
            Text("請先匯入潛水紀錄（FIT／UDDF）：需要手錶的深度數據才能同步。", color = WarningOrange, fontSize = 12.sp)
        }
        when (state.mode) {
            DiveSyncMode.SMART -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                watchMaximumInfo()
                anchorRow(SyncPoint.MAXIMUM, "影片抵達最大深度時間", true)
                pendingNotice()
                if (state.videoMaximum == null && landmarks != null) {
                    HelpText("播放到抵達最大深度的畫面，按「擷取時間」或輸入時間，即可自動計算偏移。")
                }
            }
            DiveSyncMode.ADVANCED -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                watchMaximumInfo()
                anchorRow(SyncPoint.DESCENT_START, "開始下潛時間", false)
                anchorRow(SyncPoint.MAXIMUM, "抵達最大深度時間", true)
                anchorRow(SyncPoint.SURFACE, "回到水面時間", false)
                pendingNotice()
            }
            DiveSyncMode.MANUAL -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                anchorRow(SyncPoint.MAXIMUM, "影片抵達最大深度時間", false)
                if (landmarks != null && videoDuration != null && hasVideo) {
                    DiveSyncTimeline(
                        samples = samples.sortedBy { it.elapsedSeconds }, landmarks = landmarks, state = state,
                        videoDuration = videoDuration, playback = playback, videoUri = videoUri, pickingWatchPoint = pickingWatchPoint,
                        onDelayChange = { onState(state.withDelay(it)) },
                        onPickWatchTime = { time ->
                            onState(state.withPointWatchTime(time))
                            pickingWatchPoint = false
                            show("已選取手錶時間點 ${DiveSyncState.clock(time)}。")
                        },
                    )
                } else {
                    HelpText("匯入影片與潛水紀錄後，這裡會顯示影片時間軸與手錶深度曲線。")
                }
                // 數據時間偏移
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row {
                        Text("數據時間偏移", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(DiveSyncState.signedSeconds(state.delay), color = DepthStudioColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = state.delay.coerceIn(-DiveSyncState.SLIDER_LIMIT, DiveSyncState.SLIDER_LIMIT).toFloat(),
                        onValueChange = { onState(state.withDelay((it * 10.0).roundedAway() / 10)) },
                        valueRange = (-DiveSyncState.SLIDER_LIMIT).toFloat()..DiveSyncState.SLIDER_LIMIT.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = DepthStudioColors.Cyan, activeTrackColor = DepthStudioColors.Cyan),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(-1.0 to "−1 秒", -0.1 to "−0.1 秒", 0.1 to "+0.1 秒", 1.0 to "+1 秒").forEach { (step, label) ->
                            SmallButton(label, { onState(state.nudge(step)) }, Modifier.weight(1f))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = delayText, onValueChange = { delayText = it }, singleLine = true,
                            placeholder = { Text("輸入偏移秒數，例如 +7.3", fontSize = 12.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { applyTypedDelay() }),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = DepthStudioColors.Cyan, focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                        )
                        SmallButton("套用", { applyTypedDelay() })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallButton("自動對齊最大深度點", {
                            state.applyCalculation(landmarks)?.let {
                                onState(it)
                                show("已自動對齊：偏移 ${DiveSyncState.signedSeconds(it.delay)}。")
                            }
                        }, enabled = state.computedDelay(landmarks) != null, color = DepthStudioColors.Muted)
                        SmallButton("重設偏移", { onState(state.withDelay(0.0)) }, color = DepthStudioColors.Muted)
                    }
                    HelpText("數據顯示太快：將數據延後（＋）。\n數據顯示太慢：將數據提前（−）。")
                    HelpText("滑桿範圍 −120 至 +120 秒，可直接輸入超出範圍的秒數；精度 0.1 秒。")
                }
                // 任意時間點定位
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("任意時間點定位", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    HelpText("影片沒有拍到最大深度時：選擇影片中的一個時間點，再在手錶深度曲線上選擇代表同一事件的時間點，系統依兩點計算偏移，之後可再微調。請自行確認兩點確實是同一事件，這不代表精確同步。")
                    anchorRow(SyncPoint.POINT, "影片時間點", false)
                    var watchMenu by remember { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("手錶時間點", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(state.pointWatchTime?.let { DiveSyncState.clock(it) } ?: "未設定",
                                color = if (state.pointWatchTime == null) DepthStudioColors.Muted else SyncGreen, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        SmallButton(if (pickingWatchPoint) "點選曲線中…" else "在曲線上點選", { pickingWatchPoint = !pickingWatchPoint },
                            enabled = landmarks != null && hasVideo, color = if (pickingWatchPoint) SyncGreen else DepthStudioColors.Cyan)
                        Box {
                            Icon(Icons.Filled.MoreVert, "手錶時間點選項", tint = DepthStudioColors.Muted,
                                modifier = Modifier.size(28.dp).clip(CircleShape).clickable(enabled = landmarks != null) { watchMenu = true }.padding(2.dp))
                            DropdownMenu(watchMenu, { watchMenu = false }) {
                                DropdownMenuItem(text = { Text("輸入手錶時間…") }, onClick = {
                                    watchMenu = false
                                    beginEntry(SyncEntry.WatchPoint, state.pointWatchTime)
                                })
                                if (state.pointWatchTime != null) {
                                    DropdownMenuItem(text = { Text("清除", color = Color(0xFFFF6B6B)) }, onClick = {
                                        watchMenu = false
                                        onState(state.withPointWatchTime(null))
                                    })
                                }
                            }
                        }
                    }
                    SmallButton("以兩點計算偏移", {
                        state.applyPoint()?.let {
                            onState(it)
                            show("已依兩個定位點計算偏移 ${DiveSyncState.signedSeconds(it.delay)}；請確認兩點是同一事件後再微調。")
                        }
                    }, enabled = state.pointVideoTime != null && state.pointWatchTime != null, filled = true)
                }
            }
        }
        if (hasVideo) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row {
                    Text(if (help.isShown) "影片位置微調（只移動影片，不改變數據偏移）" else "影片位置微調",
                        color = DepthStudioColors.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text(DiveSyncState.clock(playback.currentTime), color = DepthStudioColors.Cyan, fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VideoStepButton("上一影格", Icons.Filled.SkipPrevious, Modifier.weight(1f)) { playback.stepFrames(-1) }
                    VideoStepButton("後退 0.1 秒", Icons.Filled.FastRewind, Modifier.weight(1f)) { playback.stepPrecisely(-0.1) }
                    VideoStepButton("前進 0.1 秒", Icons.Filled.FastForward, Modifier.weight(1f)) { playback.stepPrecisely(0.1) }
                    VideoStepButton("下一影格", Icons.Filled.SkipNext, Modifier.weight(1f)) { playback.stepFrames(1) }
                }
            }
        }
        message?.let { Text(it, color = if (messageIsError) Color(0xFFFF6B6B) else DepthStudioColors.Muted, fontSize = 12.sp) }
        Divider()
        if (help.isShown) {
            Text(state.mode.audience, color = DepthStudioColors.Muted, fontSize = 11.sp)
        }
        SmallButton("重設同步", {
            onState(state.reset())
            delayText = ""
            pickingWatchPoint = false
            show("已重設同步：清除所有定位時間，偏移回到 0 秒。")
        }, color = Color(0xFFFF6B6B))
    }

    val target = entry
    if (target != null) {
        val format = "格式為 分:秒 或 分:秒.小數（例如 00:42.3），也可以直接輸入秒數。"
        val hint = when (target) {
            is SyncEntry.Video -> videoDuration?.let { format + "影片長度 ${DiveSyncState.clock(it)}。" } ?: format
            SyncEntry.WatchPoint -> landmarks?.let { format + "手錶紀錄 ${DiveSyncState.clock(it.firstSampleTime)}–${DiveSyncState.clock(it.lastSampleTime)}。" } ?: format
        }
        AlertDialog(
            onDismissRequest = { entry = null },
            title = { Text(if (target == SyncEntry.WatchPoint) "輸入手錶時間" else "輸入影片時間") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(hint, fontSize = 13.sp)
                    OutlinedTextField(entryText, { entryText = it }, singleLine = true, placeholder = { Text("例如 00:42.3") })
                }
            },
            confirmButton = {
                TextButton({
                    entry = null
                    when (target) {
                        is SyncEntry.Video -> {
                            val seconds = PoolFormat.parseTime(entryText, videoDuration)
                            if (seconds == null) show("無法辨識時間「${entryText}」，請輸入例如 00:42.3（分:秒.小數）或 42.3（秒）。", isError = true)
                            else apply(seconds, target.anchor)
                        }
                        SyncEntry.WatchPoint -> {
                            val seconds = PoolFormat.parseTime(entryText, landmarks?.lastSampleTime)
                            val marks = landmarks
                            when {
                                seconds == null -> show("無法辨識時間「${entryText}」。", isError = true)
                                marks != null && (seconds < marks.firstSampleTime - 0.05 || seconds > marks.lastSampleTime + 0.05) ->
                                    show("手錶時間 ${DiveSyncState.clock(seconds)} 不在手錶紀錄範圍內（${DiveSyncState.clock(marks.firstSampleTime)}–${DiveSyncState.clock(marks.lastSampleTime)}），未套用。", isError = true)
                                else -> {
                                    onState(state.withPointWatchTime(seconds))
                                    show("已設定手錶時間點 ${DiveSyncState.clock(seconds)}。")
                                }
                            }
                        }
                    }
                }) { Text("確定") }
            },
            dismissButton = { TextButton({ entry = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun VideoStepButton(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(DepthStudioColors.Muted.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, title, tint = DepthStudioColors.Muted, modifier = Modifier.size(16.dp))
        Text(title, color = DepthStudioColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * 雙時間軸: the video timeline (fixed) above the watch's depth curve on the same time scale.
 * The curve and its blue maximum marker move with the offset; drag the curve to change it.
 */
@Composable
private fun DiveSyncTimeline(
    samples: List<DiveSample>, landmarks: DiveLogLandmarks, state: DiveSyncState, videoDuration: Double,
    playback: PlaybackController, videoUri: Uri?, pickingWatchPoint: Boolean,
    onDelayChange: (Double) -> Unit, onPickWatchTime: (Double) -> Unit,
) {
    val context = LocalContext.current
    var thumbnails by remember(videoUri) { mutableStateOf<List<Bitmap>>(emptyList()) }
    LaunchedEffect(videoUri) {
        val uri = videoUri ?: return@LaunchedEffect
        thumbnails = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    (0 until 8).mapNotNull { index ->
                        val us = (videoDuration * (index + 0.5) / 8 * 1_000_000).toLong()
                        retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { frame ->
                            val scale = 160f / maxOf(frame.width, frame.height)
                            Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true)
                        }
                    }
                } finally {
                    retriever.release()
                }
            }.getOrDefault(emptyList())
        }
    }
    val watchMaximum = landmarks.maximumTime(state.maximumEvent)
    val delay = state.delay
    fun fraction(time: Double) = (time / maxOf(videoDuration, 0.001)).toFloat()

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row {
            Text("影片時間軸（固定）", color = DepthStudioColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            state.videoMaximum?.let { Text("● 影片最大深度 ${DiveSyncState.clock(it)}", color = SyncOrange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
        }
        Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(6.dp)).background(Color(0.08f, 0.20f, 0.27f))) {
            if (thumbnails.isNotEmpty()) {
                Row(Modifier.fillMaxSize()) {
                    thumbnails.forEach { image ->
                        Image(image.asImageBitmap(), null, contentScale = ContentScale.Crop, alpha = 0.75f, modifier = Modifier.weight(1f).fillMaxSize())
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
                state.videoMaximum?.let { val x = fraction(it) * size.width; drawLine(SyncOrange, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), pathEffect = dash) }
                state.pointVideoTime?.let { val x = fraction(it) * size.width; drawLine(SyncGreen, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), pathEffect = dash) }
                val px = fraction(playback.currentTime).coerceIn(0f, 1f) * size.width
                drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), 2.dp.toPx())
            }
        }
        Row {
            Text("手錶深度曲線（隨偏移移動）", color = DepthStudioColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("● ${landmarks.maximumDepth.fixed(1)} m @ 手錶 ${DiveSyncState.clock(watchMaximum)}", color = SyncBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        var dragStart by remember { mutableStateOf<Double?>(null) }
        val currentDelay by androidx.compose.runtime.rememberUpdatedState(delay)
        val currentOnDelay by androidx.compose.runtime.rememberUpdatedState(onDelayChange)
        val currentOnPick by androidx.compose.runtime.rememberUpdatedState(onPickWatchTime)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(84.dp)
                .pointerInput(pickingWatchPoint, videoDuration) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val width = size.width.toFloat()
                        if (pickingWatchPoint) {
                            val videoTime = (down.position.x / width) * videoDuration
                            val watch = (videoTime - currentDelay).coerceIn(landmarks.firstSampleTime, landmarks.lastSampleTime)
                            currentOnPick((watch * 10).roundedAway() / 10)
                            return@awaitEachGesture
                        }
                        dragStart = currentDelay
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val shift = ((change.position.x - down.position.x) / width) * videoDuration
                            currentOnDelay((((dragStart ?: 0.0) + shift) * 10).roundedAway() / 10)
                            change.consume()
                            if (!change.pressed) break
                        }
                        dragStart = null
                    }
                },
        ) {
            drawRoundRect(Color(0.04f, 0.10f, 0.16f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
            val maximum = maxOf(landmarks.maximumDepth, 1.0)
            val top = 6.dp.toPx()
            val bottom = size.height - 6.dp.toPx()
            fun y(depth: Double) = top + (maxOf(0.0, depth) / maximum).toFloat() * (bottom - top)
            val path = Path()
            samples.forEachIndexed { i, s ->
                val x = fraction(s.elapsedSeconds + delay) * size.width
                if (i == 0) path.moveTo(x, y(s.depthMeters)) else path.lineTo(x, y(s.depthMeters))
            }
            drawPath(path, DepthStudioColors.Cyan, style = Stroke(1.6.dp.toPx()))
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            val blueX = fraction(watchMaximum + delay) * size.width
            drawLine(SyncBlue, Offset(blueX, 0f), Offset(blueX, size.height), 1.2.dp.toPx(), pathEffect = dash)
            drawCircle(SyncBlue, 4.dp.toPx(), Offset(blueX, y(landmarks.maximumDepth)))
            state.videoMaximum?.let { val x = fraction(it) * size.width; drawLine(SyncOrange, Offset(x, 0f), Offset(x, size.height), 1.2.dp.toPx(), pathEffect = dash) }
            state.pointWatchTime?.let { drawCircle(SyncGreen, 4.dp.toPx(), Offset(fraction(it + delay) * size.width, size.height / 2)) }
            val px = fraction(playback.currentTime).coerceIn(0f, 1f) * size.width
            drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), 2.dp.toPx())
        }
        Row {
            Text("00:00.0", color = DepthStudioColors.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(DiveSyncState.clock(videoDuration / 2), color = DepthStudioColors.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(DiveSyncState.clock(videoDuration), color = DepthStudioColors.Muted, fontSize = 11.sp)
        }
        val start = landmarks.firstSampleTime + delay
        val end = landmarks.lastSampleTime + delay
        val videoMaximum = state.videoMaximum
        if (videoMaximum != null) {
            val residual = DiveSyncState.rounded(videoMaximum - watchMaximum - delay)
            if (abs(residual) < 0.05) Text("✓ 已對齊：橘色與藍色最大深度標記一致。", color = SyncGreen, fontSize = 11.sp)
            else Text("剩餘同步誤差 ${DiveSyncState.signedSeconds(residual)}（橘色與藍色標記相距）。", color = SyncOrange, fontSize = 11.sp)
        } else {
            Text("未設定影片最大深度時間：可拖曳曲線或使用下方的偏移控制手動對齊。", color = DepthStudioColors.Muted, fontSize = 11.sp)
        }
        if (start < -0.05) Text("◀ 手錶紀錄前段 ${(-start).fixed(1)} 秒在影片開始之前（不顯示，原始數據保留）。", color = DepthStudioColors.Muted, fontSize = 11.sp)
        if (end > videoDuration + 0.05) Text("手錶紀錄後段 ${(end - videoDuration).fixed(1)} 秒在影片結束之後（不顯示，原始數據保留）▶", color = DepthStudioColors.Muted, fontSize = 11.sp)
        if (end < 0 || start > videoDuration) Text("手錶紀錄完全不在影片範圍內，請確認偏移。", color = WarningOrange, fontSize = 11.sp)
        if (pickingWatchPoint) Text("點選手錶曲線上的時間點。", color = SyncGreen, fontSize = 11.sp)
        else HelpText("左右拖曳手錶曲線可調整偏移。")
    }
}

