package app.carlauncher.feature.map.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.carlauncher.core.common.geo.SunCalc
import app.carlauncher.core.data.location.LastLocationReader
import app.carlauncher.core.data.prefs.MapThemeStore.mode
import app.carlauncher.core.model.MapThemeMode
import kotlinx.coroutines.delay

private const val MINUTE_MS = 60_000L

/**
 * Tema efetivo do mapa Organic Maps (mini-mapa e tela cheia):
 * [MapThemeMode.TIME_OF_DAY] resolve claro/escuro pelo nascer/por do
 * sol reais ([SunCalc] offline, algoritmo NOAA) na ultima posicao
 * conhecida — o mesmo insumo do tema automatico do app, entao mapa e
 * launcher escurecem juntos. Sem fix algum, cai no tema efetivo do
 * app. Os demais modos seguem a configuracao (AUTO = tema do app).
 *
 * O booleano so muda de valor nas viradas nascer/por — recomposicao
 * acontece na transicao, nao a cada minuto.
 */
@Composable
fun rememberOmMapDark(appDarkTheme: Boolean): Boolean {
    val context = LocalContext.current
    val mode by remember(context) { context.mode }.collectAsState(initial = MapThemeMode.AUTO)
    val fix by remember(context) { with(LastLocationReader) { context.lastFix } }
        .collectAsState(initial = null)
    val sunDark by produceState<Boolean?>(initialValue = null, mode, fix) {
        if (mode != MapThemeMode.TIME_OF_DAY) return@produceState
        val current = fix ?: return@produceState
        while (true) {
            value = !SunCalc.isDaylight(current.lat, current.lon, System.currentTimeMillis())
            val now = System.currentTimeMillis()
            val nextMinute = (now / MINUTE_MS + 1) * MINUTE_MS
            delay(nextMinute - now)
        }
    }
    return when (mode) {
        MapThemeMode.TIME_OF_DAY -> sunDark ?: appDarkTheme
        MapThemeMode.AUTO -> appDarkTheme
        MapThemeMode.LIGHT -> false
        MapThemeMode.DARK -> true
    }
}
