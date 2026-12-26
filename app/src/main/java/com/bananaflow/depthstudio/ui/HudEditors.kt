package com.bananaflow.depthstudio.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bananaflow.depthstudio.core.DiveSurfacing
import com.bananaflow.depthstudio.core.HUDColor
import com.bananaflow.depthstudio.core.HUDCountryOption
import com.bananaflow.depthstudio.core.HUDItemDefinition
import com.bananaflow.depthstudio.core.HUDItemStyle
import com.bananaflow.depthstudio.core.HUDLayoutSettings
import com.bananaflow.depthstudio.core.HUDTransform
import com.bananaflow.depthstudio.core.KeyValueStore
import com.bananaflow.depthstudio.core.ReelsSafeArea
import com.bananaflow.depthstudio.core.roundedAway
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** SharedPreferences as the core's key-value store (the iOS app uses UserDefaults). */
class PrefsStore(context: Context) : KeyValueStore {
    private val prefs = context.getSharedPreferences("depthstudio", Context.MODE_PRIVATE)
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    override fun remove(key: String) { prefs.edit().remove(key).apply() }
}

/** 「將目前排版設為預設1／2」 and 「預設1／預設2」. */
@Composable
fun HudPresetButtons(savedSlots: Set<Int>, onSave: (Int) -> Unit, onApply: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2).forEach { slot ->
                PillButton("將目前排版設為預設$slot", { onSave(slot) }, Modifier.weight(1f), icon = Icons.Filled.PushPin)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2).forEach { slot ->
                val saved = slot in savedSlots
                PillButton(if (saved) "預設$slot" else "預設${slot}（未設定）", { onApply(slot) }, Modifier.weight(1f),
                    selected = saved, enabled = saved, icon = Icons.Filled.Layers, color = if (saved) DepthStudioColors.Cyan else DepthStudioColors.Muted)
            }
        }
    }
}

/** Confirmation for 「將目前排版設為預設N」. */
@Composable
fun PresetConfirmDialog(slot: Int?, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    if (slot == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("將目前排版設為預設${slot}？") },
        text = {
            Text(
                if (slot == 1) "儲存目前的位置、大小、旋轉、顯示欄位與字體顏色／陰影／對比。之後按「預設1」或「恢復預設位置」就會回到這個排版，重新啟動 App 也一樣。"
                else "儲存目前的位置、大小、旋轉、顯示欄位與字體顏色／陰影／對比。之後按「預設2」就會套用這個排版，重新啟動 App 也一樣。",
            )
        },
        confirmButton = { TextButton({ onConfirm(slot) }) { Text("設為預設$slot") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

/** Colours offered for 字體顏色 (the iOS app uses the system colour picker). */
private val paletteColors = listOf(
    HUDColor(1.0, 1.0, 1.0), HUDColor(0.38, 0.91, 1.0), HUDColor(0.30, 0.62, 1.0), HUDColor(0.55, 0.40, 1.0),
    HUDColor(1.0, 0.45, 0.75), HUDColor(1.0, 0.30, 0.30), HUDColor(1.0, 0.58, 0.15), HUDColor(1.0, 0.80, 0.35),
    HUDColor(0.98, 0.95, 0.30), HUDColor(0.45, 0.95, 0.45), HUDColor(0.10, 0.75, 0.55), HUDColor(0.75, 0.92, 0.97),
    HUDColor(0.6, 0.6, 0.6), HUDColor(0.0, 0.0, 0.0),
)

/** 字體顏色、陰影、對比 for the field being edited (mirrors iOS `HUDStyleEditor`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HudStyleEditor(itemTitle: String, style: HUDItemStyle, originalColor: HUDColor, onChange: (HUDItemStyle) -> Unit, onApplyToAll: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("「${itemTitle}」的字體顏色、陰影與對比", color = DepthStudioColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("字體顏色", color = Color.White, fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            paletteColors.forEach { color ->
                val selected = style.color?.let { sameColor(it, color) } ?: sameColor(originalColor, color)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(color.argb))
                        .border(if (selected) 3.dp else 1.dp, if (selected) DepthStudioColors.Cyan else Color.White.copy(alpha = 0.3f), CircleShape)
                        .clickable { onChange(style.copy(color = color)) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(Icons.Filled.Check, null, tint = if (color.red + color.green + color.blue > 1.5) Color.Black else Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
        SmallButton("原色", { onChange(style.copy(color = null)) }, enabled = style.color != null, color = DepthStudioColors.Muted)
        SliderRow("陰影", style.shadow, HUDItemStyle.SHADOW_MIN..HUDItemStyle.SHADOW_MAX, "%", 100.0) { onChange(style.copy(shadow = it)) }
        SliderRow("對比", style.contrast, HUDItemStyle.CONTRAST_MIN..HUDItemStyle.CONTRAST_MAX, "%", 100.0) { onChange(style.copy(contrast = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("套用到所有欄位", onApplyToAll, color = DepthStudioColors.Muted)
            SmallButton("重設此欄位樣式", { onChange(HUDItemStyle()) }, enabled = !style.isDefault, color = DepthStudioColors.Muted)
        }
    }
}

private fun sameColor(a: HUDColor, b: HUDColor) = abs(a.red - b.red) < 0.01 && abs(a.green - b.green) < 0.01 && abs(a.blue - b.blue) < 0.01

/** Rotation in 0..<360, snapped to the nearest right angle within 7° when [snap]. */
fun normalizedRotation(value: Double, snap: Boolean): Double {
    var degree = ((value % 360) + 360) % 360
    if (snap) {
        val nearest = (degree / 90).roundedAway() * 90
        val delta = min(abs(degree - nearest), 360 - abs(degree - nearest))
        if (delta <= 7) degree = nearest % 360
    }
    return degree
}

/** 03 / HUD 外觀與自由排版 (shared by both modes). */
@Composable
fun <T : HUDLayoutSettings<T>> HudAppearanceContent(
    settings: T,
    onChange: (T) -> Unit,
    definitions: List<HUDItemDefinition>,
    selectedId: String,
    onSelectId: (String) -> Unit,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    originalColor: (String) -> HUDColor,
    resetAppearance: () -> T,
    store: KeyValueStore,
    savedSlots: Set<Int>,
    onSlotsChanged: () -> Unit,
    onStatus: (String) -> Unit,
    /** 1.11: switches for the whole HUD (出水後隱藏所有數據, 顯示 Reels 安全區), after 整體垂直偏移. */
    globalOptions: @Composable () -> Unit = {},
    /** Options of the selected item only (the depth gauge's 「左右鏡像」, 1.8; the trailing lambda). */
    itemOptions: @Composable () -> Unit = {},
) {
    val transform = settings.transforms[selectedId] ?: HUDTransform()
    val title = definitions.firstOrNull { it.id == selectedId }?.title ?: ""
    ToggleRow("開啟任意排版", editing, onChange = onEditingChange)
    HelpText("與預覽區的「排版」按鈕同步；開啟後所有 HUD 欄位都可以直接拖曳。")
    MenuPicker("目前編輯項目", definitions.map { it.id }, selectedId, { id -> definitions.first { it.id == id }.title }, onSelectId)
    SliderRow("項目大小", transform.scale, 0.3..3.0, "%", 100.0) { onChange(settings.withTransform(selectedId, transform.copy(scale = it))) }
    SliderRow("旋轉角度", transform.rotation, 0.0..359.0, "°") {
        onChange(settings.withTransform(selectedId, transform.copy(rotation = normalizedRotation(it, snap = false))))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.0, 90.0, 180.0, 270.0).forEach { angle ->
            SmallButton("${angle.toInt()}°", { onChange(settings.withTransform(selectedId, transform.copy(rotation = angle))) }, Modifier.weight(1f))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton("逆時針 90°", { onChange(settings.withTransform(selectedId, transform.copy(rotation = normalizedRotation(transform.rotation - 90, true)))) },
            Modifier.weight(1f), color = DepthStudioColors.Muted)
        SmallButton("順時針 90°", { onChange(settings.withTransform(selectedId, transform.copy(rotation = normalizedRotation(transform.rotation + 90, true)))) },
            Modifier.weight(1f), color = DepthStudioColors.Muted)
        SmallButton("重設此項目", { onChange(settings.withTransform(selectedId, HUDTransform())) }, Modifier.weight(1f), color = DepthStudioColors.Muted)
    }
    itemOptions()
    Divider()
    HudStyleEditor(title, settings.style(selectedId), originalColor(selectedId), { onChange(settings.withStyle(it, selectedId)) }) {
        val style = settings.style(selectedId)
        var next = settings
        for (item in definitions) next = next.withStyle(style, item.id)
        onChange(next)
        onStatus("已將「${title}」的字體顏色、陰影與對比套用到所有欄位。")
    }
    Divider()
    SliderRow("HUD 透明度", settings.opacity, 0.2..1.0, "%", 100.0) { onChange(settings.withLayout(opacity = it)) }
    SliderRow("HUD 字體大小", settings.fontScale, 0.7..1.4, "%", 100.0) { onChange(settings.withLayout(fontScale = it)) }
    SliderRow("HUD 整體垂直偏移", settings.verticalOffset, -15.0..25.0, "%") { onChange(settings.withLayout(verticalOffset = it)) }
    globalOptions()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton("恢復預設位置", { onChange(settings.restoringDefaultPositions(store)) })
        SmallButton("重設外觀", { onChange(resetAppearance().restoringDefaultPositions(store)) }, color = DepthStudioColors.Muted)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (1 in savedSlots) "目前預設：預設1（你設定的排版）" else "目前預設：原廠排版", color = DepthStudioColors.Muted, fontSize = 11.sp,
            modifier = Modifier.weight(1f))
        if (1 in savedSlots) {
            SmallButton("改回原廠預設", {
                settings.clearPreset(1, store)
                onSlotsChanged()
                onStatus("已清除預設1；「恢復預設位置」會回到原廠排版。")
            }, color = DepthStudioColors.Muted)
        }
    }
    HelpText("排版模式開啟時，直接拖曳預覽中的任一 HUD 欄位；位置會依畫面比例儲存，項目中心會吸附到畫面正中央（依目前版型）及其他可見欄位。")
}

private val WarningColor = Color(ReelsSafeArea.WARNING_COLOR.argb)

/**
 * 1.11 (iOS 1.9, V2 item 02): 「出水後隱藏所有數據」 with the surfacing it uses, or the warning
 * when there is none (the HUD then keeps showing).
 */
@Composable
fun SurfacingSwitch(checked: Boolean, surfacingTime: Double?, onChange: (Boolean) -> Unit) {
    ToggleRow(DiveSurfacing.SWITCH_TITLE, checked, onChange = onChange)
    HelpText("開啟後，從出水時間起整組 HUD 立即消失，影片與原音繼續播放；各欄位的顯示勾選不變。")
    if (checked) {
        if (surfacingTime != null) {
            Text("出水時間：影片 ${DiveSurfacing.clock(surfacingTime)}", color = DepthStudioColors.Muted, fontSize = 12.sp)
        } else {
            Text("⚠ ${DiveSurfacing.UNKNOWN_MESSAGE}", color = WarningColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 1.11 (iOS 1.9, V2 item 03): 「顯示 Reels 安全區」 (an editing aid, never in the video). */
@Composable
fun ReelsSafeAreaSwitch(checked: Boolean, stageRatio: Double, onChange: (Boolean) -> Unit) {
    ToggleRow(ReelsSafeArea.TITLE, checked, onChange = onChange)
    HelpText("依 Instagram Reels 一般貼文的 9:16 畫面標示不會被介面遮住的範圍：避開頂部標題、底部帳號與說明文字，以及右下方的按讚、留言、分享按鈕（所以是 L 形）。超出的欄位以橘色外框提醒，仍可自由拖曳。只在編輯時顯示，不會輸出到影片。")
    if (checked && !ReelsSafeArea.applies(stageRatio)) {
        Text(ReelsSafeArea.OTHER_RATIO_HINT, color = WarningColor, fontSize = 12.sp)
    }
}

/** 04 / HUD 資訊顯示與隱藏. */
@Composable
fun <T : HUDLayoutSettings<T>> HudVisibilityContent(settings: T, definitions: List<HUDItemDefinition>, onChange: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton("全部顯示", { onChange(settings.withAllVisible(true)) })
        SmallButton("全部隱藏", { onChange(settings.withAllVisible(false)) })
    }
    definitions.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { item ->
                ToggleRow(item.title, settings.visibility[item.id] != false, Modifier.weight(1f)) { onChange(settings.withVisibility(item.id, it)) }
            }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
}

/** 05 / 姓名與國家旗幟. */
@Composable
fun IdentityContent(
    name: String, onName: (String) -> Unit,
    country: String, onCountry: (String) -> Unit,
    typeLabel: String, types: List<String>, type: String, onType: (String) -> Unit,
    identityScale: Double, onScale: (Double) -> Unit, scaleTitle: String, help: String,
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    OutlinedTextField(
        value = name,
        onValueChange = { onName(it.take(30)) },
        placeholder = { Text("姓名（最多 30 字）") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = DepthStudioColors.Cyan, focusedTextColor = Color.White, unfocusedTextColor = Color.White),
    )
    MenuPicker("國家／地區", HUDCountryOption.all.map { it.id }, country, { id -> HUDCountryOption.all.first { it.id == id }.title }, onCountry)
    if (types.isNotEmpty()) MenuPicker(typeLabel, types, type, { it }, onType)
    SliderRow(scaleTitle, identityScale, 0.6..1.8, "%", 100.0, onScale)
    HelpText(help)
}

@Suppress("unused")
private fun percent(value: Double) = "${(value * 100).roundToInt()}%"
