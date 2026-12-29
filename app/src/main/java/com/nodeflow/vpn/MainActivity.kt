package com.nodeflow.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.nodeflow.vpn.ui.NodeFlowApp
import com.nodeflow.vpn.ui.theme.NodeFlowTheme

class MainActivity : ComponentActivity() {
    private val model by viewModels<NodeFlowModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NodeFlowTheme { NodeFlowApp(model) } }
    }
}
