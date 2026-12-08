package app.carlauncher.feature.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.settings.AutoStartSettings
import app.carlauncher.feature.settings.R

/** Faixas dos sliders de atraso (espelham AutoStartPreferences). */
private val DELAY_RANGE = 1f..30f
private val RETURN_DELAY_RANGE = 1f..30f

/**
 * Secao de inicio automatico (Etapa 12, tarefa 12.2): habilita abrir um
 * app escolhido apos o atraso configurado quando o dispositivo liga.
 */
@Composable
internal fun AutoStartSection(
    autoStart: AutoStartSettings,
    apps: List<LauncherApp>,
    onChange: (
        enabled: Boolean?,
        delaySeconds: Int?,
        packageName: String?,
        returnToHome: Boolean?,
        returnDelaySeconds: Int?,
    ) -> Unit,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    val selectedLabel =
        apps.firstOrNull { it.packageName == autoStart.packageName }?.label
            ?: autoStart.packageName.ifBlank { stringResource(R.string.settings_autostart_none) }

    CarCard {
        Text(
            text = stringResource(R.string.settings_autostart),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = stringResource(R.string.settings_autostart_enabled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_autostart_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Switch(
                checked = autoStart.enabled,
                onCheckedChange = { onChange(it, null, null, null, null) },
            )
        }
        if (autoStart.enabled) {
            AutoStartEnabledFields(
                autoStart = autoStart,
                selectedLabel = selectedLabel,
                onPickApp = { pickerOpen = true },
                onChange = onChange,
            )
        }
    }

    if (pickerOpen) {
        AppPickerDialog(
            apps = apps,
            onSelect = {
                onChange(null, null, it, null, null)
                pickerOpen = false
            },
            onDismiss = { pickerOpen = false },
        )
    }
}

/** Campos visiveis com o auto-start ligado: atraso, app e retorno a home. */
@Composable
private fun AutoStartEnabledFields(
    autoStart: AutoStartSettings,
    selectedLabel: String,
    onPickApp: () -> Unit,
    onChange: (
        enabled: Boolean?,
        delaySeconds: Int?,
        packageName: String?,
        returnToHome: Boolean?,
        returnDelaySeconds: Int?,
    ) -> Unit,
) {
    Text(
        text = stringResource(R.string.settings_autostart_delay, autoStart.delaySeconds),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 8.dp),
    )
    Slider(
        value = autoStart.delaySeconds.toFloat(),
        onValueChange = { onChange(null, it.toInt(), null, null, null) },
        valueRange = DELAY_RANGE,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onPickApp)
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.settings_autostart_app),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = selectedLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.settings_autostart_return_home),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = autoStart.returnToHomeEnabled,
            onCheckedChange = { onChange(null, null, null, it, null) },
        )
    }
    if (autoStart.returnToHomeEnabled) {
        Text(
            text = stringResource(R.string.settings_autostart_return_delay, autoStart.returnDelaySeconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        Slider(
            value = autoStart.returnDelaySeconds.toFloat(),
            onValueChange = { onChange(null, null, null, null, it.toInt()) },
            valueRange = RETURN_DELAY_RANGE,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AppPickerDialog(
    apps: List<LauncherApp>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_autostart_app), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            LazyColumn {
                item {
                    Text(
                        text = stringResource(R.string.settings_autostart_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect("") }
                                .padding(vertical = 12.dp),
                    )
                }
                items(apps.size) { index ->
                    val app = apps[index]
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(app.packageName) }
                                .padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_back))
            }
        },
    )
}
