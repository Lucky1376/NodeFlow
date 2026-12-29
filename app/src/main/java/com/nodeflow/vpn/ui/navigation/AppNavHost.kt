package com.nodeflow.vpn.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.nodeflow.vpn.ui.screens.cloud.CloudScreen
import com.nodeflow.vpn.ui.screens.devices.DevicesScreen
import com.nodeflow.vpn.ui.screens.home.HomeScreen
import com.nodeflow.vpn.ui.screens.info.InfoScreen
import com.nodeflow.vpn.ui.screens.settings.SettingsScreen

@Composable
fun AppNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier
) {

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route,
        modifier = modifier,

        enterTransition = {
            slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.Left,
                animationSpec = tween(300)
            )
        },
        exitTransition = {
            slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.Left,
                animationSpec = tween(300)
            )
        },
        popEnterTransition = {
            slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.Right,
                animationSpec = tween(300)
            )
        },
        popExitTransition = {
            slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.Right,
                animationSpec = tween(300)
            )
        }
    ) {

        composable(Screen.Home.route) {
            HomeScreen()
        }

        composable(Screen.Devices.route) {
            DevicesScreen()
        }

        composable(Screen.Cloud.route) {
            CloudScreen()
        }

        composable(Screen.Settings.route) {
            SettingsScreen()
        }

        composable(Screen.Info.route) {
            InfoScreen()
        }
    }
}