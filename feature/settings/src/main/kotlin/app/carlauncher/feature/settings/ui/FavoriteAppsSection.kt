package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.settings.FavoriteAppItem
import app.carlauncher.feature.settings.R

@Composable
internal fun FavoriteAppsSection(
    apps: List<FavoriteAppItem>,
    onMove: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit,
) {
    CarCard {
        Text(stringResource(R.string.settings_favorites), style = MaterialTheme.typography.titleMedium)
        apps.forEachIndexed { index, app ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(app.label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                CarIconButton(onClick = { onMove(app.appKey, true) }, enabled = index > 0) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.favorite_move_up))
                }
                CarIconButton(onClick = { onMove(app.appKey, false) }, enabled = index < apps.lastIndex) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.favorite_move_down),
                    )
                }
                CarIconButton(onClick = { onRemove(app.appKey) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.favorite_remove))
                }
            }
        }
    }
}
