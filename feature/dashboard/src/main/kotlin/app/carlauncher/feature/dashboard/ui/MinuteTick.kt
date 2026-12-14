package app.carlauncher.feature.dashboard.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

/**
 * Relogio de minuto para mostradores de HH:MM: emite no instante atual e
 * depois exatamente nas viradas de minuto. O ticker de 1 s do
 * `DashboardViewModel` recompunha o card de clima inteiro 60x mais do
 * que o exibido — e arrastava a arvore junto porque ia dentro do
 * `DashboardUiState` compartilhado. Aqui o escopo fica confinado ao
 * composable que realmente mostra horario.
 */
@Composable
internal fun rememberMinuteNowMs(): Long {
    val nowMs by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            val now = System.currentTimeMillis()
            value = now
            // Dorme ate a proxima virada de minuto (+folga pequena para
            // nao acordar no minuto anterior por arredondamento).
            delay(MINUTE_MS - now % MINUTE_MS + WAKE_SLACK_MS)
        }
    }
    return nowMs
}

private const val MINUTE_MS = 60_000L
private const val WAKE_SLACK_MS = 50L
