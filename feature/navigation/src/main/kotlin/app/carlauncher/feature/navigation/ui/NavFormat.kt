package app.carlauncher.feature.navigation.ui

import java.util.Locale
import kotlin.math.roundToInt

/** Formatacao de distancias/tempos da tela de navegacao (Etapa 10). */
internal fun formatDistance(meters: Double): String =
    if (meters < 1000) {
        String.format(Locale.US, "%.0f m", meters)
    } else {
        String.format(Locale.US, "%.1f km", meters / 1000)
    }

internal fun formatArrivalTime(secondsRemaining: Double): String {
    val arrival = java.time.Instant.ofEpochMilli(System.currentTimeMillis() + (secondsRemaining * 1000).toLong())
    return java.time.format.DateTimeFormatter
        .ofPattern("HH:mm")
        .withLocale(Locale.forLanguageTag("pt-BR"))
        .format(arrival.atZone(java.time.ZoneId.systemDefault()))
}

internal fun formatDuration(seconds: Double): String {
    val totalMinutes = (seconds / 60).roundToInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        String.format(Locale.US, "%dh%02d", hours, minutes)
    } else {
        String.format(Locale.US, "%d min", minutes)
    }
}
