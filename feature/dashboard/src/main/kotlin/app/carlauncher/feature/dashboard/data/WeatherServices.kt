package app.carlauncher.feature.dashboard.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import app.carlauncher.core.common.weather.WEATHER_ZONE_ID
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import javax.inject.Singleton

/** Relogio civil/monotonico injetavel (testes nao dependem da hora real). */
interface WeatherClock {
    fun nowMs(): Long

    fun monotonicMs(): Long

    /** Data civil AAAA-MM-DD em America/Sao_Paulo. */
    fun civilDate(): String
}

/** Estado de conectividade validada (INTERNET + VALIDATED). */
interface WeatherConnectivity {
    fun isOnlineValidated(): Boolean
}

data class WeatherHttpResponse(
    val code: Int,
    val body: String?,
    val retryAfterSec: Int?,
)

/** Transporte HTTP minimo para as APIs de clima. */
interface WeatherHttp {
    suspend fun get(url: String): WeatherHttpResponse?
}

private class SystemWeatherClock : WeatherClock {
    override fun nowMs(): Long = System.currentTimeMillis()

    override fun monotonicMs(): Long = SystemClock.elapsedRealtime()

    override fun civilDate(): String = LocalDate.now(WEATHER_ZONE_ID).toString()
}

private class AndroidWeatherConnectivity(
    @ApplicationContext private val context: Context,
) : WeatherConnectivity {
    override fun isOnlineValidated(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = manager?.let { it.getNetworkCapabilities(it.activeNetwork) }
        return capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

private class WeatherHttpTransport : WeatherHttp {
    override suspend fun get(url: String): WeatherHttpResponse? =
        withContext(Dispatchers.IO) {
            // So o host vai para o log: a URL carrega coordenadas (RNF-01).
            val host = runCatching { URL(url).host }.getOrDefault("?")
            runCatching {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.requestMethod = "GET"
                connection.setRequestProperty("User-Agent", USER_AGENT)
                // gzip corta ~70-80% do volume dos lotes multi-coordenada —
                // significativo no 4G da unidade (revisao 12/2025).
                connection.setRequestProperty("Accept-Encoding", "gzip")
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        Timber.w("WeatherHttp: %s respondeu HTTP %d", host, code)
                    }
                    val body =
                        if (code in 200..299) {
                            val stream =
                                if (connection.contentEncoding == "gzip") {
                                    java.util.zip.GZIPInputStream(connection.inputStream)
                                } else {
                                    connection.inputStream
                                }
                            stream.bufferedReader().use { it.readText() }
                        } else {
                            null
                        }
                    WeatherHttpResponse(
                        code = code,
                        body = body,
                        retryAfterSec = connection.getHeaderField("Retry-After")?.toIntOrNull(),
                    )
                } finally {
                    connection.disconnect()
                }
            }.onFailure { Timber.w(it, "WeatherHttp GET %s", host) }.getOrNull()
        }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000

        // Overpass pode levar ~25 s+ sob carga; Open-Meteo responde em
        // <1 s e o timeout e so um teto, nao um atraso fixo.
        const val READ_TIMEOUT_MS = 60_000

        // Overpass exige UA identificavel com contato; agentes sem URL de
        // contato recebem 502/406 (politica de uso da API publica).
        const val USER_AGENT = "CarLauncher/1.0 (weather; +https://github.com/luizpcarvalho/car-launcher)"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object WeatherServiceModule {
    @Provides
    @Singleton
    fun weatherClock(): WeatherClock = SystemWeatherClock()

    @Provides
    @Singleton
    fun weatherConnectivity(
        @ApplicationContext context: Context,
    ): WeatherConnectivity = AndroidWeatherConnectivity(context)

    @Provides
    @Singleton
    fun weatherHttp(): WeatherHttp = WeatherHttpTransport()
}
