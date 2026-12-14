package app.carlauncher.feature.settings.ui

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.model.WakerProbeVariant
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.settings.R

/** Secao Mídia: comportamento do wake da sessao Bluetooth/AVRCP (ADR 0010). */
@Suppress("LongParameterList")
@Composable
internal fun MediaSection(
    btAutoPlay: Boolean,
    onBtAutoPlayChange: (Boolean) -> Unit,
    wakerProbeVariant: WakerProbeVariant,
    onWakerProbeVariantChange: (WakerProbeVariant) -> Unit,
    swcProxyEnabled: Boolean,
    onSwcProxyChange: (Boolean) -> Unit,
) {
    CarCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_bt_autoplay),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Switch(checked = btAutoPlay, onCheckedChange = onBtAutoPlayChange)
        }
        Text(
            text = stringResource(R.string.settings_bt_autoplay_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.settings_swc_proxy),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Switch(checked = swcProxyEnabled, onCheckedChange = onSwcProxyChange)
        }
        Text(
            text = stringResource(R.string.settings_swc_proxy_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        val context = LocalContext.current
        val debuggable =
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) {
            WakerProbeVariantPicker(
                current = wakerProbeVariant,
                onSelect = onWakerProbeVariantChange,
            )
        }
    }
}

/** Seletor da variante de probe — experimento de campo, so em debug. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WakerProbeVariantPicker(
    current: WakerProbeVariant,
    onSelect: (WakerProbeVariant) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(
            text = stringResource(R.string.settings_waker_probe_variant),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.padding(top = 8.dp),
        ) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(wakerVariantLabelRes(current)))
            }
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                WakerProbeVariant.entries.forEach { variant ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(wakerVariantLabelRes(variant)),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            onSelect(variant)
                            expanded = false
                        },
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.settings_waker_probe_variant_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private fun wakerVariantLabelRes(variant: WakerProbeVariant): Int =
    when (variant) {
        WakerProbeVariant.PLAY_PAUSE_FIXED -> R.string.waker_variant_play_pause_fixed
        WakerProbeVariant.SEEK_ONLY -> R.string.waker_variant_seek_only
        WakerProbeVariant.PLAY_PAUSE_INSTANT -> R.string.waker_variant_play_pause_instant
        WakerProbeVariant.PLAY_THEN_PAUSE_ON_PLAYING -> R.string.waker_variant_play_then_pause_on_playing
        WakerProbeVariant.PLAY_ONCE_PER_BOOT -> R.string.waker_variant_play_once_per_boot
    }
