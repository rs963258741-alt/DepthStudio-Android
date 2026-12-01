package com.bananaflow.depthstudio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bananaflow.depthstudio.DiveMode
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Launch animation → mode picker → the chosen mode's screen (mirrors iOS `DepthStudioRootView`). */
@Composable
fun DepthStudioApp(crashReport: String? = null) {
    var showingLaunchAnimation by rememberSaveable { mutableStateOf(true) }
    var mode by rememberSaveable { mutableStateOf<DiveMode?>(null) }

    LaunchedEffect(Unit) {
        if (showingLaunchAnimation) {
            delay(2_700)
            showingLaunchAnimation = false
        }
    }

    // Helper texts: hidden at every launch (not saved), shown with the 「?」 button.
    val help = remember { HelpState() }

    ProvideHelp(help) {
    Box(Modifier.fillMaxSize().background(DepthStudioColors.Background)) {
        Crossfade(targetState = mode, animationSpec = tween(300), label = "mode") { current ->
            when (current) {
                null -> ModeSelectionScreen(onSelect = { mode = it })
                DiveMode.DEPTH -> DepthModeScreen(onSwitchMode = { mode = null })
                DiveMode.POOL -> PoolModeScreen(onSwitchMode = { mode = null })
            }
        }

        AnimatedVisibility(
            visible = showingLaunchAnimation,
            enter = EnterTransition.None,
            exit = fadeOut(tween(550)),
        ) {
            LaunchAnimation()
        }
    }
    if (!showingLaunchAnimation) CrashReportDialog(crashReport)
    }
}

/** Shows the error of the last crash once, with a button to copy it for the developer. */
@Composable
private fun CrashReportDialog(report: String?) {
    if (report == null) return
    var shown by rememberSaveable { mutableStateOf(true) }
    if (!shown) return
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = { shown = false },
        title = { Text("上次 App 意外關閉") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text("請按「複製錯誤資訊」，貼給開發者以便修正。", fontSize = 13.sp)
                Text(report, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
        },
        confirmButton = {
            TextButton({
                clipboard.setText(AnnotatedString(report))
                shown = false
            }) { Text("複製錯誤資訊") }
        },
        dismissButton = { TextButton({ shown = false }) { Text("關閉") } },
    )
}
