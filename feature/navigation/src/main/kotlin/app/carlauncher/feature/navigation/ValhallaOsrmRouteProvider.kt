package app.carlauncher.feature.navigation

import android.content.Context
import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.model.LatLon
import app.carlauncher.feature.routing.ValhallaRoutingEngine
import com.stadiamaps.ferrostar.core.CustomRouteProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import uniffi.ferrostar.UserLocation
import uniffi.ferrostar.Waypoint
import uniffi.ferrostar.createRouteFromOsrmRoute
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provedor de rotas offline do Ferrostar (Etapa 10, tarefa 10.1):
 * converte os waypoints do Ferrostar em `LatLon`, chama o Valhalla local
 * em formato OSRM (`routeRaw` com `"format":"osrm"`) e parseia a resposta
 * com `createRouteFromOsrmRoute`, que e o parser oficial do Ferrostar
 * para saidas OSRM/Valhalla (banner + voz + manobras).
 *
 * Depois do parse, [NavigationInstructionInjector] injeta banner/voz
 * pt-BR em cada etapa (o Valhalla local nao narra pt-BR).
 *
 * Chamado pelo `FerrostarCore` na rota inicial e em cada recalculo —
 * as preferencias de roteamento (pedagio/terra) sao lidas a cada chamada.
 */
@Singleton
class ValhallaOsrmRouteProvider
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val engine: ValhallaRoutingEngine,
        private val routingPreferences: RoutingPreferences,
    ) : CustomRouteProvider {
        // routeRaw e serializado pelo motor, mas getRoutes pode ser
        // chamado por correntes diferentes; o mutex evita pedidos
        // concorrentes ao ator nativo.
        private val mutex = Mutex()

        @Suppress("TooGenericExceptionCaught") // parser uniffi lanca tipos variados
        override suspend fun getRoutes(
            userLocation: UserLocation,
            waypoints: List<Waypoint>,
        ): List<uniffi.ferrostar.Route> {
            require(waypoints.size >= 2) { "waypoints insuficientes: ${waypoints.size}" }
            val locations = waypoints.map { LatLon(it.coordinate.lat, it.coordinate.lng) }
            val options = routingPreferences.snapshot()
            val bytes =
                mutex.withLock {
                    engine
                        .routeOsrm(locations, options)
                        .getOrElse { error ->
                            Timber.w(error, "falha no roteamento OSRM")
                            throw RouteProviderException(error.message ?: "falha no roteamento")
                        }
                }
            val json = bytes.toString(Charsets.UTF_8)
            // createRouteFromOsrmRoute espera UM objeto Route (um elemento
            // de routes[]), nao o envelope OSRM inteiro — passar o corpo
            // completo falhava com "missing field `duration`" porque o
            // serde procura o campo na raiz do documento.
            val routePayloads =
                try {
                    val routesArray = org.json.JSONObject(json).getJSONArray("routes")
                    (0 until routesArray.length()).map { index ->
                        routesArray
                            .getJSONObject(index)
                            .toString()
                            .toByteArray(Charsets.UTF_8)
                    }
                } catch (e: Exception) {
                    throw RouteProviderException(
                        "resposta OSRM sem routes[]: ${e.message}",
                        e,
                    )
                }
            val routes =
                routePayloads.map { payload ->
                    try {
                        createRouteFromOsrmRoute(
                            payload,
                            waypoints,
                            OSRM_POLYLINE_PRECISION,
                        )
                    } catch (e: Exception) {
                        // Diagnostico: guarda a resposta bruta para inspecao
                        // (o parse OSRM do Ferrostar rejeita campos ausentes
                        // que o serializer do Valhalla omite).
                        val dump = java.io.File(context.filesDir, "last-osrm-response.json")
                        runCatching { dump.writeText(json) }
                        throw RouteProviderException(
                            "resposta OSRM invalida: ${e.message}",
                            e,
                        )
                    }
                }
            routes.forEach { NavigationInstructionInjector.enrich(json, it) }
            return routes
        }
    }

/** Erro de provedor propaga para o FerrostarCore tratar o recalculo. */
class RouteProviderException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
