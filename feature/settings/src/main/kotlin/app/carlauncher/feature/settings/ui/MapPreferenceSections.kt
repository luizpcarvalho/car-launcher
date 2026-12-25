package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.settings.R

@Composable
internal fun RoutingOptionsSection(
    avoidTolls: Boolean,
    avoidUnpaved: Boolean,
    onChange: (Boolean?, Boolean?) -> Unit,
) {
    CarCard {
        Text(stringResource(R.string.settings_routing), style = MaterialTheme.typography.titleMedium)
        RoutingSwitch(R.string.settings_avoid_tolls, avoidTolls) { onChange(it, null) }
        RoutingSwitch(R.string.settings_avoid_unpaved, avoidUnpaved) { onChange(null, it) }
    }
}

/** Auto-recentralizar no puck apos ~10 s sem mexer no mapa descentralizado (ADR 0021). */
@Composable
internal fun MapAutoRecenterSection(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    CarCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_map_auto_recenter),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Switch(checked = enabled, onCheckedChange = onToggle)
        }
        Text(
            text = stringResource(R.string.settings_map_auto_recenter_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun RoutingSwitch(
    label: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(label), modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
