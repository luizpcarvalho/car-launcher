package app.carlauncher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.R
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarPrimaryButton
import app.carlauncher.core.ui.components.CarSecondaryButton

/**
 * Tela minima do modo de seguranca (tarefa 2.8): aberta quando ha crashes
 * repetidos; oferece saida para o launcher original ou nova tentativa.
 */
@Composable
fun SafetyScreen(
    onOpenOriginalLauncher: () -> Unit,
    onRestartNormally: () -> Unit,
) {
    // Fundo opaco: sem ele o conteudo renderiza sobre o papel de parede.
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CarCard {
                Text(
                    text = stringResource(R.string.safety_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = stringResource(R.string.safety_message),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            CarPrimaryButton(
                onClick = onOpenOriginalLauncher,
                modifier = Modifier.padding(top = 24.dp),
            ) {
                Text(stringResource(R.string.safety_open_original))
            }
            CarSecondaryButton(
                onClick = onRestartNormally,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Text(stringResource(R.string.safety_restart))
            }
        }
    }
}
