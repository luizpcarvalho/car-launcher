package app.carlauncher.feature.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.feature.dashboard.ui.DashboardCardsActions
import app.carlauncher.feature.dashboard.ui.DashboardHomeSection
import app.carlauncher.feature.launcher.LauncherViewModel

/**
 * Tela HOME do launcher (layout Android Auto, pos-teste no emulador):
 * barra de status e cards do dashboard (mini-mapa ~3/4 + pilha de
 * midia/demais). O botao de apps virou um card ao lado do relogio —
 * a barra inferior foi removida por ocupar espaco demais.
 *
 * O botao voltar fecha a pagina de apps; na home ele NAO sai do launcher
 * (tarefa 2.7). Na pagina de apps a barra inferior serve de "voltar".
 */
@Composable
fun LauncherScreen(
    darkTheme: Boolean,
    actions: LauncherActions,
    viewModel: LauncherViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showApps by remember { mutableStateOf(false) }

    BackHandler { showApps = false }

    Column(modifier = Modifier.fillMaxSize()) {
        StatusBar(
            onOpenSettings = actions.onOpenSettings,
            onOpenMap = actions.onOpenMap,
            onOpenSearch = actions.onOpenSearch,
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (showApps) {
                AppsPage(
                    state = state,
                    viewModel = viewModel,
                    context = context,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                DashboardHomeSection(
                    darkTheme = darkTheme,
                    // Edge-to-edge: sem o padding os cards (e o card de
                    // rota rapida) ficam sob a barra de navegacao.
                    modifier = Modifier.navigationBarsPadding(),
                    actions =
                        DashboardCardsActions(
                            onOpenPlayer = actions.onOpenPlayer,
                            onOpenMap = actions.onOpenMap,
                            onOpenNavigate = actions.onOpenNavigate,
                            onToggleApps = { showApps = !showApps },
                        ),
                )
            }
        }
        // Na pagina de apps a barra inferior funciona como "voltar".
        if (showApps) {
            AppsButton(
                expanded = true,
                onToggle = { showApps = false },
            )
        }
    }
}
