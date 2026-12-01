package com.bananaflow.depthstudio.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.bananaflow.depthstudio.core.ExportHelp
import com.bananaflow.depthstudio.core.ExportProgressClock
import com.bananaflow.depthstudio.core.ExportSizing
import com.bananaflow.depthstudio.core.OutputAspect
import com.bananaflow.depthstudio.core.PoolFormat
import com.bananaflow.depthstudio.core.PoolHUDItems
import com.bananaflow.depthstudio.core.PoolHUDSettings
import com.bananaflow.depthstudio.core.PoolMotionSignal
import com.bananaflow.depthstudio.core.PoolNode
import com.bananaflow.depthstudio.core.PoolNodeKind
import com.bananaflow.depthstudio.core.PoolSession
import com.bananaflow.depthstudio.core.PoolTimeline
import com.bananaflow.depthstudio.core.fixed
import com.bananaflow.depthstudio.core.roundedAway
import com.bananaflow.depthstudio.export.HudFrameDrawer
import com.bananaflow.depthstudio.export.HudVideoExporter
import com.bananaflow.depthstudio.export.PoolMotionAnalyzer
import com.bananaflow.depthstudio.export.VideoInfo
import com.bananaflow.depthstudio.hud.HudPainter
import com.bananaflow.depthstudio.hud.PoolHudScene
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val AI_REMINDER = "使用此功能容易受到影片中移動的物體干擾，建議畫面都在水中穩定拍攝時再使用。"

/** 泳池平潛 mode (V1 basic analysis, mirrors iOS `PoolModeView`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PoolModeScreen(onSwitchMode: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val store = remember { PrefsStore(context) }
    val flags = remember { ResourceFlags(context) }
    val scope = rememberCoroutineScope()
    val playback = remember { PlaybackController(context) }

    var session by remember { mutableStateOf(PoolSession.demo) }
    var hud by remember { mutableStateOf(PoolHUDSettings.load(store)) }
    fun updateHud(next: PoolHUDSettings) {
        hud = next
        next.save(store)
    }
    var selected by remember { mutableStateOf("distanceValue") }
    var editing by remember { mutableStateOf(true) }
    var editorExpanded by remember { mutableStateOf(false) }
    var visibilityExpanded by remember { mutableStateOf(false) }
    var identityExpanded by remember { mutableStateOf(false) }
    var confirmSwitch by remember { mutableStateOf(false) }
    var aspect by remember { mutableStateOf(OutputAspect.ORIGINAL) }
    var floating by remember { mutableStateOf(false) }
    var confirmingSlot by remember { mutableStateOf<Int?>(null) }
    var savedSlots by remember { mutableStateOf(hud.savedPresetSlots(store)) }
    var confirmingAI by remember { mutableStateOf(false) }

    var motion by remember { mutableStateOf<PoolMotionSignal?>(null) }
    var analyzing by remember { mutableStateOf(false) }
    var analysisProgress by remember { mutableDoubleStateOf(0.0) }
    var analysisJob by remember { mutableStateOf<Job?>(null) }
    var analysisMessage by remember { mutableStateOf<String?>(null) }

    var finalDraft by remember { mutableStateOf(PoolFormat.distance(session.finalDistance)) }
    var checkpointDraft by remember { mutableStateOf("25") }
    var timeEntryNode by remember { mutableStateOf<String?>(null) }
    var timeEntryText by remember { mutableStateOf("") }

    var importingVideo by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var progress by remember { mutableDoubleStateOf(0.0) }
    var exportClock by remember { mutableStateOf(ExportProgressClock()) }
    var exportInfo by remember { mutableStateOf(ExportHelp.DEFAULT_INFO) }
    var exportedUri by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf("已載入示範數據（50 m 泳池、150 m）。匯入平潛影片後，依序標記出發、轉身與出水時間。") }
    var error by remember { mutableStateOf<String?>(null) }

    var containerTop by remember { mutableFloatStateOf(0f) }
    var previewBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var timelineBottom by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        onDispose {
            analysisJob?.cancel()
            playback.unload()
        }
    }
    DisposableEffect(exporting) {
        view.keepScreenOn = exporting
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { confirmSwitch = true }

    // The timeline is rebuilt only when the marks or the AI signal change.
    val timelineResult = remember(session, motion) { runCatching { PoolTimeline(session, motion) } }
    val timeline = timelineResult.getOrNull()
    val stageRatio = if (playback.hasVideo) aspect.ratio(playback.info?.aspect) else 9.0 / 16.0
    val canExport = playback.hasVideo && timeline != null && !exporting
    val previewScrolledAway = previewBottom < containerTop + with(density) { 8.dp.toPx() }
    val timelineFillsScreen = timelineBottom > containerTop + with(density) { 420.dp.toPx() }
    val showsDocked = playback.hasVideo && previewScrolledAway && timelineFillsScreen && !floating && !WindowInsets.isImeVisible

    LaunchedEffect(floating, showsDocked) {
        playback.activeSurface = when {
            floating -> "floating"
            showsDocked -> "docked"
            else -> "stage"
        }
    }

    fun importVideo(uri: Uri, persist: Boolean) {
        if (persist) runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        importingVideo = true
        error = null
        status = "正在載入影片…"
        scope.launch {
            // Reading the header takes well under a second even for large 4K files; the time
            // limit only guards against a provider that never answers.
            val result = withTimeoutOrNull(60_000) { withContext(Dispatchers.IO) { VideoInfo.load(context, uri) } }
            importingVideo = false
            if (result == null) {
                error = "影片匯入失敗：讀取影片資訊逾時或格式無法辨識。若影片在雲端相簿（例如 Google 相簿只有雲端備份），請先下載到手機再匯入。"
                status = "請重新選取影片，或改用「從檔案選取影片」。"
                return@launch
            }
            val info: VideoInfo = result
            analysisJob?.cancel()
            analyzing = false
            motion = null
            analysisMessage = null
            playback.load(info)
            exportedUri = null
            // Times from the demo or a previous video do not apply to this one.
            session = session.clearingAllTimes()
            status = "影片匯入成功（${info.displayName ?: "影片"}）。播放到選手出發的瞬間按「0 m 出發」的標記，再依序標記轉身與出水。"
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { importVideo(it, false) } }
    val videoFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { importVideo(it, true) } }

    fun outputSpec(): String {
        val info = playback.info ?: return "輸出規格：匯入影片後依來源畫質決定（最高 4K）"
        val size = ExportSizing.renderSize(stageRatio, info.width, info.height)
        return "輸出規格：${aspect.title}・${size.width} × ${size.height}（${ExportSizing.qualityLabel(size)}，依來源畫質）"
    }

    fun startExport() {
        val info = playback.info ?: return
        val line = runCatching { PoolTimeline(session, motion) }.getOrElse {
            error = "無法開始輸出：${it.message}"
            return
        }
        val size = ExportSizing.renderSize(stageRatio, info.width, info.height)
        val hudNow = hud
        val spec = outputSpec().removePrefix("輸出規格：")
        playback.releaseDecoderForExport()
        exporting = true
        progress = 0.0
        exportClock = ExportProgressClock()
        exportedUri = null
        error = null
        exportInfo = "正在分析來源影片並準備 MP4…"
        status = "開始輸出，請保持 App 在前景並避免中途關閉。"
        scope.launch {
            try {
                val outcome = HudVideoExporter(context).export(info, size, HudFrameDrawer { canvas, time ->
                    val items = PoolHudScene.items(hudNow, line, line.reading(time), size.width.toFloat(), size.height.toFloat(), flags)
                    HudPainter.draw(canvas, size.width.toFloat(), size.height.toFloat(), items, hudNow)
                }, store) { progress = it }
                exportedUri = outcome.uri
                exportInfo = "MP4 已完成：${outcome.fileName}（${spec}，${outcome.summary}），已通過影片軌、尺寸、音訊檢查。"
                status = "影片已另存為新的相簿影片（${outcome.fileName}，Movies/DepthStudio），原始影片沒有被修改。"
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                error = "影片輸出失敗：${e.message ?: e.javaClass.simpleName}"
                status = "輸出未完成，沒有產生可用影片。"
            } finally {
                exporting = false
                playback.restoreAfterExport()
            }
        }
    }

    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startExport() else error = "需要儲存空間權限才能把影片存入相簿。"
    }

    fun runAnalysis() {
        val info = playback.info
        val line = timeline
        if (info == null) { error = "請先匯入影片。"; return }
        if (line == null) { error = "請先標記出發與結束出水時間，再進行 AI 分析。"; return }
        analysisJob?.cancel()
        error = null
        analyzing = true
        analysisProgress = 0.0
        analysisMessage = "AI 正在分析影片中的選手與泳池背景…"
        analysisJob = scope.launch {
            try {
                val signal = PoolMotionAnalyzer(context, info.uri, line.startTime, line.finishTime).analyze { analysisProgress = it }
                motion = signal
                val rate = (signal.detectionRate * 100).roundedAway().toInt()
                analysisMessage = if (signal.detectionRate >= 0.3) {
                    "AI 分析完成：$rate% 的影格辨識到選手，速率已依影像中的加速、滑行與轉身調整。"
                } else {
                    "AI 分析完成：選手辨識率 $rate%，速率改依畫面整體移動估算；如需更準確，可在轉身點之間加上校正點。"
                }
            } catch (e: CancellationException) {
                analysisMessage = "AI 分析已取消。"
            } catch (e: Exception) {
                motion = null
                analysisMessage = "AI 無法分析這段影片（${e.message}），速率使用模擬浮動。"
            } finally {
                analyzing = false
            }
        }
    }

    fun nudge(node: PoolNode, delta: Double) {
        var time = maxOf(0.0, (node.videoTime ?: playback.currentTime) + delta)
        if (playback.hasVideo && playback.duration > 0) time = minOf(time, playback.duration)
        session = session.withTime(time, node.id)
    }

    fun isPastVideoEnd(time: Double?): Boolean =
        time != null && playback.hasVideo && playback.duration > 0 && time > playback.duration + PoolFormat.DURATION_TOLERANCE

    fun warning(line: PoolTimeline): String? {
        if (!playback.hasVideo || playback.duration <= 0) return null
        val duration = playback.duration
        if (line.startTime >= duration - PoolFormat.DURATION_TOLERANCE) {
            return "「0 m 出發」的時間 ${PoolFormat.preciseClock(line.startTime)} 在影片結束（${PoolFormat.preciseClock(duration)}）之後，" +
                "影片中的距離與時間會一直停在 0.0 m／00:00。請播放到出發的瞬間按「標記」，或重新輸入時間。"
        }
        if (line.finishTime > duration + PoolFormat.DURATION_TOLERANCE) {
            return "「結束出水」的時間 ${PoolFormat.preciseClock(line.finishTime)} 超過影片長度（${PoolFormat.preciseClock(duration)}），" +
                "影片結束前不會到達最終距離。請重新標記或輸入時間。"
        }
        return null
    }

    fun applyFinalDraft() {
        val value = finalDraft.replace(',', '.').toDoubleOrNull()
        if (value != null) session = session.withFinalDistance(value)
        finalDraft = PoolFormat.distance(session.finalDistance)
    }

    @Composable
    fun stage(modifier: Modifier, surfaceId: String, editable: Boolean) {
        HudStage(
            modifier = modifier,
            layout = hud,
            definitions = PoolHUDItems.all,
            editing = editing && editable,
            selectedId = selected,
            onSelect = { selected = it },
            onMove = { id, point -> updateHud(hud.withPosition(id, point)) },
            buildItems = { w, h ->
                val line = timeline
                val reading = if (playback.hasVideo) line?.reading(playback.currentTime) else line?.let { it.reading(it.startTime + it.totalTime * 0.5) }
                PoolHudScene.items(hud, line, reading, w, h, flags)
            },
        ) {
            if (playback.hasVideo) VideoSurface(playback, surfaceId, Modifier.fillMaxSize()) else EmptyStageBackground()
        }
    }

    @Composable
    fun segmented(options: List<String>, selectedOption: String, onSelect: (String) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                PillButton(option, { onSelect(option) }, Modifier.width(64.dp), selected = option == selectedOption)
            }
        }
    }

    @Composable
    fun nodeRow(node: PoolNode) {
        var menu by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                when (node.kind) {
                    PoolNodeKind.START -> Icons.Filled.Flag
                    PoolNodeKind.TURN -> Icons.Filled.SwapHoriz
                    PoolNodeKind.CHECKPOINT -> Icons.Filled.Tune
                    PoolNodeKind.FINISH -> Icons.Filled.SportsScore
                }, null, tint = DepthStudioColors.Cyan, modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text("${PoolFormat.distance(node.distance)} m", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(node.title, color = DepthStudioColors.Muted, fontSize = 11.sp)
            }
            Text(
                node.videoTime?.let { PoolFormat.preciseClock(it) } ?: "未標記",
                color = when {
                    node.videoTime == null -> DepthStudioColors.Muted
                    isPastVideoEnd(node.videoTime) -> Color(1f, 0.62f, 0.2f)
                    else -> Color.White
                },
                fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).border(1.dp, DepthStudioColors.Cyan.copy(alpha = 0.35f), CircleShape)
                    .clickable(enabled = node.videoTime != null && playback.hasVideo) {
                        playback.pause()
                        playback.seek(node.videoTime!!)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            PillButton("標記", { session = session.withTime(playback.currentTime, node.id) }, selected = playback.hasVideo, enabled = playback.hasVideo)
            Box {
                Icon(Icons.Filled.MoreVert, "${PoolFormat.distance(node.distance)} 公尺的時間選項", tint = DepthStudioColors.Muted,
                    modifier = Modifier.size(28.dp).clip(CircleShape).clickable { menu = true }.padding(2.dp))
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("輸入時間…") }, onClick = {
                        menu = false
                        timeEntryText = node.videoTime?.let { PoolFormat.preciseClock(it) } ?: ""
                        timeEntryNode = node.id
                    })
                    listOf(-0.1 to "−0.1 秒", 0.1 to "+0.1 秒", -1.0 to "−1 秒", 1.0 to "+1 秒").forEach { (delta, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; nudge(node, delta) })
                    }
                    if (node.videoTime != null) {
                        DropdownMenuItem(text = { Text("清除時間", color = Color(0xFFFF6B6B)) }, onClick = {
                            menu = false
                            session = session.withTime(null, node.id)
                        })
                    }
                    if (node.kind == PoolNodeKind.CHECKPOINT) {
                        DropdownMenuItem(text = { Text("刪除校正點", color = Color(0xFFFF6B6B)) }, onClick = {
                            menu = false
                            session = session.removingNode(node.id)
                        })
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(DepthStudioColors.Background)) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .onGloballyPositioned { containerTop = it.boundsInRoot().top }
                .dismissKeyboardOnTapOrScroll()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ModeHeader("泳池平潛") { confirmSwitch = true }

            SectionCard {
                SectionTitle("01 / 匯入平潛影片", "不需要潛水錶數據；距離與速率由影片時間節點計算。")
                ImportCard("從相簿匯入影片", if (importingVideo) "正在載入影片…" else (playback.info?.displayName ?: "直接選擇手機相簿影片"),
                    subtitleIsHelp = !importingVideo && playback.info == null, icon = Icons.Filled.PhotoLibrary, loading = importingVideo,
                    modifier = Modifier.fillMaxWidth()) { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clickable { videoFilePicker.launch(arrayOf("video/*")) }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Folder, null, tint = DepthStudioColors.Cyan, modifier = Modifier.padding(end = 4.dp))
                        Text("或從檔案選取影片", color = DepthStudioColors.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.weight(1f))
                    Row(Modifier.clickable {
                        session = PoolSession.demo
                        finalDraft = PoolFormat.distance(session.finalDistance)
                        error = null
                        status = "已載入示範數據：50 m 泳池，00:02 出發、00:50 與 01:40 轉身、02:30 於 150 m 出水。"
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Pool, null, tint = DepthStudioColors.Muted, modifier = Modifier.padding(end = 4.dp))
                        Text("載入示範數據", color = DepthStudioColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            SectionCard(Modifier.onGloballyPositioned { previewBottom = it.boundsInRoot().bottom }) {
                SectionTitle("影像與 HUD 預覽", "排版開啟時可直接拖曳任一 HUD 欄位；點選後可在 03 調整大小與旋轉。")
                Row { PillButton(if (editing) "排版：開" else "排版：關", { editing = !editing }, selected = editing, icon = Icons.Filled.PanTool) }
                HudPresetButtons(savedSlots, onSave = { confirmingSlot = it }) { slot ->
                    val applied = hud.applyingPreset(slot, store)
                    if (applied != null) {
                        updateHud(applied)
                        status = "已套用預設${slot}。"
                    } else {
                        status = "預設$slot 尚未設定；請先按「將目前排版設為預設${slot}」。"
                    }
                }
                if (playback.hasVideo) {
                    Text("輸出版型", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    OutputAspectPicker(aspect) { aspect = it }
                }
                stage(Modifier.fillMaxWidth().aspectRatio(stageRatio.toFloat()).clip(RoundedCornerShape(16.dp)), "stage", editable = true)
                if (playback.hasVideo) PlaybackControls(playback)
            }

            SectionCard(Modifier.onGloballyPositioned { timelineBottom = it.boundsInRoot().bottom }) {
                SectionHeader("02 / 泳池設定與時間節點", "播放影片到出發、每次轉身及出水的瞬間，按「標記」記下影片時間。", floating) { floating = !floating }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("泳池長度", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    segmented(PoolSession.POOL_LENGTHS.map { "${it.toInt()} m" }, "${session.poolLength.toInt()} m") { label ->
                        session = session.withPoolLength(label.removeSuffix(" m").toDouble())
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("項目", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    segmented(PoolHUDSettings.DISCIPLINES, hud.discipline) { updateHud(hud.copy(discipline = it)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("最終出水距離", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    NumberField(finalDraft, { finalDraft = it }) { applyFinalDraft() }
                    Text("m", color = Color.White, fontSize = 12.sp)
                    SmallButton("−", {
                        session = session.withFinalDistance(session.finalDistance - 0.5)
                        finalDraft = PoolFormat.distance(session.finalDistance)
                    })
                    SmallButton("+", {
                        session = session.withFinalDistance(session.finalDistance + 0.5)
                        finalDraft = PoolFormat.distance(session.finalDistance)
                    })
                }
                HelpText("最後一趟不一定游完整個泳池（例如 137.5 m），轉身節點會依泳池長度自動產生。")
                Divider()
                Row {
                    Text("目前影片時間", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(PoolFormat.preciseClock(playback.currentTime), color = DepthStudioColors.Cyan, fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    session.nodes.forEach { node -> nodeRow(node) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("新增校正點", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    NumberField(checkpointDraft, { checkpointDraft = it }) {}
                    Text("m", color = Color.White, fontSize = 12.sp)
                    SmallButton("新增", {
                        val distance = checkpointDraft.replace(',', '.').toDoubleOrNull()
                        val next = distance?.let { session.addingCheckpoint(it) }
                        if (next != null) {
                            session = next
                            error = null
                            status = "已新增 ${PoolFormat.distance(distance)} m 校正點，請播放到該位置後按「標記」。"
                        } else {
                            error = "校正點必須介於 0 m 與最終距離之間，且不可與其他節點重複。"
                        }
                    })
                }

                // AI 即時速率分析
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AutoAwesome, null, tint = Color.White, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                        Text("AI 即時速率分析", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (analyzing) SmallButton("取消", { analysisJob?.cancel() }, color = DepthStudioColors.Muted)
                        else SmallButton(if (motion == null) "開始分析" else "重新分析", { confirmingAI = true },
                            enabled = playback.hasVideo && timeline != null, filled = true)
                    }
                    if (analyzing) LinearProgressIndicator(progress = { analysisProgress.toFloat() }, color = DepthStudioColors.Cyan, modifier = Modifier.fillMaxWidth())
                    HelpText(
                        analysisMessage ?: "標記出發與出水後，AI 會分析影片中選手與泳池背景的相對移動，估算每一刻的速率變化；各段總距離仍以你標記的節點為準。無法辨識時，速率會在平均值上下約 0.01～0.3 m/s 自然浮動。\n提醒：$AI_REMINDER",
                        isHelp = analysisMessage == null,
                    )
                }

                timelineResult.fold(
                    onSuccess = { line ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("平潛數據摘要", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Row {
                                PoolSummaryValue("總距離", "${PoolFormat.distance(line.finalDistance)} m", Modifier.weight(1f))
                                PoolSummaryValue("閉氣時間", PoolFormat.preciseClock(line.totalTime), Modifier.weight(1f))
                                PoolSummaryValue("平均速率", "${PoolFormat.speed(line.averageSpeed)} m/s", Modifier.weight(1f))
                            }
                            line.segments.forEach { segment ->
                                Row {
                                    Text("${PoolFormat.distance(segment.startDistance)}–${PoolFormat.distance(segment.endDistance)} m",
                                        color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text("${segment.duration.fixed(1)} 秒", color = Color.White, fontSize = 12.sp)
                                    Text("${PoolFormat.speed(segment.speed)} m/s", color = DepthStudioColors.Cyan, fontSize = 12.sp,
                                        modifier = Modifier.width(80.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                                }
                            }
                            warning(line)?.let {
                                Row {
                                    Icon(Icons.Filled.Warning, null, tint = Color(1f, 0.62f, 0.2f), modifier = Modifier.padding(end = 4.dp).size(16.dp))
                                    Text(it, color = Color(1f, 0.62f, 0.2f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    },
                    onFailure = { failure ->
                        Text(failure.message ?: "", color = Color(1f, 0.62f, 0.2f), fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(1f, 0.62f, 0.2f).copy(alpha = 0.1f)).padding(10.dp))
                    },
                )
            }

            CollapsibleSection("03 / HUD 外觀與自由排版", "每個欄位可獨立移動、縮放與旋轉。", editorExpanded, { editorExpanded = !editorExpanded },
                floating, { floating = !floating }) {
                HudAppearanceContent(
                    settings = hud, onChange = ::updateHud, definitions = PoolHUDItems.all, selectedId = selected,
                    onSelectId = { selected = it }, editing = editing, onEditingChange = { editing = it },
                    originalColor = { PoolHUDSettings.originalColor(it) }, resetAppearance = { PoolHUDSettings() }, store = store,
                    savedSlots = savedSlots, onSlotsChanged = { savedSlots = hud.savedPresetSlots(store) }, onStatus = { status = it },
                )
            }
            CollapsibleSection("04 / HUD 資訊顯示與隱藏", "單獨隱藏不會影響其他資訊欄位。", visibilityExpanded, { visibilityExpanded = !visibilityExpanded },
                floating, { floating = !floating }) {
                HudVisibilityContent(hud, PoolHUDItems.all, ::updateHud)
            }
            CollapsibleSection("05 / 姓名與國家旗幟", "支援七個國家／地區。", identityExpanded, { identityExpanded = !identityExpanded },
                floating, { floating = !floating }) {
                IdentityContent(
                    name = hud.displayName, onName = { updateHud(hud.copy(displayName = it)) },
                    country = hud.country, onCountry = { updateHud(hud.copy(country = it)) },
                    typeLabel = "項目", types = emptyList(), type = hud.discipline, onType = {},
                    identityScale = hud.identityScale, onScale = { updateHud(hud.copy(identityScale = it)) },
                    scaleTitle = "姓名、國旗與項目共同大小", help = "國旗、姓名及項目（DYN／DYNB／DNF）會作為同一組一起移動、縮放與旋轉。",
                )
            }

            SectionCard {
                SectionTitle("06 / 輸出影片", "依來源影片的畫質輸出新的 MP4，依選擇的版型裁切，保留來源影像與音訊。")
                Text(outputSpec(), color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ExportButton(exporting, canExport) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                    ) storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else startExport()
                }
                HelpText("輸出影片不會覆蓋原始影片。")
                if (exporting) LinearProgressIndicator(progress = { progress.toFloat() }, color = DepthStudioColors.Cyan, modifier = Modifier.fillMaxWidth())
                HelpText(if (exporting) exportClock.label(progress) else exportInfo, isHelp = !exporting && exportInfo == ExportHelp.DEFAULT_INFO)
                exportedUri?.let { uri ->
                    Row(Modifier.clickable { shareVideo(context, uri) }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Share, null, tint = DepthStudioColors.Cyan, modifier = Modifier.padding(end = 6.dp))
                        Text("分享／另存輸出影片", color = DepthStudioColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            StatusBlock(error, status)
        }

        if (showsDocked) {
            Box(Modifier.systemBarsPadding().align(Alignment.TopCenter)) {
                DockedPreviewPanel(stageRatio, playback) { stage(Modifier.fillMaxSize(), "docked", editable = false) }
            }
        }
        if (floating) {
            Box(Modifier.systemBarsPadding().align(Alignment.TopEnd)) {
                FloatingPreviewPanel(stageRatio, { floating = false }) { stage(Modifier.fillMaxSize(), "floating", editable = false) }
            }
        }
    }

    PresetConfirmDialog(confirmingSlot, onConfirm = { slot ->
        confirmingSlot = null
        hud.savePreset(slot, store)
        savedSlots = hud.savedPresetSlots(store)
        status = if (slot == 1) "已將目前排版設為預設1；之後按「預設1」或「恢復預設位置」會回到這個排版，重新啟動 App 也一樣。"
        else "已將目前排版設為預設2；之後按「預設2」會套用這個排版，重新啟動 App 也一樣。"
    }, onDismiss = { confirmingSlot = null })

    if (confirmingAI) {
        AlertDialog(
            onDismissRequest = { confirmingAI = false },
            title = { Text("AI 即時速率提醒") },
            text = { Text(AI_REMINDER) },
            confirmButton = { TextButton({ confirmingAI = false; runAnalysis() }) { Text("開始分析") } },
            dismissButton = { TextButton({ confirmingAI = false }) { Text("取消") } },
        )
    }

    timeEntryNode?.let { nodeId ->
        val duration = if (playback.hasVideo && playback.duration > 0) playback.duration else null
        val hint = "格式為 分:秒 或 分:秒.小數（例如 00:12.5），也可以直接輸入秒數。" + (duration?.let { "影片長度 ${PoolFormat.preciseClock(it)}。" } ?: "")
        AlertDialog(
            onDismissRequest = { timeEntryNode = null },
            title = { Text("輸入影片時間") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(hint, fontSize = 13.sp)
                    OutlinedTextField(timeEntryText, { timeEntryText = it }, singleLine = true, placeholder = { Text("例如 01:40.5") })
                }
            },
            confirmButton = {
                TextButton({
                    timeEntryNode = null
                    val seconds = PoolFormat.parseTime(timeEntryText, duration)
                    when {
                        seconds == null -> error = "無法辨識時間「${timeEntryText}」，請輸入例如 00:12.5（分:秒.小數）或 12.5（秒）。"
                        duration != null && seconds > duration + PoolFormat.DURATION_TOLERANCE ->
                            error = "輸入的時間 ${PoolFormat.preciseClock(seconds)} 超過影片長度 ${PoolFormat.preciseClock(duration)}，未套用。請輸入影片中的時間，例如 00:12.5（分:秒.小數）。"
                        else -> {
                            error = null
                            session = session.withTime(seconds, nodeId)
                            session.nodes.firstOrNull { it.id == nodeId }?.let { node ->
                                status = "已將「${PoolFormat.distance(node.distance)} m ${node.title}」設為 ${PoolFormat.preciseClock(node.videoTime ?: seconds)}。"
                            }
                        }
                    }
                }) { Text("確定") }
            },
            dismissButton = { TextButton({ timeEntryNode = null }) { Text("取消") } },
        )
    }

    if (confirmSwitch) {
        AlertDialog(
            onDismissRequest = { confirmSwitch = false },
            title = { Text("切換潛水模式？") },
            text = { Text("目前匯入的影片與時間節點不會保留；HUD 外觀設定會保留。") },
            confirmButton = { TextButton({ confirmSwitch = false; onSwitchMode() }) { Text("回到模式選擇") } },
            dismissButton = { TextButton({ confirmSwitch = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    // 完成 closes the keyboard; the value is applied when the field loses focus.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier.width(84.dp).onFocusLost(onDone),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = Color.White),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = DepthStudioColors.Cyan),
    )
}

private fun Modifier.onFocusLost(action: () -> Unit): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged {
        if (focused && !it.isFocused) action()
        focused = it.isFocused
    }
}

@Composable
private fun PoolSummaryValue(title: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = DepthStudioColors.Muted, fontSize = 11.sp)
        Text(value, color = DepthStudioColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

