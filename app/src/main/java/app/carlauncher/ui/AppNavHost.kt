package app.carlauncher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.carlauncher.feature.launcher.ui.LauncherActions
import app.carlauncher.feature.launcher.ui.LauncherScreen
import app.carlauncher.feature.map.ui.MapPackScreen
import app.carlauncher.feature.map.ui.MapScreen
import app.carlauncher.feature.map.ui.MapScreenActions
import app.carlauncher.feature.media.ui.PlayerScreen
import app.carlauncher.feature.navigation.ui.NavigationResumeHost
import app.carlauncher.feature.navigation.ui.NavigationScreen
import app.carlauncher.feature.navigation.ui.NavigationScreenActions
import app.carlauncher.feature.routing.ui.RoutePlanScreen
import app.carlauncher.feature.search.ui.SearchScreen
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
                MapScreen(
                    darkTheme = isDark,
                    actions =
                        MapScreenActions(
                            onBack = { navController.popBackStack() },
                            onOpenMaps = { navController.navigate(Routes.MAPS) },
                            onOpenRoutePlan = { navController.navigate(Routes.ROUTE_PLAN) },
                            onOpenSearch = { point ->
                                navController.navigate(
                                    Routes.search(point?.lat, point?.lon),
                                )
                            },
                        ),
                )
            }
            composable(
                route = Routes.SEARCH,
                arguments = Routes.SEARCH_ARGUMENTS,
            ) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onGoToRoutePlan = { navController.navigate(Routes.ROUTE_PLAN) },
                )
            }
            composable(Routes.ROUTE_PLAN) {
                RoutePlanScreen(
                    darkTheme = isDark,
                    onBack = { navController.popBackStack() },
                    onNavigate = { navController.navigate(Routes.NAVIGATE) },
                )
            }
            composable(Routes.NAVIGATE) {
                NavigationScreen(
                    darkTheme = isDark,
                    actions =
                        NavigationScreenActions(
                            onBack = { navController.popBackStack() },
                        ),
                )
            }
            composable(Routes.MAPS) {
                MapPackScreen(
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }

    // Etapa 10 (10.10): oferece retomada de sessao de navegacao na HOME.
    NavigationResumeHost(onNavigate = { navController.navigate(Routes.NAVIGATE) })
}

private fun androidx.navigation.NavGraphBuilder.homeRoute(
    navController: androidx.navigation.NavHostController,
    isDark: Boolean,
) {
    composable(Routes.HOME) {
        LauncherScreen(
            darkTheme = isDark,
            actions =
                LauncherActions(
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenPlayer = { navController.navigate(Routes.PLAYER) },
                    onOpenMap = { navController.navigate(Routes.MAP) },
                    onOpenNavigate = { navController.navigate(Routes.NAVIGATE) },
                    onOpenSearch = { navController.navigate(Routes.search()) },
                ),
        )
    }
}
