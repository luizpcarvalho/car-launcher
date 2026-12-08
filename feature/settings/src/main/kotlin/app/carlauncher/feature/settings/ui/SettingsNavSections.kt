package app.carlauncher.feature.settings.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.settings.R

// Atalhos de navegacao do fim das configuracoes (arquivo separado pelo
// limite de funcoes do detekt).

/** Atalho para a tela "Mapas offline" (regioes onboard do TomTom). */
@Composable
internal fun MapsSection(onOpenMaps: () -> Unit) {
    CarCard(onClick = onOpenMaps) {
        Text(
            text = stringResource(R.string.settings_maps),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.settings_maps_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Atalho para a tela "Sobre" (Etapa 14, tarefa 14.3). */
@Composable
internal fun AboutSection(onOpenAbout: () -> Unit) {
    CarCard(onClick = onOpenAbout) {
        Text(
            text = stringResource(R.string.settings_about),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.settings_about_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
