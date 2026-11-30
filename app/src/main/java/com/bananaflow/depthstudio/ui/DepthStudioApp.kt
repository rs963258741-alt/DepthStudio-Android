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
import kotlinx.coroutines.delay

/** Launch animation → mode picker → the chosen mode's screen (mirrors iOS `DepthStudioRootView`). */
@Composable
fun DepthStudioApp() {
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
    }
}
