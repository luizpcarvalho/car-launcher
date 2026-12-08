package app.carlauncher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.feature.launcher.ui.LauncherActions
import app.carlauncher.feature.launcher.ui.LauncherScreen
import app.carlauncher.feature.media.ui.PlayerScreen
import app.carlauncher.feature.settings.ui.SettingsScreen

@Composable
fun AppNavHost(darkTheme: Boolean?) {
    val navController = rememberNavController()
    val isDark = darkTheme ?: isSystemInDarkTheme()
    Box(modifier = Modifier.fillMaxSize()) {
        // Etapa 13 (13.2): papel de parede atras de toda a navegacao.
        WallpaperBackdrop()
        NavHost(navController = navController, startDestination = Routes.HOME) {
            homeRoute(navController, isDark)
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    onOpenMaps = { navController.navigate(Routes.OM_REGIONS) },
                )
            }
            composable(Routes.ABOUT) {
                AboutScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.PLAYER) {
                PlayerScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.MAP) {
                app.carlauncher.feature.map.ui
                    .OrganicMapsMapScreen(
                        onBack = { navController.popBackStack() },
                        onOpenRegions = { navController.navigate(Routes.OM_REGIONS) },
                        appDarkTheme = isDark,
                    )
            }
            composable(Routes.OM_REGIONS) {
                app.carlauncher.feature.map.ui
                    .OrganicMapsRegionsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.APPS) {
                app.carlauncher.feature.launcher.ui.AppsScreen(
                    onBack = { navController.popBackStack() },
                    actions = homeActions(navController),
                )
            }
        }
    }
}

private fun androidx.navigation.NavGraphBuilder.homeRoute(
    navController: androidx.navigation.NavHostController,
    isDark: Boolean,
) {
    composable(Routes.HOME) {
        LauncherScreen(
            darkTheme = isDark,
            actions = homeActions(navController),
        )
    }
}

/** Acoes de navegacao compartilhadas entre HOME e gaveta de apps. */
private fun homeActions(navController: androidx.navigation.NavHostController) =
    LauncherActions(
        onOpenSettings = {
            StartupTimer.mark("nav_settings", sinceLast = true)
            navController.navigate(Routes.SETTINGS)
        },
        onOpenPlayer = {
            StartupTimer.mark("nav_player", sinceLast = true)
            navController.navigate(Routes.PLAYER)
        },
        onOpenMap = {
            StartupTimer.mark("nav_map", sinceLast = true)
            navController.navigate(Routes.MAP)
        },
        onOpenNavigate = {
            StartupTimer.mark("nav_map", sinceLast = true)
            navController.navigate(Routes.MAP)
        },
        onOpenSearch = {
            StartupTimer.mark("nav_map", sinceLast = true)
            navController.navigate(Routes.MAP)
        },
        onOpenApps = {
            StartupTimer.mark("nav_apps", sinceLast = true)
            navController.navigate(Routes.APPS)
        },
    )
