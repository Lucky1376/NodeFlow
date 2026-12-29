package com.nodeflow.vpn.ui.screens.info

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nodeflow.vpn.ui.components.TopAppbarScreen
import com.nodeflow.vpn.ui.components.rememberScrollProgress

@Composable
fun InfoScreen() {

    val (listState, scrollProgress) = rememberScrollProgress()

    Box(Modifier.fillMaxSize()) {

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 60.dp)
        ) {

            items(50) { index ->
                Text("Текст внутри InfoScreen ${index + 1}")
            }
        }

        TopAppbarScreen(
            title = "Информация",
            scrollProgress = scrollProgress,
            content = {}
        )
    }
}