package app.carlauncher.feature.map.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.map.MapPackViewModel
import app.carlauncher.feature.map.R
import app.carlauncher.feature.map.tomtom.OnboardMapManager
import com.tomtom.sdk.datamanagement.nds.region.RegionInstallState

/**
 * Tela "Mapas" (Sprint 1, task 1.1): navegador da arvore de regioes
 * onboard do TomTom SDK — drill-down por continente/pais/estado, com
 * download e remocao por regiao e "baixar/remover tudo nesta pasta".
 */
@Composable
fun MapPackScreen(
    onBack: () -> Unit,
    viewModel: MapPackViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val path = viewModel.currentPath()
    val children = viewModel.currentChildren()

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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

        Breadcrumb(path = path, onNavigate = { index ->
            // Volta para o nivel [index] inclusive.
            repeat(path.size - index) { viewModel.navigateUp() }
        })

        when {
            uiState.error != null ->
                Text(
                    text = stringResource(R.string.maps_sdk_error, uiState.error!!),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            !uiState.ready ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.maps_sdk_loading),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            children.isEmpty() ->
                Text(
                    text = stringResource(R.string.maps_empty_level),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            else -> {
                FolderActions(
                    onDownloadAll = viewModel::downloadCurrent,
                    onDeleteAll = viewModel::deleteCurrent,
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(children, key = { it.id.value }) { node ->
                        RegionRow(
                            node = node,
                            operation = uiState.operations[node.id],
                            onOpen = { viewModel.open(node) },
                            onDownload = { viewModel.download(node) },
                            onDelete = { viewModel.delete(node) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Breadcrumb(
    path: List<OnboardMapManager.RegionNode>,
    onNavigate: (Int) -> Unit,
) {
    if (path.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        path.forEachIndexed { index, node ->
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (index == path.lastIndex) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                modifier =
                    Modifier.clickable(enabled = index != path.lastIndex) {
                        onNavigate(index + 1)
                    },
            )
            if (index != path.lastIndex) {
                Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FolderActions(
    onDownloadAll: () -> Unit,
    onDeleteAll: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onDownloadAll) {
            Icon(Icons.Default.CloudDownload, contentDescription = null)
            Text(stringResource(R.string.maps_region_download_all))
        }
        TextButton(onClick = onDeleteAll) {
            Icon(Icons.Default.Delete, contentDescription = null)
            Text(stringResource(R.string.maps_region_delete_all))
        }
    }
}

@Composable
private fun RegionRow(
    node: OnboardMapManager.RegionNode,
    operation: OnboardMapManager.Operation?,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    CarCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (node.children.isNotEmpty()) {
                            Modifier.clickable(onClick = onOpen)
                        } else {
                            Modifier
                        },
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = regionSubtitle(node, operation),
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (operation?.failed == true) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
                operation?.let { op ->
                    if (op.progressPct != null) {
                        LinearProgressIndicator(
                            progress = { op.progressPct / 100f },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                }
            }
            when {
                operation != null && !operation.failed -> Unit
                node.leaf ->
                    RegionActions(
                        installed = node.installState == RegionInstallState.CompletelyInstalled,
                        onDownload = onDownload,
                        onDelete = onDelete,
                    )
                else ->
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
        }
    }
    HorizontalDivider()
}

@Composable
private fun RegionActions(
    installed: Boolean,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (installed) {
            TextButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = null)
                Text(stringResource(R.string.maps_region_delete))
            }
        } else {
            TextButton(onClick = onDownload) {
                Icon(Icons.Default.CloudDownload, contentDescription = null)
                Text(stringResource(R.string.maps_region_download))
            }
        }
    }
}

@Composable
private fun regionSubtitle(
    node: OnboardMapManager.RegionNode,
    operation: OnboardMapManager.Operation?,
): String =
    when {
        operation?.failed == true -> stringResource(R.string.maps_operation_failed)
        operation != null &&
            operation.downloading &&
            operation.progressPct != null ->
            stringResource(R.string.maps_downloading, operation.progressPct)
        operation != null && !operation.downloading ->
            stringResource(R.string.maps_removing)
        else ->
            buildString {
                append(
                    stringResource(
                        when (node.installState) {
                            RegionInstallState.CompletelyInstalled ->
                                R.string.maps_state_installed
                            RegionInstallState.PartiallyInstalled ->
                                R.string.maps_state_partial
                            RegionInstallState.Inconsistent ->
                                R.string.maps_state_inconsistent
                            else -> R.string.maps_state_not_installed
                        },
                    ),
                )
                node.sizeLabel?.let { append(" · $it") }
            }
    }
