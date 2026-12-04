package app.carlauncher.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.carlauncher.feature.launcher.ui.LauncherScreen
import app.carlauncher.feature.media.ui.PlayerScreen
import app.carlauncher.feature.settings.ui.SettingsScreen

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            LauncherScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenPlayer = { navController.navigate(Routes.PLAYER) },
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
    }
}
