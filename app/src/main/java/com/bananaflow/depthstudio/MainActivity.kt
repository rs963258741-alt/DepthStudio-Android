package com.bananaflow.depthstudio

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bananaflow.depthstudio.ui.DepthStudioApp
import com.bananaflow.depthstudio.ui.DepthStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        CrashLog.install(applicationContext)
        val crashReport = CrashLog.takeReport(applicationContext)
        setContent {
            DepthStudioTheme {
                DepthStudioApp(crashReport)
            }
        }
    }
}
