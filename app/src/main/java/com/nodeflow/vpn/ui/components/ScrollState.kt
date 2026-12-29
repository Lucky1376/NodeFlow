package com.nodeflow.vpn.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

@Composable
fun rememberScrollProgress(
    threshold: Float = 150f
): Pair<LazyListState, Float> {

    val listState = rememberLazyListState()

    val progress by remember {
        derivedStateOf {
            val offset = if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset.toFloat()
            } else {
                threshold
            }

            (offset / threshold).coerceIn(0f, 1f)
        }
    }

    return listState to progress
}