package com.nodeflow.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import com.nodeflow.vpn.data.AppTheme
import com.nodeflow.vpn.data.Preferences
import com.nodeflow.vpn.ui.Feedback
import com.nodeflow.vpn.ui.NodeFlowApp
import com.nodeflow.vpn.ui.theme.NodeFlowTheme

class MainActivity : ComponentActivity() {
    private val model by viewModels<NodeFlowModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val preferences = model.data?.preferences ?: Preferences()
            val dark = when (preferences.theme) {
                AppTheme.SYSTEM -> isSystemInDarkTheme()
                AppTheme.LIGHT -> false
                AppTheme.DARK -> true
            }
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            NodeFlowTheme(darkTheme = dark, dynamicColor = preferences.dynamic) {
                Feedback(preferences.haptics) { NodeFlowApp(model) }
            }
        }
    }
}
