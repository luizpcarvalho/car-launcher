package app.carlauncher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.carlauncher.core.common.media.MediaInterruptionEvent
import app.carlauncher.core.common.media.MediaInterruptionEvents
import app.carlauncher.core.common.media.MediaInterruptionKind
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.feature.launcher.ui.LauncherActions
import app.carlauncher.feature.launcher.ui.LauncherScreen
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute
import app.carlauncher.feature.media.ui.PlayerScreen
import app.carlauncher.feature.settings.ui.SettingsScreen
import kotlinx.coroutines.flow.SharedFlow
import app.carlauncher.feature.map.R as MapR

@Composable
fun AppNavHost(
    darkTheme: Boolean?,
    homeRequests: SharedFlow<Unit>,
) {
    val navController = rememberNavController()
    HomeResetEffect(navController, homeRequests)
    val isDark = darkTheme ?: isSystemInDarkTheme()
    val resumeDestination by OrganicMapsRoute.pendingResume.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var resumeRequested by remember { mutableStateOf(false) }
    LaunchedEffect(resumeRequested) {
        if (resumeRequested) {
            // Retoma no contexto em que o usuario esta — sem navegar
            // para a tela cheia do mapa: o mini-mapa da HOME mostra a
            // navegacao e quem esta no mapa ja esta no mapa. Empurrar
            // Routes.MAP arrancava o usuario da tela atual.
            OrganicMapsRoute.awaitAttachAndResume()
            resumeRequested = false
        }
    }
    LaunchedEffect(context) { OrganicMapsRoute.observePendingResume(context) }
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
                val actions = remember(navController) { homeActions(navController) }
                app.carlauncher.feature.launcher.ui.AppsScreen(
                    onBack = { navController.popBackStack() },
                    actions = actions,
                )
            }
        }
        resumeDestination?.let { place ->
            AlertDialog(
                onDismissRequest = OrganicMapsRoute::discardResume,
                title = { Text(stringResource(MapR.string.om_resume_title)) },
                text = { Text(stringResource(MapR.string.om_resume_message, place.title)) },
                confirmButton = {
                    TextButton(
                        modifier = Modifier.heightIn(min = 56.dp),
                        onClick = { resumeRequested = true },
                    ) { Text(stringResource(MapR.string.om_resume_action)) }
                },
                dismissButton = {
                    TextButton(
                        modifier = Modifier.heightIn(min = 56.dp),
                        onClick = OrganicMapsRoute::discardResume,
                    ) { Text(stringResource(MapR.string.om_resume_discard)) }
                },
            )
        }
    }
}

/**
 * Botao home / retorno do launcher: volta sempre para a home,
 * independente da pagina em que o usuario estava (singleTask mantem a
 * back stack — sem isto voltava para apps/mapa/etc.).
 */
@Composable
private fun HomeResetEffect(
    navController: NavHostController,
    homeRequests: SharedFlow<Unit>,
) {
    LaunchedEffect(navController) {
        homeRequests.collect {
            if (navController.currentDestination?.route == Routes.HOME) return@collect
            if (!navController.popBackStack(Routes.HOME, inclusive = false)) {
                navController.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
            }
        }
    }
}

private fun androidx.navigation.NavGraphBuilder.homeRoute(
    navController: androidx.navigation.NavHostController,
    isDark: Boolean,
) {
    composable(Routes.HOME) {
        // Sair/voltar da HOME e um dos gatilhos que a TS18 usa para
        // retomar AVRCP. A protecao so e ativada se a midia estiver
        // pausada e expira em janela curta (ver ADR 0010).
        LifecycleResumeEffect(Routes.HOME) {
            MediaInterruptionEvents.publish(
                MediaInterruptionEvent.Ended(MediaInterruptionKind.HOME_RETURN),
            )
            onPauseOrDispose {
                MediaInterruptionEvents.publish(
                    MediaInterruptionEvent.Started(MediaInterruptionKind.HOME_RETURN),
                )
            }
        }
        // Estabilidade de entrada: uma instancia nova por recomposicao
        // derruba o skipping da arvore da home inteira.
        val actions = remember(navController) { homeActions(navController) }
        LauncherScreen(
            darkTheme = isDark,
            actions = actions,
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
