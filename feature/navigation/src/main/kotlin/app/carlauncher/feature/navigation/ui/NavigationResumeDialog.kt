package app.carlauncher.feature.navigation.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.feature.navigation.R

/**
 * Dialogo "Retomar navegacao?" (Etapa 10, tarefa 10.10): exibido na HOME
 * quando existe snapshot de sessao valido. [onNavigate] e chamado apos
 * aceitar para abrir a tela de navegacao.
 */
@Composable
fun NavigationResumeHost(
    onNavigate: () -> Unit,
    viewModel: NavigationResumeViewModel? = null,
) {
    val resolved: NavigationResumeViewModel =
        viewModel
            ?: hiltViewModel(
                viewModelStoreOwner =
                    LocalActivity.current as? androidx.lifecycle.ViewModelStoreOwner ?: return,
            )
    val prompt by resolved.prompt.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { resolved.refresh() }

    prompt?.let {
        AlertDialog(
            onDismissRequest = resolved::discard,
            title = { Text(stringResource(R.string.nav_resume_title)) },
            text = {
                Text(stringResource(R.string.nav_resume_message, it.destinationLabel))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        resolved.resume()
                        onNavigate()
                    },
                ) {
                    Text(stringResource(R.string.nav_resume_accept))
                }
            },
            dismissButton = {
                TextButton(onClick = resolved::discard) {
                    Text(stringResource(R.string.nav_resume_decline))
                }
            },
        )
    }
}
