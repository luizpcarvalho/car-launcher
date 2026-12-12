package app.carlauncher.feature.settings

import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.data.prefs.IconSize
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Acoes da personalizacao (Etapa 13): destaque, fonte, tamanho de
 * icones, unidades, papel de parede, pacote de icones e backup JSON.
 * Extensoes para manter [SettingsViewModel] dentro do detekt.
 */
fun SettingsViewModel.onAccentColorChange(argb: Int?) {
    viewModelScope.launch { prefs.appearance.setAccentArgb(argb) }
}

fun SettingsViewModel.onFontScaleChange(value: Float) {
    viewModelScope.launch { prefs.appearance.setFontScale(value) }
}

fun SettingsViewModel.onIconSizeChange(size: IconSize) {
    viewModelScope.launch { prefs.appearance.setIconSize(size) }
}

fun SettingsViewModel.onWallpaperDimChange(dim: Float) {
    viewModelScope.launch { prefs.wallpaper.setDim(dim) }
}

/** `uri` e a string `content://` do seletor SAF de imagens. */
fun SettingsViewModel.onWallpaperPicked(uriString: String?) {
    if (uriString == null) return
    viewModelScope.launch {
        val ok = wallpaperStore.import(Uri.parse(uriString))
        Timber.i("Wallpaper import: uri=%s ok=%s", uriString, ok)
        hasWallpaper.value = ok
        if (!ok) {
            // Sem feedback o picker "nao faz nada" na unidade (bug ja
            // reportado): o usuario precisa saber que a imagem falhou.
            Toast
                .makeText(
                    context,
                    R.string.settings_wallpaper_import_error,
                    Toast.LENGTH_LONG,
                ).show()
        }
    }
}

fun SettingsViewModel.onWallpaperRemoved() {
    viewModelScope.launch {
        wallpaperStore.clear()
        hasWallpaper.value = false
    }
}

/** Exporta o backup JSON para a [uri] SAF (CreateDocument). */
fun SettingsViewModel.onBackupExport(uri: Uri) {
    viewModelScope.launch {
        runCatching {
            val json = settingsBackup.exportJson()
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: error("sem acesso para gravar")
        }.onSuccess {
            Toast.makeText(context, R.string.settings_backup_export_success, Toast.LENGTH_SHORT).show()
        }.onFailure {
            Timber.w(it, "Falha ao exportar backup")
            Toast.makeText(context, R.string.settings_backup_error, Toast.LENGTH_LONG).show()
        }
    }
}

/** Importa o backup JSON da [uriString] SAF (OpenDocument). */
fun SettingsViewModel.onBackupImport(uriString: String?) {
    if (uriString == null) return
    viewModelScope.launch {
        runCatching {
            val text =
                context.contentResolver
                    .openInputStream(Uri.parse(uriString))
                    ?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: error("sem leitura")
            settingsBackup.importJson(text)
        }.onSuccess {
            Toast.makeText(context, R.string.settings_backup_import_success, Toast.LENGTH_SHORT).show()
        }.onFailure {
            Timber.w(it, "Falha ao importar backup")
            Toast.makeText(context, R.string.settings_backup_error, Toast.LENGTH_LONG).show()
        }
    }
}
