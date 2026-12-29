package com.nodeflow.vpn.ui.screens.cloud

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp

@Composable
fun NodesSection() {
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            "NODES SECTION",
            style = MaterialTheme.typography.titleLarge
        )

        Spacer(modifier = Modifier.height(12.dp))

        repeat(3) { index ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Node #$index")
                    Text("Status: active")
                }
            }
        }
    }
}