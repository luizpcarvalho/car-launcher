package app.carlauncher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.carlauncher.feature.launcher.ui.LauncherScreen
import app.carlauncher.feature.map.ui.MapPackScreen
import app.carlauncher.feature.map.ui.MapScreen
import app.carlauncher.feature.media.ui.PlayerScreen
import app.carlauncher.feature.routing.ui.RoutePlanScreen
import app.carlauncher.feature.settings.ui.SettingsScreen

@Composable
fun AppNavHost(darkTheme: Boolean?) {
    val navController = rememberNavController()
    val isDark = darkTheme ?: isSystemInDarkTheme()
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            LauncherScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenPlayer = { navController.navigate(Routes.PLAYER) },
                onOpenMap = { navController.navigate(Routes.MAP) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.PLAYER) {
            PlayerScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.MAP) {
            MapScreen(
                darkTheme = isDark,
                onBack = { navController.popBackStack() },
                onOpenMaps = { navController.navigate(Routes.MAPS) },
                onOpenRoutePlan = { navController.navigate(Routes.ROUTE_PLAN) },
            )
        }
        composable(Routes.ROUTE_PLAN) {
            RoutePlanScreen(
                darkTheme = isDark,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.MAPS) {
            MapPackScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}
