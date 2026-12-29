package com.nodeflow.vpn.ui.navigation

import androidx.compose.foundation.layout.height
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController

@Composable
fun BottomNavBar(
    currentRoute: String?,
    navController: NavHostController
) {

    val items = listOf(
        Screen.Home,
        Screen.Devices,
        Screen.Cloud,
        Screen.Settings,
        Screen.Info
    )

    BottomAppBar(
    ) {

        items.forEach { item ->

            NavigationBarItem(

                selected = currentRoute == item.route,

                onClick = {

                    navController.navigate(item.route) {

                        launchSingleTop = true

                        restoreState = true

                        popUpTo(navController.graph.startDestinationId) {
                            saveState = true
                        }

                    }

                },

                icon = {
                    Icon(
                        item.icon,
                        null
                    )
                }

            )

        }

    }

}