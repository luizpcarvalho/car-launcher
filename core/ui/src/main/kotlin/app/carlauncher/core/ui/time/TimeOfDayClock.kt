package app.carlauncher.core.ui.time

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import app.carlauncher.core.common.time.TimeOfDay
import kotlinx.coroutines.delay
import java.time.ZoneId

private const val MILLIS_PER_MINUTE = 60_000L

/**
 * [TimeOfDay] corrente, recalculado a cada virada de minuto — usado pelo
 * tema automatico do mapa para trocar claro/escuro sem reiniciar o app.
 */
@Composable
fun rememberTimeOfDay(zone: ZoneId = ZoneId.systemDefault()): State<TimeOfDay> =
    produceState(initialValue = TimeOfDay.of(System.currentTimeMillis(), zone), zone) {
        while (true) {
            val now = System.currentTimeMillis()
            val nextMinute = (now / MILLIS_PER_MINUTE + 1) * MILLIS_PER_MINUTE
            delay(nextMinute - now)
            value = TimeOfDay.of(System.currentTimeMillis(), zone)
        }
    }
