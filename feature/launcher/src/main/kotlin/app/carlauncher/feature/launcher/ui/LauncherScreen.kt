package app.carlauncher.feature.launcher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.feature.dashboard.ui.DashboardCardsActions
import app.carlauncher.feature.dashboard.ui.DashboardHomeSection

/**
 * Tela HOME do launcher (layout Android Auto, pos-teste no emulador):
 * cards do dashboard (mini-mapa ~3/4 + pilha de midia/demais) ocupam
 * toda a area util; a barra de status fica ancorada na base, abaixo de
 * todos os cards.
 *
 * O card de apps abre a gaveta de apps do proprio launcher
 * ([AppsScreen] via [LauncherActions.onOpenApps]).
 */
@Composable
fun LauncherScreen(
    darkTheme: Boolean,
    actions: LauncherActions,
) {
    LaunchedEffect(Unit) { StartupTimer.mark("home_ready") }
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            DashboardHomeSection(
                darkTheme = darkTheme,
                modifier = Modifier.fillMaxSize(),
                actions =
                    DashboardCardsActions(
                        onOpenPlayer = actions.onOpenPlayer,
                        onOpenMap = actions.onOpenMap,
                        onOpenNavigate = actions.onOpenNavigate,
                        onOpenAppsDrawer = actions.onOpenApps,
                    ),
            )
        }
        StatusBar(
            onOpenSettings = actions.onOpenSettings,
            onOpenMap = actions.onOpenMap,
        )
    }
}
