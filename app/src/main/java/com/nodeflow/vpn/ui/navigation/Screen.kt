package com.nodeflow.vpn.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(
    val route: String,
    val icon: ImageVector
) {

    data object Home : Screen(
        "home",
        Icons.Default.Home
    )

    data object Devices : Screen(
        "devices",
        Icons.Default.Devices
    )

    data object Cloud : Screen(
        "cloud",
        Icons.Default.Cloud
    )

    data object Settings : Screen(
        "settings",
        Icons.Default.Settings
    )

    data object Info : Screen(
        "info",
        Icons.Default.Info
    )
}