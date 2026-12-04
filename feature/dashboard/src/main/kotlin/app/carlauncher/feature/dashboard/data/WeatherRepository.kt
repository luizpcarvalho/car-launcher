package app.carlauncher.feature.dashboard.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import app.carlauncher.core.data.prefs.WeatherCache
import app.carlauncher.core.data.prefs.WeatherSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

private const val REFRESH_INTERVAL_MS = 30 * 60_000L
private const val CONNECT_TIMEOUT_MS = 8_000
private const val READ_TIMEOUT_MS = 8_000

/**
 * Clima via Open-Meteo (Etapa 5, tarefa 5.7 — somente variante `online`).
 * A variante `offline` nao declara INTERNET: [available] fica false e o
 * card nem chega a ser consultado. Nunca bloqueia a UI: timeout curto,
 * erro vira log e o ultimo cache continua valendo.
 */
@Singleton
class WeatherRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val cache: WeatherCache,
    ) {
        private val _snapshot = MutableStateFlow<WeatherSnapshot?>(null)
        val snapshot: StateFlow<WeatherSnapshot?> = _snapshot.asStateFlow()

        /** true somente se o app tiver permissao INTERNET (variante online). */
        val available: Boolean
            get() =
                ContextCompat.checkSelfPermission(context, Manifest.permission.INTERNET) ==
                    PackageManager.PERMISSION_GRANTED

        private var lastFetchAtMs = 0L

        /** Devolve o cache imediatamente; busca se estiver velho (>30 min). */
        suspend fun refreshIfStale(
            lat: Double,
            lon: Double,
        ) {
            val cached = cache.last()
            _snapshot.value = cached
            val now = System.currentTimeMillis()
            val stale = cached == null || now - cached.updatedAtMs >= REFRESH_INTERVAL_MS
            val fetchDue = now - lastFetchAtMs >= REFRESH_INTERVAL_MS
            if (!available || !stale || !fetchDue) return
            lastFetchAtMs = now
            fetch(lat, lon)?.let { fresh ->
                cache.save(fresh)
                _snapshot.value = fresh
            }
        }

        private suspend fun fetch(
            lat: Double,
            lon: Double,
        ): WeatherSnapshot? =
            withContext(Dispatchers.IO) {
                runCatching {
                    val url =
                        URL(
                            "https://api.open-meteo.com/v1/forecast" +
                                "?latitude=$lat&longitude=$lon" +
                                "&current=temperature_2m,weather_code,wind_speed_10m" +
                                "&timezone=auto",
                        )
                    val conn = url.openConnection() as HttpURLConnection
                    try {
                        conn.connectTimeout = CONNECT_TIMEOUT_MS
                        conn.readTimeout = READ_TIMEOUT_MS
                        conn.requestMethod = "GET"
                        val body = conn.inputStream.bufferedReader().readText()
                        parse(body)
                    } finally {
                        conn.disconnect()
                    }
                }.onFailure { Timber.w(it, "Falha ao buscar clima") }
                    .getOrNull()
            }

        private fun parse(body: String): WeatherSnapshot? {
            val current = JSONObject(body).optJSONObject("current")
            val temp = current?.optDouble("temperature_2m", Double.NaN) ?: Double.NaN
            val code = current?.optInt("weather_code", -1) ?: -1
            return if (current == null || temp.isNaN() || code < 0) {
                null
            } else {
                WeatherSnapshot(
                    temperatureC = (temp * 10).roundToInt() / 10.0,
                    weatherCode = code,
                    windSpeedKmh = current.optDouble("wind_speed_10m", 0.0),
                    updatedAtMs = System.currentTimeMillis(),
                )
            }
        }
    }
