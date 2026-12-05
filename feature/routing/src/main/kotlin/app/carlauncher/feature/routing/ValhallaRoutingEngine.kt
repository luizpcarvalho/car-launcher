package app.carlauncher.feature.routing

import android.content.Context
import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.Route
import app.carlauncher.core.model.RouteOptions
import app.carlauncher.core.model.RouteRequest
import app.carlauncher.core.model.RoutingEngine
import app.carlauncher.core.model.RoutingException
import app.carlauncher.core.model.RoutingFailure
import com.valhalla.valhalla.Valhalla
import com.valhalla.valhalla.ValhallaException
import com.valhalla.valhalla.config.ValhallaConfigFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val VALHALLA_TAR_NAME = "brasil.valhalla.tar"
private const val ROUTE_TIMEOUT_MS = 60_000L

/**
 * Motor de roteamento offline (Etapa 8): wrapper do `valhalla-mobile`
 * 0.6.6 (Valhalla 3.9.2 — mesma versao dos tiles do pacote, ver
 * docs/adr/0005-valhalla-mobile.md).
 *
 * O ator nativo e pesado (mmap do tar de ~3 GB): a criacao acontece
 * uma unica vez, fora da thread principal, sob [Mutex]; `route` e
 * `warmup` compartilham a mesma inicializacao. Chamadas nativas sao
 * bloqueantes e serializadas pela propria lib — executamos em
 * [Dispatchers.Default] com timeout.
 */
@Singleton
class ValhallaRoutingEngine
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val mapPackRepository: MapPackRepository,
        private val routingPreferences: RoutingPreferences,
    ) : RoutingEngine {
        private val initMutex = Mutex()

        @Volatile
        private var valhalla: Valhalla? = null

        @Volatile
        private var initFailure: RoutingFailure? = null

        override suspend fun isReady(): Boolean = valhalla != null

        override suspend fun warmup() {
            runCatching { ensureActor() }
                .onFailure { Timber.w(it, "pre-aquecimento do roteador falhou") }
        }

        // O motor nativo pode lancar qualquer RuntimeException; tudo vira
        // RoutingFailure.Unknown em vez de derrubar a tela.
        @Suppress("TooGenericExceptionCaught")
        override suspend fun route(request: RouteRequest): Result<List<Route>> =
            try {
                val options = routingPreferences.snapshot()
                val json = ValhallaRequestFactory.build(request.copy(options = options))
                val raw =
                    withContext(Dispatchers.Default) {
                        withTimeout(ROUTE_TIMEOUT_MS) {
                            ensureActor().routeRaw(json)
                        }
                    }
                Result.success(RouteResponseParser.parse(raw))
            } catch (e: TimeoutCancellationException) {
                Result.failure(RoutingException(RoutingFailure.Timeout, e))
            } catch (e: CancellationException) {
                // TimeoutCancellationException ja tratado acima; cancelamento
                // externo propaga para nao quebrar structured concurrency.
                throw e
            } catch (e: RoutingException) {
                Result.failure(e)
            } catch (e: ValhallaException) {
                Result.failure(RoutingException(e.toFailure(), e))
            } catch (e: OutOfMemoryError) {
                Timber.e(e, "OOM no calculo de rota")
                Result.failure(RoutingException(RoutingFailure.Unknown("memoria insuficiente"), e))
            } catch (e: Exception) {
                Timber.w(e, "falha inesperada no roteador")
                Result.failure(RoutingException(RoutingFailure.Unknown(e.message), e))
            }

        /**
         * Rota em formato OSRM (Etapa 10): resposta bruta em bytes para o
         * `createRouteFromOsrmRoute` do Ferrostar. Aceita N waypoints
         * (origem + vias + destino).
         */
        @Suppress("TooGenericExceptionCaught")
        suspend fun routeOsrm(
            locations: List<LatLon>,
            options: RouteOptions,
        ): Result<ByteArray> =
            try {
                val json = ValhallaRequestFactory.buildOsrm(locations, options)
                val raw =
                    withContext(Dispatchers.Default) {
                        withTimeout(ROUTE_TIMEOUT_MS) {
                            ensureActor().routeRaw(json)
                        }
                    }
                Result.success(raw.toByteArray(Charsets.UTF_8))
            } catch (e: TimeoutCancellationException) {
                Result.failure(RoutingException(RoutingFailure.Timeout, e))
            } catch (e: CancellationException) {
                throw e
            } catch (e: RoutingException) {
                Result.failure(e)
            } catch (e: ValhallaException) {
                Result.failure(RoutingException(e.toFailure(), e))
            } catch (e: OutOfMemoryError) {
                Timber.e(e, "OOM no calculo de rota OSRM")
                Result.failure(RoutingException(RoutingFailure.Unknown("memoria insuficiente"), e))
            } catch (e: Exception) {
                Timber.w(e, "falha inesperada no roteador OSRM")
                Result.failure(RoutingException(RoutingFailure.Unknown(e.message), e))
            }

        @Suppress("TooGenericExceptionCaught")
        private suspend fun ensureActor(): Valhalla =
            initMutex.withLock {
                valhalla?.let { return it }
                initFailure?.let { throw RoutingException(it) }
                val tar = File(mapPackRepository.packDir, VALHALLA_TAR_NAME)
                if (!tar.isFile) {
                    initFailure = RoutingFailure.PackMissing
                    throw RoutingException(RoutingFailure.PackMissing)
                }
                try {
                    val config = ValhallaConfigFactory.usingTileExtract(tar.absolutePath)
                    Valhalla(context, config).also { valhalla = it }
                } catch (e: OutOfMemoryError) {
                    initFailure = RoutingFailure.Unknown("memoria insuficiente")
                    throw RoutingException(initFailure!!, e)
                } catch (e: Exception) {
                    Timber.e(e, "falha ao iniciar o ator Valhalla")
                    initFailure = RoutingFailure.Unknown(e.message)
                    throw RoutingException(initFailure!!, e)
                }
            }

        private fun ValhallaException.toFailure(): RoutingFailure =
            when (this) {
                is ValhallaException.Internal -> {
                    val detail = message.orEmpty()
                    when {
                        detail.contains("171") ||
                            detail.contains("No path", ignoreCase = true) ->
                            RoutingFailure.NoRoute
                        detail.contains("tile", ignoreCase = true) ||
                            detail.contains("edge", ignoreCase = true) ||
                            detail.contains("location", ignoreCase = true) ->
                            RoutingFailure.OutOfCoverage
                        else -> RoutingFailure.Unknown(detail)
                    }
                }
                is ValhallaException.NotSupported -> RoutingFailure.Unknown(message)
                is ValhallaException.InvalidResponse -> RoutingFailure.Unknown(message)
            }
    }
