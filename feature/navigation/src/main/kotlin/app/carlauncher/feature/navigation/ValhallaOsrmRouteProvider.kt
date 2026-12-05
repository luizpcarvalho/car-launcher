package app.carlauncher.feature.navigation

import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.model.LatLon
import app.carlauncher.feature.routing.ValhallaRoutingEngine
import com.stadiamaps.ferrostar.core.CustomRouteProvider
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
            val route =
                try {
                    createRouteFromOsrmRoute(
                        bytes,
                        waypoints,
                        OSRM_POLYLINE_PRECISION,
                    )
                } catch (e: Exception) {
                    throw RouteProviderException(
                        "resposta OSRM invalida: ${e.message}",
                        e,
                    )
                }
            NavigationInstructionInjector.enrich(json, route)
            return listOf(route)
        }
    }

/** Erro de provedor propaga para o FerrostarCore tratar o recalculo. */
class RouteProviderException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
