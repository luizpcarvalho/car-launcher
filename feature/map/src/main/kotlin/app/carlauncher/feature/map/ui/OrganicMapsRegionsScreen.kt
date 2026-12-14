package app.carlauncher.feature.map.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.map.R
import app.carlauncher.feature.map.organicmaps.OrganicMapsRegions
import app.carlauncher.feature.map.organicmaps.OrganicMapsRegions.RegionItem
import app.carlauncher.feature.map.organicmaps.OrganicMapsRegions.RegionStatus
import app.carlauncher.feature.map.organicmaps.OrganicMapsRuntime
import app.organicmaps.sdk.downloader.CountryItem

/**
 * Gerenciador de regioes offline do Organic Maps: navega a arvore do
 * catalogo (pais -> regioes), baixa/atualiza/exclui pelo
 * [OrganicMapsRegions]. Entrada pela tela cheia do mapa.
 */
@Composable
fun OrganicMapsRegionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        OrganicMapsRuntime.initialize(context)
        OrganicMapsRegions.attach(context)
        // attach e idempotente: garante dados frescos a cada abertura.
        OrganicMapsRegions.refresh()
    }

    // Lease de GPS apenas com a tela visivel: alimenta a secao "perto
    // de voce" e a ordenacao por proximidade sem deixar o GNSS ligado
    // pelo resto do processo (antes era lease permanente no attach).
    DisposableEffect(Unit) {
        OrganicMapsRuntime.acquireLocation(context)
        onDispose { OrganicMapsRuntime.releaseLocation() }
    }

    val items by OrganicMapsRegions.items.collectAsState()
    val path by OrganicMapsRegions.path.collectAsState()
    val dataVersion by OrganicMapsRegions.dataVersion.collectAsState()
    val updatableCount = items.count { it.status == RegionStatus.UPDATABLE }

    // Voltar primeiro sobe um nivel da arvore; no primeiro nivel sai.
    BackHandler {
        if (!OrganicMapsRegions.up()) onBack()
    }

    // Fundo opaco: sem ele o texto renderiza sobre o papel de parede e
    // as cores onSurface/onSurfaceVariant perdem contraste no tema claro.
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                CarIconButton(onClick = { if (!OrganicMapsRegions.up()) onBack() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.om_map_back),
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        text = stringResource(R.string.om_regions_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    path.lastOrNull()?.let { node ->
                        Text(
                            text = node.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider()
            if (dataVersion != null || updatableCount > 0) {
                RegionSummaryBar(
                    dataVersion = dataVersion,
                    updatableCount = updatableCount,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (items.isEmpty()) {
                Text(
                    text = stringResource(R.string.om_regions_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                RegionList(items = items)
            }
        }
    }
}

/** Versao dos dados de mapa + atalho para atualizar todo o catalogo. */
@Composable
private fun RegionSummaryBar(
    dataVersion: String?,
    updatableCount: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                dataVersion?.let {
                    Text(
                        text = stringResource(R.string.om_regions_data_version, it),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (updatableCount > 0) {
                    Text(
                        text = stringResource(R.string.om_regions_updates_available, updatableCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (updatableCount > 0) {
                TextButton(onClick = { OrganicMapsRegions.updateAll() }) {
                    Text(stringResource(R.string.om_regions_update_all))
                }
            }
        }
    }
}

@Composable
private fun RegionList(items: List<RegionItem>) {
    val context = LocalContext.current
    // Secoes por categoria nativa (perto de voce / baixadas / disponiveis).
    val grouped = remember(items) { items.groupBy { it.category } }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        grouped.forEach { (category, group) ->
            item(key = "header-$category") {
                Text(
                    text = categoryLabel(category),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(group, key = { it.id }) { item ->
                RegionRow(
                    item = item,
                    sizeLabel =
                        if (item.sizeBytes > 0) {
                            Formatter.formatShortFileSize(context, item.sizeBytes)
                        } else {
                            null
                        },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun categoryLabel(category: Int): String =
    when (category) {
        CountryItem.CATEGORY_NEAR_ME -> stringResource(R.string.om_regions_near_me)
        CountryItem.CATEGORY_DOWNLOADED -> stringResource(R.string.om_regions_downloaded)
        else -> stringResource(R.string.om_regions_available)
    }

@Composable
private fun RegionRow(
    item: RegionItem,
    sizeLabel: String?,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (item.expandable) Modifier.clickable { OrganicMapsRegions.open(item) } else Modifier)
                .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle =
                    listOfNotNull(
                        item.parentName.takeIf { it.isNotEmpty() },
                        sizeLabel,
                        item.description.takeIf { it.isNotEmpty() },
                    ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            RegionAction(item)
            if (item.expandable) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 4.dp).size(20.dp),
                )
            }
        }
        if (item.status == RegionStatus.DOWNLOADING) {
            LinearProgressIndicator(
                progress = { item.progressPct / 100f },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Text(
                text =
                    if (item.progressPct > 0) {
                        stringResource(R.string.om_regions_downloading, item.progressPct)
                    } else {
                        stringResource(R.string.om_regions_queued)
                    },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (item.status == RegionStatus.FAILED) {
            Text(
                text = stringResource(R.string.om_regions_failed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun RegionAction(item: RegionItem) {
    when (item.status) {
        RegionStatus.AVAILABLE ->
            TextButton(onClick = { OrganicMapsRegions.enqueue(item) }) {
                Text(stringResource(R.string.om_regions_download))
            }
        RegionStatus.DOWNLOADING ->
            TextButton(onClick = { OrganicMapsRegions.cancel(item) }) {
                Text(stringResource(R.string.om_regions_cancel))
            }
        RegionStatus.DOWNLOADED ->
            TextButton(onClick = { OrganicMapsRegions.delete(item) }) {
                Text(stringResource(R.string.om_regions_delete))
            }
        RegionStatus.UPDATABLE ->
            TextButton(onClick = { OrganicMapsRegions.enqueue(item) }) {
                Text(stringResource(R.string.om_regions_update))
            }
        RegionStatus.FAILED ->
            TextButton(onClick = { OrganicMapsRegions.enqueue(item) }) {
                Text(stringResource(R.string.om_regions_retry))
            }
    }
}
