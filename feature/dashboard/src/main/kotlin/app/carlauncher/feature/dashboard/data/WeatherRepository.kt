package app.carlauncher.feature.dashboard.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.provider.Settings
import app.carlauncher.core.common.weather.OpenMeteoParser
import app.carlauncher.core.common.weather.WeatherForecast
import app.carlauncher.core.data.location.LastLocationStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@Suppress("MaxLineLength")
class WeatherRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val locations: LastLocationStore,
    ) {
        private val prefs = context.getSharedPreferences("weather_cache", Context.MODE_PRIVATE)
        private val mutableForecast = MutableStateFlow<WeatherForecast?>(null)
        private val updateMutex = Mutex()
        val forecast: StateFlow<WeatherForecast?> = mutableForecast

        suspend fun loadCacheAndRefresh() {
            withContext(Dispatchers.IO) { mutableForecast.value = loadCache() }
            refreshDuringBootWindow()
        }

        @Suppress("NestedBlockDepth", "ComplexCondition", "MaxLineLength")
        suspend fun refreshDuringBootWindow() =
            withContext(Dispatchers.IO) {
                updateMutex.withLock {
                    val bootCount = currentBootId()
                    if (prefs.getLong(KEY_UPDATED_BOOT, Long.MIN_VALUE) == bootCount) return@withLock
                    while (SystemClock.elapsedRealtime() < UPDATE_WINDOW_MS) {
                        val location = locations.lastFix.first()
                        val manager = context.getSystemService(ConnectivityManager::class.java)
                        val network = manager?.activeNetwork
                        val online =
                            network
                                ?.let(
                                    manager::getNetworkCapabilities,
                                )?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ==
                                true
                        if (online && location != null && location.lat.isFinite() && location.lon.isFinite()) {
                            val updated = fetch(location.lat, location.lon)
                            if (updated != null) {
                                val saved =
                                    prefs
                                        .edit()
                                        .putString(
                                            KEY_CACHE,
                                            OpenMeteoParser.encode(updated),
                                        ).putLong(KEY_UPDATED_BOOT, bootCount)
                                        .commit()
                                if (saved) {
                                    mutableForecast.value = updated
                                    return@withLock
                                }
                            }
                        }
                        delay(RETRY_INTERVAL_MS)
                    }
                }
            }

        private suspend fun fetch(
            lat: Double,
            lon: Double,
        ): WeatherForecast? =
            withContext(Dispatchers.IO) {
                runCatching {
                    val url =
                        URL(
                            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=16&timezone=auto",
                        )
                    (url.openConnection() as HttpURLConnection).run {
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        requestMethod = "GET"
                        try {
                            if (responseCode !in 200..299) return@runCatching null
                            OpenMeteoParser.parse(
                                inputStream.bufferedReader().use { it.readText() },
                                lat,
                                lon,
                                System.currentTimeMillis(),
                            )
                        } finally {
                            disconnect()
                        }
                    }
                }.getOrNull()
            }

        private fun loadCache(): WeatherForecast? = prefs.getString(KEY_CACHE, null)?.let(OpenMeteoParser::decode)

        private fun currentBootId(): Long {
            val count =
                runCatching {
                    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
                }.getOrDefault(-1)
            return if (count >=
                0
            ) {
                count.toLong()
            } else {
                (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000L
            }
        }

        private companion object {
            const val UPDATE_WINDOW_MS = 5 * 60 * 1000L
            const val RETRY_INTERVAL_MS = 20_000L
            const val KEY_CACHE = "forecast_json"
            const val KEY_UPDATED_BOOT = "updated_boot_id"
        }
    }
