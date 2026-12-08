package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.feature.settings.HiddenAppItem
import app.carlauncher.feature.settings.R

/** Itens da lista de apps ocultos (secao final de Configuracoes). */
fun LazyListScope.hiddenAppsSection(
    hiddenApps: List<HiddenAppItem>,
    onUnhide: (String) -> Unit,
) {
    item {
        Text(
            text = stringResource(R.string.settings_hidden_apps),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    if (hiddenApps.isEmpty()) {
        item {
            Text(
                text = stringResource(R.string.settings_no_hidden_apps),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    } else {
        items(hiddenApps, key = { it.appKey }) { item ->
            HiddenAppRow(item = item, onUnhide = { onUnhide(item.appKey) })
        }
    }
}

@Composable
private fun HiddenAppRow(
    item: HiddenAppItem,
    onUnhide: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = item.label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        OutlinedButton(onClick = onUnhide) {
            Text(stringResource(R.string.settings_unhide))
        }
    }
}
