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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.bananaflow.depthstudio.core.AtmosUddfParser
import com.bananaflow.depthstudio.core.DepthHUDItems
import com.bananaflow.depthstudio.core.DiveDataInterpolator
import com.bananaflow.depthstudio.core.DiveLogLandmarks
import com.bananaflow.depthstudio.core.DiveRecord
import com.bananaflow.depthstudio.core.DiveSessionSplitter
import com.bananaflow.depthstudio.core.DiveSurfacing
import com.bananaflow.depthstudio.core.DiveSyncState
import com.bananaflow.depthstudio.core.ExportHelp
import com.bananaflow.depthstudio.core.ExportProgressClock
import com.bananaflow.depthstudio.core.ExportSizing
import com.bananaflow.depthstudio.core.GarminFitParser
import com.bananaflow.depthstudio.core.HUDSettings
import com.bananaflow.depthstudio.core.OutputAspect
import com.bananaflow.depthstudio.core.ReelsSafeArea
import com.bananaflow.depthstudio.core.fixed
import com.bananaflow.depthstudio.export.HudFrameDrawer
import com.bananaflow.depthstudio.export.HudVideoExporter
import com.bananaflow.depthstudio.export.VideoInfo
import com.bananaflow.depthstudio.hud.DepthHudScene
import com.bananaflow.depthstudio.core.DepthDataSource
import com.bananaflow.depthstudio.core.DepthEntry
import com.bananaflow.depthstudio.core.DepthManualNodes
import com.bananaflow.depthstudio.core.DiveAverageSpeeds
import com.bananaflow.depthstudio.core.EarlyTurnRules
import com.bananaflow.depthstudio.core.WatchTurnInputs
import com.bananaflow.depthstudio.hud.HudPainter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 深度潛水 mode (mirrors iOS `ContentView`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DepthModeScreen(onSwitchMode: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val store = remember { PrefsStore(context) }
    val flags = remember { ResourceFlags(context) }
    val scope = rememberCoroutineScope()
    val playback = remember { PlaybackController(context) }
    DisposableEffect(Unit) { onDispose { playback.unload() } }

    var hud by remember { mutableStateOf(HUDSettings.load(store)) }
    fun updateHud(next: HUDSettings) {
        hud = next
        next.save(store)
    }
    var selected by remember { mutableStateOf("depthValue") }
    var editing by remember { mutableStateOf(true) }
    var editorExpanded by remember { mutableStateOf(true) }
    var identityExpanded by remember { mutableStateOf(false) }
    var visibilityExpanded by remember { mutableStateOf(false) }
    var summaryExpanded by remember { mutableStateOf(false) }
    var confirmSwitch by remember { mutableStateOf(false) }

    var record by remember { mutableStateOf<DiveRecord?>(DemoData.depthRecord) }
    var logName by remember { mutableStateOf<String?>("V8.18 示範資料") }
    var sessionDives by remember { mutableStateOf<List<DiveSessionSplitter.Dive>>(emptyList()) }
    var selectedDive by remember { mutableIntStateOf(0) }
    var sync by remember { mutableStateOf(DiveSyncState()) }
    var dataSource by remember { mutableStateOf(DepthDataSource.WATCH) }
    var manualNodes by remember { mutableStateOf(DepthManualNodes()) }
    var watchTurn by remember { mutableStateOf(WatchTurnInputs()) }
    var aspect by remember { mutableStateOf(OutputAspect.ORIGINAL) }
    var floating by remember { mutableStateOf(false) }
    var floatingPlacement by remember { mutableStateOf(FloatingPreviewPlacement()) }
    var confirmingSlot by remember { mutableStateOf<Int?>(null) }
    var savedSlots by remember { mutableStateOf(hud.savedPresetSlots(store)) }

    var status by remember { mutableStateOf("已載入示範潛水資料。請匯入手機相簿中的影片及你的 FIT／UDDF 紀錄。") }
    var error by remember { mutableStateOf<String?>(null) }
    var importingLog by remember { mutableStateOf(false) }
    var importingVideo by remember { mutableStateOf(false) }
    val exports = remember { ExportJobController(context.applicationContext, store, scope) }
    val exporting = exports.isBusy

    var containerTop by remember { mutableFloatStateOf(0f) }
    var previewBottom by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var syncBottom by remember { mutableFloatStateOf(0f) }

    // 1.8: the dive the HUD, chart, gauge and export show — the watch log, or the manual
    // nodes' worked-out dive (null while they are incomplete or invalid).
    val videoDuration = if (playback.hasVideo && playback.duration > 0) playback.duration else null
    val manualProfile = remember(dataSource, manualNodes, videoDuration) {
        if (dataSource == DepthDataSource.MANUAL) manualNodes.profile(videoDuration) else null
    }
    val hudRecord = if (dataSource == DepthDataSource.MANUAL) manualProfile?.record else record
    val currentSync = manualProfile?.sync ?: sync.timelineSync
    val turnPlan = remember(dataSource, manualNodes.declaredText, manualProfile, watchTurn, record) {
        if (dataSource == DepthDataSource.MANUAL) EarlyTurnRules.manualPlan(DepthEntry.of(manualNodes.declaredText), manualProfile)
        else EarlyTurnRules.watchPlan(watchTurn, record?.samples ?: emptyList())
    }
    val hiddenIds = if (dataSource == DepthDataSource.MANUAL) setOf("tempValue") else emptySet()
    val interpolator = remember(hudRecord) { hudRecord?.let { DiveDataInterpolator.orNull(it.samples) } }
    val landmarks = remember(record) { record?.let { DiveLogLandmarks.of(it.samples) } }
    val samples = hudRecord?.samples ?: emptyList()
    val maximumDepth = hudRecord?.maximumDepthMeters ?: hudRecord?.samples?.maxOfOrNull { it.depthMeters } ?: 10.0
    val stageRatio = if (playback.hasVideo) aspect.ratio(playback.info?.aspect) else 9.0 / 16.0
    // 1.11 (iOS 1.9, V2 item 02): the surfacing in video time — the manual nodes' 「回到水面」,
    // or the selected dive's surfacing through the current sync; null when it is not reliable.
    val surfacingVideoTime = remember(dataSource, manualProfile, record, currentSync) {
        if (dataSource == DepthDataSource.MANUAL) manualProfile?.surfaceTime
        else record?.let { DiveSurfacing.videoTime(it.samples, currentSync) }
    }
    val hudHideTime = if (hud.hidesAfterSurfacing) surfacingVideoTime else null
    // 1.11 (V2 item 03): the Reels guide on a 9:16 stage only (otherwise 03 shows a hint).
    val showsReelsGuide = hud.showsReelsSafeArea && ReelsSafeArea.applies(stageRatio)
    val demoReading = remember(interpolator) { interpolator?.reading(11.8) }
    val canExport = playback.hasVideo && samples.size >= 2 && !exporting
    val previewScrolledAway = previewBottom < containerTop + with(density) { 8.dp.toPx() }
    val syncFillsScreen = syncBottom > containerTop + with(density) { 420.dp.toPx() }
    val imeVisible = WindowInsets.isImeVisible
    val showsDocked = playback.hasVideo && previewScrolledAway && syncFillsScreen && !floating && !imeVisible

    LaunchedEffect(floating, showsDocked) {
        playback.activeSurface = when {
            floating -> "floating"
            showsDocked -> "docked"
            else -> "stage"
        }
    }
    DisposableEffect(exporting) {
        view.keepScreenOn = exporting
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { confirmSwitch = true }

    fun importLog(uri: Uri) {
        val name = VideoInfo.displayName(context, uri) ?: "dive-log"
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in listOf("fit", "uddf", "xml")) {
            error = "不支援的潛水紀錄格式。請選擇 FIT、UDDF 或 XML。"
            status = "請確認你選取的是單筆潛水紀錄原始檔。"
            return
        }
        importingLog = true
        error = null
        status = "正在讀取 $name…"
        scope.launch {
            try {
                val (parsed, format) = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("無法開啟檔案")
                    if (ext == "fit") GarminFitParser().parse(bytes) to "Garmin FIT" else AtmosUddfParser().parse(bytes) to "ATMOS UDDF"
                }
                val dives = DiveSessionSplitter.dives(parsed)
                sessionDives = dives
                if (dives.isEmpty()) {
                    record = parsed
                    status = "$format 匯入成功：${parsed.samples.size} 筆深度樣本。"
                } else {
                    val dive = dives[DiveSessionSplitter.defaultIndex(dives)]
                    selectedDive = dive.number
                    record = dive.record
                    status = "$format 匯入成功：這個紀錄含 ${dives.size} 次潛水，已顯示最深的第 ${dive.number} 潛（${dive.maximumDepth.fixed(1)} m）；可在 02 選擇其他潛水。"
                }
                sync = sync.reset()
                watchTurn = WatchTurnInputs()
                logName = name
                error = null
            } catch (e: Exception) {
                error = "${ext.uppercase()} 匯入失敗：${e.message}"
                status = "原有潛水資料保持不變；請確認檔案完整且屬於單筆潛水紀錄。"
            } finally {
                importingLog = false
            }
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
            playback.load(info)
            sync = sync.reset()
            status = "影片匯入成功（${info.displayName ?: "影片"}）。請確認與手錶紀錄相同一趟潛水，再到 02 設定時間同步。"
        }
    }

    val logPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importLog) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { importVideo(it, false) } }
    val videoFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { importVideo(it, true) } }

    fun outputSpec(): String {
        val info = playback.info ?: return "輸出規格：匯入影片後依來源畫質決定（最高 4K）"
        val size = ExportSizing.renderSize(stageRatio, info.width, info.height)
        return "輸出規格：${aspect.title}・${size.width} × ${size.height}（${ExportSizing.qualityLabel(size)}，依來源畫質）"
    }

    fun startExport() {
        val info = playback.info ?: return
        val rec = hudRecord ?: return
        val size = ExportSizing.renderSize(stageRatio, info.width, info.height)
        val syncNow = currentSync
        val planNow = turnPlan
        val hiddenNow = hiddenIds
        val hudNow = hud
        val maxDepth = maximumDepth
        val interp = interpolator
        val hideNow = hudHideTime
        val spec = outputSpec().removePrefix("輸出規格：")
        error = null
        status = "開始輸出；輸出期間請留在 App 內，可隨時按「取消輸出」。"
        exports.start(info, size, spec, HudFrameDrawer.hiding(hideNow, HudFrameDrawer { canvas, time ->
            val reading = DepthHudScene.reading(interp, syncNow, time)
            val items = DepthHudScene.items(hudNow, rec.samples, maxDepth, reading, size.width.toFloat(), size.height.toFloat(), flags, planNow, hiddenNow)
            HudPainter.draw(canvas, size.width.toFloat(), size.height.toFloat(), items, hudNow)
        }), before = { playback.releaseDecoderForExport() }, after = { playback.restoreAfterExport() })
    }

    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startExport() else error = "需要儲存空間權限才能把影片存入相簿。"
    }

    fun exportVideo() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            startExport()
        }
    }

    @Composable
    fun stage(modifier: Modifier, surfaceId: String, editable: Boolean) {
        HudStage(
            modifier = modifier,
            layout = hud,
            definitions = DepthHUDItems.all,
            editing = editing && editable,
            selectedId = selected,
            onSelect = { selected = it },
            onMove = { id, point -> updateHud(hud.withPosition(id, point)) },
            buildItems = { w, h, shown ->
                val reading = if (playback.hasVideo) DepthHudScene.reading(interpolator, currentSync, playback.currentTime) else demoReading
                DepthHudScene.items(shown, samples, maximumDepth, reading, w, h, flags, turnPlan, hiddenIds)
            },
            resizableId = "profileBlock",
            onResize = { id, transform, point -> updateHud(hud.withTransform(id, transform).withPosition(id, point)) },
            hidesAll = { playback.hasVideo && DiveSurfacing.hides(playback.currentTime, hudHideTime) },
            showsSafeArea = showsReelsGuide && surfaceId == "stage",
        ) {
            if (playback.hasVideo) VideoSurface(playback, surfaceId, Modifier.fillMaxSize()) else EmptyStageBackground()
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
            ModeHeader("深度潛水") { confirmSwitch = true }

            // 01 / 匯入素材
            SectionCard {
                SectionTitle("01 / 匯入素材", "支援手機相簿影片、MP4／MOV、ATMOS UDDF 及 Garmin FIT。")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ImportCard("匯入潛水紀錄", if (importingLog) "正在解析數據…" else (logName ?: "Garmin FIT / ATMOS UDDF"),
                        subtitleIsHelp = !importingLog && logName == null, icon = Icons.Filled.ShowChart, loading = importingLog,
                        modifier = Modifier.weight(1f)) { logPicker.launch(arrayOf("*/*")) }
                    ImportCard("從相簿匯入影片", if (importingVideo) "正在載入影片…" else (playback.info?.displayName ?: "直接選擇手機相簿影片"),
                        subtitleIsHelp = !importingVideo && playback.info == null, icon = Icons.Filled.PhotoLibrary, loading = importingVideo,
                        modifier = Modifier.weight(1f)) { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clickable { videoFilePicker.launch(arrayOf("video/*")) }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Folder, null, tint = DepthStudioColors.Cyan, modifier = Modifier.padding(end = 4.dp))
                        Text("或從檔案選取影片", color = DepthStudioColors.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.weight(1f))
                    Row(Modifier.clickable {
                        sessionDives = emptyList()
                        record = DemoData.depthRecord
                        sync = sync.reset()
                        watchTurn = WatchTurnInputs()
                        logName = "V8.18 示範資料"
                        status = "已載入 ATMOS Mission2 示範紀錄：37 個 waypoint，最大深度 11.9 m。"
                        error = null
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MonitorHeart, null, tint = DepthStudioColors.Muted, modifier = Modifier.padding(end = 4.dp))
                        Text("載入示範資料", color = DepthStudioColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 影像與 HUD 預覽
            SectionCard(Modifier.onGloballyPositioned { previewBottom = it.boundsInRoot().bottom }) {
                SectionTitle("影像與 HUD 預覽", "排版開啟時可直接拖曳任一 HUD 欄位；點選後可在 03 調整大小與旋轉。")
                Row {
                    PillButton(if (editing) "排版：開" else "排版：關", { editing = !editing }, selected = editing, icon = Icons.Filled.PanTool)
                }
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
                stage(
                    Modifier.fillMaxWidth().aspectRatio(stageRatio.toFloat()).clip(RoundedCornerShape(16.dp)),
                    "stage", editable = true,
                )
                if (playback.hasVideo) PlaybackControls(playback)
            }

            // 02 / 潛水紀錄摘要與時間同步
            SectionCard(Modifier.onGloballyPositioned { syncBottom = it.boundsInRoot().bottom }) {
                SectionHeader("02 / 潛水紀錄摘要與時間同步", "選擇同步模式，一邊看影片一邊擷取時間點。", floating) { floating = !floating }
                DataSourcePicker(dataSource) { dataSource = it }
                if (dataSource == DepthDataSource.MANUAL) {
                    ManualNodesPanel(manualNodes, { manualNodes = it }, playback)
                } else {
                    if (sessionDives.size >= 2) {
                        MenuPicker("選擇潛水", sessionDives.map { it.number }, selectedDive,
                            { n -> sessionDives.firstOrNull { it.number == n }?.let(DiveSessionSplitter::title) ?: "" }) { number ->
                            val dive = sessionDives.firstOrNull { it.number == number }
                            if (dive != null && number != selectedDive) {
                                selectedDive = number
                                record = dive.record
                                sync = sync.reset()
                                watchTurn = WatchTurnInputs()
                                status = "已切換到第 ${dive.number} 潛（最大 ${dive.maximumDepth.fixed(1)} m）。請重新設定時間同步。"
                            }
                        }
                    }
                    record?.let { rec ->
                        val depth = rec.maximumDepthMeters ?: rec.samples.maxOfOrNull { it.depthMeters } ?: 0.0
                        val duration = rec.durationSeconds ?: rec.samples.maxOfOrNull { it.elapsedSeconds } ?: 0.0
                        Text(
                            "潛水紀錄摘要：最大深度 ${depth.fixed(1)} m｜潛水時間 ${DepthHudScene.timeLabel(duration)}" + if (summaryExpanded) " ▲" else " ▼",
                            color = DepthStudioColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { summaryExpanded = !summaryExpanded },
                        )
                        if (summaryExpanded) DiveSummary(rec, logName)
                    }
                    if (record != null) WatchEarlyTurnFields(watchTurn, turnPlan) { watchTurn = it }
                    DiveSyncPanel(sync, { sync = it }, landmarks, record?.samples ?: emptyList(), playback, playback.info?.uri)
                }
            }

            CollapsibleSection("03 / HUD 外觀與自由排版", "每個欄位可獨立移動、縮放與旋轉。", editorExpanded, { editorExpanded = !editorExpanded },
                floating, { floating = !floating }) {
                HudAppearanceContent(
                    settings = hud, onChange = ::updateHud, definitions = DepthHUDItems.all, selectedId = selected,
                    onSelectId = { selected = it }, editing = editing, onEditingChange = { editing = it },
                    originalColor = { HUDSettings.originalColor(it) }, resetAppearance = { HUDSettings() }, store = store,
                    savedSlots = savedSlots, onSlotsChanged = { savedSlots = hud.savedPresetSlots(store) }, onStatus = { status = it },
                    globalOptions = {
                        SurfacingSwitch(hud.hidesAfterSurfacing, surfacingVideoTime) { updateHud(hud.copy(hidesAfterSurfacing = it)) }
                        ReelsSafeAreaSwitch(hud.showsReelsSafeArea, stageRatio) { updateHud(hud.copy(showsReelsSafeArea = it)) }
                    },
                ) {
                    if (selected == "depthGauge") {
                        Divider()
                        ToggleRow("左右鏡像", hud.gaugeMirrored) { updateHud(hud.copy(gaugeMirrored = it)) }
                    }
                    if (selected == "profileBlock") {
                        HelpText("排版開啟時，拖曳曲線左右兩邊的中點只改寬度、上下兩邊的中點只改高度（另一邊固定）；拖曳角點或雙指縮放維持比例。")
                    }
                }
            }

            CollapsibleSection("04 / HUD 資訊顯示與隱藏", "單獨隱藏不會影響其他資訊欄位。", visibilityExpanded, { visibilityExpanded = !visibilityExpanded },
                floating, { floating = !floating }) {
                HudVisibilityContent(hud, DepthHUDItems.all, ::updateHud)
            }

            CollapsibleSection("05 / 姓名與國家旗幟", "支援七個國家／地區及六種潛水種類。", identityExpanded, { identityExpanded = !identityExpanded },
                floating, { floating = !floating }) {
                IdentityContent(
                    name = hud.displayName, onName = { updateHud(hud.copy(displayName = it)) },
                    country = hud.country, onCountry = { updateHud(hud.copy(country = it)) },
                    typeLabel = "潛水種類", types = HUDSettings.DIVE_TYPES, type = hud.divingType, onType = { updateHud(hud.copy(divingType = it)) },
                    identityScale = hud.identityScale, onScale = { updateHud(hud.copy(identityScale = it)) },
                    scaleTitle = "姓名、國旗與潛水種類共同大小", help = "國旗、姓名及潛水種類會作為同一組一起移動、縮放與旋轉。",
                )
            }

            // 06 / 輸出影片
            SectionCard {
                SectionTitle("06 / 輸出影片", "依來源影片的畫質輸出新的 MP4，依選擇的版型裁切，保留來源影像與音訊。")
                Text(outputSpec(), color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ExportButton(exporting, canExport) { exportVideo() }
                HelpText("輸出影片不會覆蓋原始影片。")
                ExportJobStatus(exports)
            }
            StatusBlock(error, status)
        }

        if (showsDocked) {
            Box(Modifier.systemBarsPadding().align(Alignment.TopCenter)) {
                DockedPreviewPanel(stageRatio, playback) { stage(Modifier.fillMaxSize(), "docked", editable = false) }
            }
        }
        if (floating) {
            Box(Modifier.fillMaxSize().systemBarsPadding()) {
                FloatingPreviewPanel(stageRatio, playback, floatingPlacement, { floatingPlacement = it }, { floating = false }) {
                    stage(Modifier.fillMaxSize(), "floating", editable = false)
                }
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

    if (confirmSwitch) ModeSwitchDialog(onConfirm = { confirmSwitch = false; onSwitchMode() }, onDismiss = { confirmSwitch = false })
}

@Composable
fun ModeSwitchDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切換潛水模式？") },
        text = { Text("目前匯入的影片與潛水紀錄不會保留；HUD 外觀設定會保留。") },
        confirmButton = { TextButton(onConfirm) { Text("回到模式選擇") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
fun ExportButton(exporting: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) DepthStudioColors.Cyan else Color.Gray.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (exporting) CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.padding(end = 8.dp).height(18.dp))
        Text(if (exporting) "正在輸出影片…" else "輸出影片（另存新檔）", color = if (enabled) Color.Black else Color.White.copy(alpha = 0.55f),
            fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DiveSummary(record: DiveRecord, logName: String?) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DepthStudioColors.Background).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("潛水紀錄摘要", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row {
            SummaryValue("最大深度", record.maximumDepthMeters?.let { "${it.fixed(1)} m" } ?: "—", Modifier.weight(1f))
            SummaryValue("平均深度", record.averageDepthMeters?.let { "${it.fixed(1)} m" } ?: "—", Modifier.weight(1f))
            SummaryValue("紀錄時間", record.durationSeconds?.let { DepthHudScene.timeLabel(it) } ?: "—", Modifier.weight(1f))
        }
        // 1.8: from the log's start of descent, first arrival at the real maximum and return to the surface.
        AverageSpeedsRow(DiveAverageSpeeds.of(DiveLogLandmarks.of(record.samples)))
        record.computerModel?.let { Text("裝置：$it", color = DepthStudioColors.Muted, fontSize = 11.sp) }
        record.serialNumber?.let { Text("序號：$it", color = DepthStudioColors.Muted, fontSize = 11.sp) }
        record.dateTime?.let { Text("紀錄時間：$it", color = DepthStudioColors.Muted, fontSize = 11.sp) }
        logName?.let { Text("來源：$it", color = DepthStudioColors.Muted, fontSize = 11.sp, maxLines = 2) }
    }
}

@Composable
private fun SummaryValue(title: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = DepthStudioColors.Muted, fontSize = 11.sp)
        Text(value, color = DepthStudioColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
