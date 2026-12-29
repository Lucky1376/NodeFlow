package com.nodeflow.vpn.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

private val silent = object : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

internal val LocalFeedback = staticCompositionLocalOf<HapticFeedback> { silent }

@Composable
internal fun Feedback(enabled: Boolean, content: @Composable () -> Unit) {
    val feedback = if (enabled) LocalHapticFeedback.current else silent
    CompositionLocalProvider(LocalFeedback provides feedback, LocalHapticFeedback provides feedback, content = content)
}

@Composable
internal fun tap(type: HapticFeedbackType = HapticFeedbackType.ContextClick, action: () -> Unit): () -> Unit {
    val feedback = LocalFeedback.current
    return {
        feedback.performHapticFeedback(type)
        action()
    }
}

internal fun HapticFeedback.toggle(enabled: Boolean) {
    performHapticFeedback(if (enabled) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
}
