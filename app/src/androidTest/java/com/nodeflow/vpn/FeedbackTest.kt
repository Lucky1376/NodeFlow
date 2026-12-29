package com.nodeflow.vpn

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.nodeflow.vpn.ui.*
import com.nodeflow.vpn.ui.theme.NodeFlowTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FeedbackTest {
    @get:Rule val ui = createComposeRule()

    @Test fun actionsAndChoicesRespectDisabledFeedback() {
        val events = mutableListOf<HapticFeedbackType>()
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                events += hapticFeedbackType
            }
        }
        var enabled by mutableStateOf(true)
        var actions = 0
        ui.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                Feedback(enabled) {
                    NodeFlowTheme {
                        Column {
                            Primary("Применить", Icons.Rounded.Check) { actions++ }
                            ColorGrid(listOf(0, 1), 0) { actions++ }
                        }
                    }
                }
            }
        }
        fun tapBoth() {
            ui.onNodeWithText("Применить").performClick()
            ui.onNodeWithContentDescription("Мятный").performClick()
        }
        tapBoth()
        ui.runOnIdle { enabled = false }
        tapBoth()
        ui.runOnIdle {
            assertEquals(4, actions)
            assertEquals(listOf(HapticFeedbackType.ContextClick, HapticFeedbackType.SegmentTick), events)
        }
    }
}
