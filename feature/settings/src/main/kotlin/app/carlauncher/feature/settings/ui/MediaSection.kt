package app.carlauncher.feature.settings.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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

/**
 * Secao Mídia: comportamento do wake da sessao Bluetooth/AVRCP
 * (ADR 0010) e da vinculacao automatica do caminho de audio
 * (ADR 0024 — kill-switch de reversao em campo).
 */
@Composable
internal fun MediaSection(
    btAutoPlay: Boolean,
    audioBindingEnabled: Boolean,
    onBtAutoPlayChange: (Boolean) -> Unit,
    onAudioBindingChange: (Boolean) -> Unit,
) {
    CarCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            MediaToggleRow(
                titleRes = R.string.settings_bt_autoplay,
                hintRes = R.string.settings_bt_autoplay_hint,
                checked = btAutoPlay,
                onCheckedChange = onBtAutoPlayChange,
            )
            MediaToggleRow(
                titleRes = R.string.settings_audio_binding,
                hintRes = R.string.settings_audio_binding_hint,
                checked = audioBindingEnabled,
                onCheckedChange = onAudioBindingChange,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun MediaToggleRow(
    @StringRes titleRes: Int,
    @StringRes hintRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
        Text(
            text = stringResource(hintRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
