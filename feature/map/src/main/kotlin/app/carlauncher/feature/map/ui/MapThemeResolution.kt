package app.carlauncher.feature.map.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.carlauncher.core.data.prefs.MapThemeStore.mode
import app.carlauncher.core.data.prefs.MapThemeStore.timeOfDayTheme
import app.carlauncher.core.model.MapThemeMode
import app.carlauncher.core.ui.time.rememberTimeOfDay

/**
 * Tema efetivo do mapa Organic Maps (mini-mapa e tela cheia): com
 * "Tema do mapa por horario" ligado, claro em manha/tarde e escuro em
 * noite/madrugada; desligado, segue o modo configurado em
 * Configuracoes (AUTO = tema efetivo do app).
 */
@Composable
fun rememberOmMapDark(appDarkTheme: Boolean): Boolean {
    val context = LocalContext.current
    val mode by remember(context) { context.mode }.collectAsState(initial = MapThemeMode.AUTO)
    val byTime by remember(context) { context.timeOfDayTheme }.collectAsState(initial = false)
    val timeOfDay by rememberTimeOfDay()
    return when {
        byTime -> !timeOfDay.isDaylight
        else ->
            when (mode) {
                MapThemeMode.AUTO -> appDarkTheme
                MapThemeMode.LIGHT -> false
                MapThemeMode.DARK -> true
            }
    }
}
