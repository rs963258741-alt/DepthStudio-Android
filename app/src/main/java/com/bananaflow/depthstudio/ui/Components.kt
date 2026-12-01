package com.bananaflow.depthstudio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import com.bananaflow.depthstudio.core.OutputAspect
import com.bananaflow.depthstudio.core.StudioFormat
import kotlin.math.roundToInt

/** Whether the helper texts are shown (the 「?」 button; hidden at every launch, never saved). */
class HelpState {
    var isShown by mutableStateOf(false)
}

val LocalHelp = compositionLocalOf { HelpState() }

/** A description that is shown only while help is on (or always when [isHelp] is false). */
@Composable
fun HelpText(text: String, isHelp: Boolean = true, color: Color = DepthStudioColors.Muted, size: TextUnit = 11.sp) {
    if (!isHelp || LocalHelp.current.isShown) {
        Text(text, color = color, fontSize = size)
    }
}

@Composable
fun ProvideHelp(help: HelpState, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHelp provides help, content = content)
}

/** The small 「?」 next to the mode switch. */
@Composable
fun HelpToggleButton() {
    val help = LocalHelp.current
    val cyan = DepthStudioColors.Cyan
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(if (help.isShown) cyan else cyan.copy(alpha = 0.12f))
            .border(1.dp, cyan.copy(alpha = 0.35f), CircleShape)
            .clickable { help.isShown = !help.isShown },
        contentAlignment = Alignment.Center,
    ) {
        Text("?", color = if (help.isShown) Color.Black else cyan, fontSize = 13.sp, fontWeight = FontWeight.Black)
    }
}

val SectionTitleColor = Color(0.67f, 0.91f, 0.98f)

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(DepthStudioColors.Card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun SectionTitle(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = SectionTitleColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        HelpText(subtitle)
    }
}

/** Section title with the 「預覽影像」 button. */
@Composable
fun SectionHeader(title: String, subtitle: String, previewShown: Boolean, onTogglePreview: () -> Unit) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title, subtitle, Modifier.weight(1f))
        FloatingPreviewButton(previewShown, onTogglePreview)
    }
}

/** A section that folds open and closed (DisclosureGroup). */
@Composable
fun CollapsibleSection(
    title: String, subtitle: String, expanded: Boolean, onToggle: () -> Unit,
    previewShown: Boolean, onTogglePreview: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    SectionCard {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.weight(1f).clickable(onClick = onToggle), verticalAlignment = Alignment.Top) {
                SectionTitle(title, subtitle, Modifier.weight(1f))
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = DepthStudioColors.Cyan)
            }
            FloatingPreviewButton(previewShown, onTogglePreview)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
fun FloatingPreviewButton(isShowing: Boolean, onToggle: () -> Unit) {
    val cyan = DepthStudioColors.Cyan
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isShowing) cyan else DepthStudioColors.Background)
            .border(1.dp, cyan.copy(alpha = 0.4f), CircleShape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(if (isShowing) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null,
            tint = if (isShowing) Color.Black else cyan, modifier = Modifier.size(14.dp))
        Text(if (isShowing) "關閉預覽" else "預覽影像", color = if (isShowing) Color.Black else cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** A capsule button (filled when [selected]). */
@Composable
fun PillButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true,
    icon: ImageVector? = null, color: Color = DepthStudioColors.Cyan,
) {
    val alpha = if (enabled) 1f else 0.4f
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) color.copy(alpha = alpha) else DepthStudioColors.Background)
            .border(1.dp, color.copy(alpha = 0.4f * alpha), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        val fg = (if (selected) Color.Black else color).copy(alpha = alpha)
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(14.dp))
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A plain bordered button (iOS .bordered). */
@Composable
fun SmallButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    color: Color = DepthStudioColors.Cyan, filled: Boolean = false,
) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, color.copy(alpha = if (enabled) 0.45f else 0.15f)),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
            containerColor = if (filled) color else color.copy(alpha = 0.10f),
            contentColor = if (filled) Color.Black else color,
            disabledContentColor = color.copy(alpha = 0.35f),
            disabledContainerColor = color.copy(alpha = 0.05f),
        ),
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun SliderRow(
    title: String, value: Double, range: ClosedFloatingPointRange<Double>, suffix: String, multiplier: Double = 1.0,
    onChange: (Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row {
            Text(title, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("${(value * multiplier).roundToInt()}$suffix", color = DepthStudioColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.toFloat().coerceIn(range.start.toFloat(), range.endInclusive.toFloat()),
            onValueChange = { onChange(it.toDouble()) },
            valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
            colors = SliderDefaults.colors(thumbColor = DepthStudioColors.Cyan, activeTrackColor = DepthStudioColors.Cyan),
        )
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = DepthStudioColors.Cyan, checkedThumbColor = Color.White),
        )
    }
}

/** A labelled menu picker (iOS Picker .menu). */
@Composable
fun <T> MenuPicker(label: String, options: List<T>, selected: T, title: (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DepthStudioColors.Cyan.copy(alpha = 0.12f))
                    .clickable { open = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title(selected), color = DepthStudioColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
                Icon(Icons.Filled.ArrowDropDown, null, tint = DepthStudioColors.Cyan, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(title(option), fontSize = 13.sp) }, onClick = {
                        open = false
                        onSelect(option)
                    })
                }
            }
        }
    }
}

/** 版型 picker: 原始 / 1:1 / 4:5 / 9:16 / 16:9. */
@Composable
fun OutputAspectPicker(selection: OutputAspect, onSelect: (OutputAspect) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        OutputAspect.entries.forEach { aspect ->
            val selected = aspect == selection
            val height = when (aspect) {
                OutputAspect.ORIGINAL, OutputAspect.SQUARE -> 52.dp
                OutputAspect.PORTRAIT45 -> 58.dp
                OutputAspect.VERTICAL916 -> 66.dp
                OutputAspect.LANDSCAPE169 -> 42.dp
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.10f))
                    .clickable { onSelect(aspect) },
                contentAlignment = Alignment.Center,
            ) {
                Text(aspect.title, color = if (selected) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Play / scrub / step controls under the preview. */
@Composable
fun PlaybackControls(playback: PlaybackController) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DepthStudioColors.Cyan.copy(alpha = 0.15f))
                    .clickable { playback.togglePlayback() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "播放／暫停", tint = DepthStudioColors.Cyan)
            }
            Slider(
                value = playback.currentTime.toFloat().coerceIn(0f, maxOf(playback.duration, 0.1).toFloat()),
                onValueChange = { playback.seek(it.toDouble()) },
                valueRange = 0f..maxOf(playback.duration, 0.1).toFloat(),
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = DepthStudioColors.Cyan, activeTrackColor = DepthStudioColors.Cyan),
            )
            Text(
                "${StudioFormat.clock(playback.currentTime)} / ${StudioFormat.clock(playback.duration)}",
                color = DepthStudioColors.Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(-0.5 to "-0.5s", -0.033 to "-0.03s", 0.033 to "+0.03s", 0.5 to "+0.5s").forEach { (step, label) ->
                SmallButton(label, { playback.step(step) }, Modifier.weight(1f), color = DepthStudioColors.Muted)
            }
        }
    }
}

@Composable
fun StatusBlock(errorMessage: String?, statusMessage: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (errorMessage != null) {
            Text(
                errorMessage, color = Color(0xFFFF6B6B), fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.Red.copy(alpha = 0.1f)).padding(10.dp),
            )
        }
        Text(statusMessage, color = DepthStudioColors.Muted, fontSize = 13.sp)
    }
}

@Composable
fun Divider() {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
}

/**
 * Closes the keyboard when the user taps an empty part of the page or starts scrolling
 * (like iOS's interactive keyboard dismissal). Buttons and fields keep their own taps.
 */
@Composable
fun Modifier.dismissKeyboardOnTapOrScroll(): Modifier {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val connection = remember(focusManager, keyboard) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput && available.y != 0f) {
                    keyboard?.hide()
                    focusManager.clearFocus()
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    return this
        .pointerInput(focusManager, keyboard) {
            detectTapGestures(onTap = {
                keyboard?.hide()
                focusManager.clearFocus()
            })
        }
        .nestedScroll(connection)
}
