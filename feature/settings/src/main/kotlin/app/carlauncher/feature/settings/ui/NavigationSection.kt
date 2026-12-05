package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.settings.NavigationSettings
import app.carlauncher.feature.settings.R

/**
 * Secao de navegacao (Etapa 10): voz de navegacao e alerta de limite
 * de velocidade.
 */
@Composable
internal fun NavigationSection(
    navigation: NavigationSettings,
    onChange: (voiceEnabled: Boolean?, speedWarning: Boolean?, voiceVolume: Int?) -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_navigation),
            style = MaterialTheme.typography.titleMedium,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_nav_voice),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Switch(
                checked = navigation.voiceEnabled,
                onCheckedChange = { onChange(it, null, null) },
            )
        }
        // Etapa 12 (12.8): volume da voz de navegacao.
        Text(
            text =
                stringResource(
                    R.string.settings_nav_voice_volume,
                    navigation.voiceVolume,
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Slider(
            value = navigation.voiceVolume.toFloat(),
            onValueChange = { onChange(null, null, it.toInt()) },
            valueRange = 10f..100f,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_nav_speed_warning),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Switch(
                checked = navigation.speedWarning,
                onCheckedChange = { onChange(null, it, null) },
            )
        }
    }
}

/**
 * Secao de busca (Etapa 9, tarefa 9.6): modo passageiro mantem o
 * teclado bloqueado mesmo com o veiculo parado — para o passageiro
 * digitar o destino enquanto o motorista dirige.
 */
@Composable
internal fun PassengerModeSection(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_search),
            style = MaterialTheme.typography.titleMedium,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = stringResource(R.string.settings_passenger_mode),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.settings_passenger_mode_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = onChange)
        }
    }
}
