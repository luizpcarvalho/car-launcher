@file:Suppress("TooManyFunctions") // secoes de personalizacao agrupadas por tema

package app.carlauncher.feature.settings.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.data.prefs.IconSize
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.settings.PersonalizationSettings
import app.carlauncher.feature.settings.R
import app.carlauncher.feature.settings.SettingsViewModel
import app.carlauncher.feature.settings.onBackupExport
import app.carlauncher.feature.settings.onBackupImport
import android.graphics.Color as AndroidColor

/** Paletas predefinidas de cor de destaque (ARGB). */
private val ACCENT_PALETTES =
    listOf(
        0xFF1565C0.toInt(), // azul
        0xFF2E7D32.toInt(), // verde
        0xFFC62828.toInt(), // vermelho
        0xFF6A1B9A.toInt(), // roxo
        0xFFEF6C00.toInt(), // laranja
        0xFF00838F.toInt(), // ciano
        0xFFAD1457.toInt(), // pink
        0xFF5D4037.toInt(), // marrom
        0xFF455A64.toInt(), // cinza azulado
        0xFFAFB42B.toInt(), // lima
    )

/**
 * Cor de destaque (Etapa 13, 13.1): paletas predefinidas + cor livre
 * (matiz/saturacao/ luminosidade). O contraste AA e garantido pelo tema.
 */
@Composable
internal fun AccentColorSection(
    accentArgb: Int?,
    onSelect: (Int?) -> Unit,
) {
    var freeOpen by remember { mutableStateOf(false) }
    CarCard {
        Text(
            text = stringResource(R.string.settings_accent_color),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // "Padrao" = null
            ColorSwatch(
                color = MaterialTheme.colorScheme.primary,
                selected = accentArgb == null,
                onClick = { onSelect(null) },
                modifier = Modifier.weight(1f),
            )
            ACCENT_PALETTES.take(4).forEach { argb ->
                ColorSwatch(
                    color = Color(argb),
                    selected = accentArgb == argb,
                    onClick = { onSelect(argb) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ACCENT_PALETTES.drop(4).forEach { argb ->
                ColorSwatch(
                    color = Color(argb),
                    selected = accentArgb == argb,
                    onClick = { onSelect(argb) },
                    modifier = Modifier.weight(1f),
                )
            }
            ColorSwatch(
                color = Color(0xFF757575),
                selected = accentArgb != null && accentArgb !in ACCENT_PALETTES,
                onClick = { freeOpen = true },
                modifier = Modifier.weight(1f),
                showPlus = true,
            )
        }
    }
    if (freeOpen) {
        FreeColorDialog(
            initial = accentArgb,
            onConfirm = {
                onSelect(it)
                freeOpen = false
            },
            onDismiss = { freeOpen = false },
        )
    }
}

@Composable
private fun ColorSwatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showPlus: Boolean = false,
) {
    Box(
        modifier =
            modifier
                .size(48.dp)
                .background(color, MaterialTheme.shapes.medium)
                .then(
                    if (selected) {
                        Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.medium)
                    } else {
                        Modifier
                    },
                ).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (showPlus) {
            Text("+", color = Color.White, style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** Cor livre: sliders de matiz/saturacao/luminosidade HSL. */
@Composable
private fun FreeColorDialog(
    initial: Int?,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val hsl =
        remember(initial) {
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(initial ?: 0xFF1565C0.toInt(), hsv)
            floatArrayOf(hsv[0] * 360f, hsv[1] * 100f, hsv[2] * 100f)
        }
    var hue by remember { mutableFloatStateOf(hsl[0]) }
    var sat by remember { mutableFloatStateOf(hsl[1]) }
    var lum by remember { mutableFloatStateOf(hsl[2]) }
    val preview =
        Color(
            AndroidColor.HSVToColor(
                floatArrayOf(hue, sat / 100f, lum / 100f),
            ),
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_accent_custom), color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .size(48.dp)
                            .background(preview),
                )
                HslSlider(stringResource(R.string.settings_hue), hue, 0f..360f) { hue = it }
                HslSlider(stringResource(R.string.settings_saturation), sat, 0f..100f) { sat = it }
                HslSlider(stringResource(R.string.settings_lightness), lum, 0f..100f) { lum = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(preview.toArgb()) }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_back))
            }
        },
    )
}

@Composable
private fun HslSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Text(
        text = "$label: ${value.toInt()}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Slider(value = value, onValueChange = onChange, valueRange = range)
}

/** Escala da fonte global (13.4). */
@Composable
internal fun FontScaleSection(
    fontScale: Float,
    onChange: (Float) -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_font_scale, (fontScale * 100).toInt()),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Slider(
            value = fontScale,
            onValueChange = onChange,
            valueRange = 0.85f..1.3f,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

/** Tamanho dos icones da grade (13.4). */
@Composable
internal fun IconSizeSection(
    iconSize: IconSize,
    onSelect: (IconSize) -> Unit,
) {
    CarCard {
        Text(
            text = stringResource(R.string.settings_icon_size),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconSize.entries.forEach { size ->
                val selected = size == iconSize
                OutlinedButton(
                    onClick = { onSelect(size) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(
                            when (size) {
                                IconSize.SMALL -> R.string.icon_size_small
                                IconSize.NORMAL -> R.string.icon_size_normal
                                IconSize.LARGE -> R.string.icon_size_large
                            },
                        ),
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    )
                }
            }
        }
    }
}

/** Papel de parede: escolher imagem, ajustar dim, remover (13.2). */
@Composable
internal fun WallpaperSection(
    personalization: PersonalizationSettings,
    onPick: (String?) -> Unit,
    onDim: (Float) -> Unit,
    onRemove: () -> Unit,
) {
    // Picker proprio via MediaStore: a TS18 nao tem DocumentsUI e o
    // OpenDocument SAF derrubava o app (ActivityNotFoundException).
    val context = LocalContext.current
    var showPicker by remember { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                showPicker = true
            } else {
                Toast
                    .makeText(
                        context,
                        R.string.settings_wallpaper_permission_denied,
                        Toast.LENGTH_LONG,
                    ).show()
            }
        }
    CarCard {
        Text(
            text = stringResource(R.string.settings_wallpaper),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    if (hasStorageImagesPermission(context)) {
                        showPicker = true
                    } else {
                        permissionLauncher.launch(storageImagesPermission())
                    }
                },
            ) {
                Text(stringResource(R.string.settings_wallpaper_pick))
            }
            if (personalization.hasWallpaper) {
                TextButton(onClick = onRemove) {
                    Text(stringResource(R.string.settings_wallpaper_remove))
                }
            }
        }
        if (personalization.hasWallpaper) {
            Text(
                text =
                    stringResource(
                        R.string.settings_wallpaper_dim,
                        (personalization.wallpaperDim * 100).toInt(),
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp),
            )
            Slider(
                value = personalization.wallpaperDim,
                onValueChange = onDim,
                valueRange = 0f..0.8f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (showPicker) {
        WallpaperPickerDialog(
            onDismiss = { showPicker = false },
            onPick = { uri ->
                showPicker = false
                onPick(uri.toString())
            },
        )
    }
}

/** Backup/restauracao das configuracoes em JSON (13.6). */
@Composable
internal fun BackupSection(viewModel: SettingsViewModel) {
    val exportPicker =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json"),
        ) { uri -> uri?.let { viewModel.onBackupExport(it) } }
    val importPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            viewModel.onBackupImport(uri?.toString())
        }
    val context = LocalContext.current
    CarCard {
        Text(
            text = stringResource(R.string.settings_backup),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.settings_backup_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { exportPicker.launchSaf("car-launcher-backup.json", context) }) {
                Text(stringResource(R.string.settings_backup_export))
            }
            OutlinedButton(
                onClick = {
                    importPicker.launchSaf(arrayOf("application/json", "*/*"), context)
                },
            ) {
                Text(stringResource(R.string.settings_backup_import))
            }
        }
    }
}
