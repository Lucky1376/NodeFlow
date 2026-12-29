package com.nodeflow.vpn.ui.screens.cloud

import androidx.compose.foundation.background
import com.nodeflow.vpn.ui.components.TopAppbarScreen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nodeflow.vpn.ui.components.rememberScrollProgress
import com.nodeflow.vpn.ui.theme.backgroundDark

@Composable
fun CloudScreen() {

    val (listState, scrollProgress) = rememberScrollProgress()

    var selectedTab by remember { mutableIntStateOf(0) }

    val viewModel: CloudViewModel = viewModel()

    Box(Modifier.fillMaxSize()) {

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 60.dp)
        ) {

            item {

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {

                    CloudTabs(
                        selected = selectedTab,
                        onSelect = { selectedTab = it }
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    when (selectedTab) {
                        0 -> DeploySection(
                            state = viewModel.state,
                            onIpChange = viewModel::onIpChange,
                            onPortChange = viewModel::onPortChange,
                            onUserChange = viewModel::onUserChange,
                            onPasswordChange = viewModel::onPasswordChange,
                            onDeploy = viewModel::deploy
                        )
                        1 -> NodesSection()
                    }
                }
            }
        }

        TopAppbarScreen(
            title = "Серверная",
            scrollProgress = scrollProgress,
            content = {}
        )
    }
}

@Composable
fun CloudTabs(
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val tabs = listOf("Deploy", "Nodes")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        SingleChoiceSegmentedButtonRow {
            tabs.forEachIndexed { index, label ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = tabs.size
                    ),
                    selected = selected == index,
                    onClick = { onSelect(index) },
                    label = { Text(label) }
                )
            }
        }
    }
}