package app.carlauncher.feature.map.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.core.ui.components.CarPrimaryButton
import app.carlauncher.feature.map.MapPackViewModel
import app.carlauncher.feature.map.R

/**
 * Tela "Mapas" (Etapa 7, tarefa 7.1c): estado do pacote offline,
 * progresso de verificacao e importacao via seletor de pasta SAF.
 */
@Composable
fun MapPackScreen(
    onBack: () -> Unit,
    viewModel: MapPackViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val treePicker =
        rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocumentTree(),
        ) { uri -> viewModel.onTreePicked(uri) }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CarIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.map_back),
                )
            }
            Text(
                text = stringResource(R.string.maps_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        }

        PackStatusCard(uiState.packState)

        if (uiState.copying) {
            CircularProgressIndicator(progress = { uiState.copyProgress })
            Text(
                text =
                    stringResource(
                        R.string.maps_copying,
                        (uiState.copyProgress * 100).toInt(),
                    ),
                style = MaterialTheme.typography.bodyLarge,
            )
        }

        uiState.error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }

        CarPrimaryButton(onClick = { treePicker.launch(null) }) {
            Icon(imageVector = Icons.Default.CloudDownload, contentDescription = null)
            Text(
                text = stringResource(R.string.maps_import),
                modifier = Modifier.padding(start = 8.dp),
            )
        }

        if (uiState.packState is MapPackState.Corrupt ||
            uiState.packState is MapPackState.Missing
        ) {
            Text(
                text = stringResource(R.string.maps_import_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PackStatusCard(packState: MapPackState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.maps_status_label),
            style = MaterialTheme.typography.titleMedium,
        )
        when (packState) {
            MapPackState.Missing -> {
                Text(
                    text = stringResource(R.string.maps_status_missing),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            is MapPackState.Importing -> {
                CircularProgressIndicator(progress = { packState.progress })
                Text(
                    text =
                        stringResource(
                            R.string.maps_importing,
                            (packState.progress * 100).toInt(),
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            is MapPackState.Verifying -> {
                CircularProgressIndicator(progress = { packState.progress })
                Text(
                    text =
                        stringResource(
                            R.string.maps_verifying,
                            (packState.progress * 100).toInt(),
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            is MapPackState.Ready -> {
                val manifest = packState.manifest
                Text(
                    text = stringResource(R.string.maps_status_ready),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text =
                        stringResource(
                            R.string.maps_manifest_info,
                            manifest.regionName,
                            manifest.osmExtractDate,
                            manifest.files.size,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is MapPackState.Corrupt -> {
                Text(
                    text = stringResource(R.string.maps_corrupt, packState.reason),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
