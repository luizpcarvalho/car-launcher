package app.carlauncher.feature.navigation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Hospedeiro invisivel montado no `AppNavHost`: consome pedidos de
 * navegacao vindos dos mapas ("Iniciar" do card de rota) e inicia a
 * sessao turn-by-turn sem trocar de tela.
 */
@Composable
fun NavigationAutoStartHost(viewModel: NavigationAutoStartViewModel = hiltViewModel()) {
    val request by viewModel.request.collectAsStateWithLifecycle()
    LaunchedEffect(request) {
        val geometry = request ?: return@LaunchedEffect
        if (geometry.size >= 2) {
            viewModel.start(geometry)
        }
        viewModel.consume()
    }
}
