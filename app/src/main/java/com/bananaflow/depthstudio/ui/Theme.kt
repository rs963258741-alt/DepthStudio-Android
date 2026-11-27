package com.bananaflow.depthstudio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Same palette as iOS `DepthStudioColors`. */
object DepthStudioColors {
    val Background = Color(red = 0.025f, green = 0.055f, blue = 0.08f)
    val Card = Color(red = 0.045f, green = 0.085f, blue = 0.105f)
    val Cyan = Color(red = 0.24f, green = 0.87f, blue = 0.97f)
    val Muted = Color(red = 0.55f, green = 0.70f, blue = 0.75f)
}

@Composable
fun DepthStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = DepthStudioColors.Cyan,
            onPrimary = DepthStudioColors.Background,
            background = DepthStudioColors.Background,
            onBackground = Color.White,
            surface = DepthStudioColors.Card,
            onSurface = Color.White,
        ),
        content = content,
    )
}
