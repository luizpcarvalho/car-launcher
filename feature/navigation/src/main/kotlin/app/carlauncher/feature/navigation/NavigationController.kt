package app.carlauncher.feature.navigation

import android.content.Context
import android.speech.tts.TextToSpeech
import app.carlauncher.core.common.navigation.NavManeuverDirection
import app.carlauncher.core.common.navigation.NavManeuverKind
import app.carlauncher.core.data.prefs.NavigationPreferences
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.LocationSource
import com.stadiamaps.ferrostar.core.AndroidTtsObserver
import com.stadiamaps.ferrostar.core.AndroidTtsStatusListener
import com.stadiamaps.ferrostar.core.FerrostarCore
import com.stadiamaps.ferrostar.core.FerrostarSessionBuilder
import com.stadiamaps.ferrostar.core.RouteProvider
import com.stadiamaps.ferrostar.core.http.OkHttpClientProvider.Companion.toOkHttpClientProvider
import com.stadiamaps.ferrostar.core.location.NavigationLocationProvider
import com.stadiamaps.ferrostar.core.location.SimulatedLocationProvider
import com.stadiamaps.ferrostar.core.service.FerrostarForegroundServiceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import timber.log.Timber
import uniffi.ferrostar.CourseFiltering
import uniffi.ferrostar.LocationBias
import uniffi.ferrostar.NavigationCachingConfig
import uniffi.ferrostar.NavigationControllerConfig
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteDeviationTracking
import uniffi.ferrostar.UserLocation
import uniffi.ferrostar.WaypointAdvanceMode
import uniffi.ferrostar.stepAdvanceDistanceEntryAndExit
import uniffi.ferrostar.stepAdvanceDistanceToEndOfStep
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/** Fase da sessao de navegacao exposta a UI. */
enum class NavigationPhase {
    IDLE,
    CALCULATING,
    NAVIGATING,
    REROUTING,
    ARRIVED,
    ERROR,
}

/** Estado de navegacao consumido pela UI (Etapa 10, tarefa 10.9). */
data class NavigationUiState(
    val phase: NavigationPhase = NavigationPhase.IDLE,
    val bannerText: String? = null,
    val maneuverKind: NavManeuverKind? = null,
    val maneuverDirection: NavManeuverDirection? = null,
    val distanceToManeuverM: Double? = null,
    val distanceRemainingM: Double? = null,
    val durationRemainingS: Double? = null,
    val speedLimitKmh: Double? = null,
    val currentSpeedKmh: Double? = null,
    val isSimulating: Boolean = false,
    val routeGeometry: List<LatLon> = emptyList(),
    val remainingGeometry: List<LatLon> = emptyList(),
    val userPosition: LatLon? = null,
    val userBearingDeg: Float? = null,
    val errorMessage: String? = null,
) {
    companion object {
        val Idle = NavigationUiState()
    }
}

/** Oferta de retomada de sessao apos reinicio (tarefa 10.10). */
data class NavigationResumePrompt(
    val destinationLabel: String,
)

/**
 * Controlador da navegacao turn-by-turn (Etapa 10): dono do `FerrostarCore`
 * (maquina de estados, desvio/recálculo, TTS, servico em primeiro plano e
 * snapshot de retomada — ver docs/adr/0006-ferrostar-navegacao.md).
 *
 * A UI apenas observa [uiState]; o `FerrostarForegroundService` mantem o
 * processo vivo com o app em segundo plano.
 */
@Singleton
class NavigationController
    @Inject
    // LongParameterList: dependencias do FerrostarCore, todas necessarias.
    @Suppress("LongParameterList")
    constructor(
        @ApplicationContext private val context: Context,
        private val routeProvider: ValhallaOsrmRouteProvider,
        private val liveLocationProvider: LauncherLocationProvider,
        private val cacheStore: NavigationCacheStore,
        private val notificationBuilder: LauncherNotificationBuilder,
        private val locationSource: LocationSource,
        private val navigationPreferences: NavigationPreferences,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val resumeWindowSeconds = AtomicReference(NavigationPreferences.DEFAULT_RESUME_WINDOW_SECONDS.toLong())
        private val activeRoute = AtomicReference<Route?>(null)

        private val controllerConfig =
            NavigationControllerConfig(
                WaypointAdvanceMode.WaypointWithinRange(100.0),
                stepAdvanceDistanceEntryAndExit(30u, 5u, 32u),
                stepAdvanceDistanceToEndOfStep(30u, 32u),
                RouteDeviationTracking.StaticThreshold(minHorizontalAccuracy(), 50.0),
                CourseFiltering.SNAP_TO_ROUTE,
            )

        // Funcao (e nao literal) para evitar bug de const-eval do
        // compilador Kotlin com conversoes para unsigned.
        private fun minHorizontalAccuracy(): UShort = intArrayOf(15)[0].toUShort()

        private val simulatedProvider: SimulatedLocationProvider by lazy {
            SimulatedLocationProvider(
                scope = scope,
                warpFactor = 1u,
                initialLocation = fallbackLocation(),
            )
        }

        private val navLocationProvider: NavigationLocationProvider by lazy {
            NavigationLocationProvider(
                liveProviding = liveLocationProvider,
                simulatedProvider = simulatedProvider,
            )
        }

        private val sessionBuilder: FerrostarSessionBuilder by lazy {
            FerrostarSessionBuilder(controllerConfig).withCaching(
                NavigationCachingConfig(
                    cacheIntervalSeconds = 30,
                    maxAgeSeconds = resumeWindowSeconds.get(),
                ),
                cacheStore,
            )
        }

        private val core: FerrostarCore by lazy {
            FerrostarCore(
                routeProvider = RouteProvider.CustomProvider(routeProvider),
                httpClient = OkHttpClient().toOkHttpClientProvider(),
                locationProvider = navLocationProvider,
                foregroundServiceManager =
                    FerrostarForegroundServiceManager(context, notificationBuilder),
                navigationControllerConfig = controllerConfig,
                sessionBuilder = sessionBuilder,
            ).also { it.spokenInstructionObserver = ttsObserver }
        }

        private val ttsObserver =
            AndroidTtsObserver(
                context = context,
                statusObserver =
                    object : AndroidTtsStatusListener {
                        override fun onTtsInitialized(
                            tts: TextToSpeech?,
                            status: Int,
                        ) {
                            if (status == TextToSpeech.SUCCESS) {
                                val result = tts?.setLanguage(Locale("pt", "BR"))
                                if (result != TextToSpeech.LANG_AVAILABLE &&
                                    result != TextToSpeech.LANG_COUNTRY_AVAILABLE &&
                                    result != TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
                                ) {
                                    Timber.w("voz TTS pt-BR indisponivel — instale a voz no Android")
                                }
                            }
                        }

                        override fun onTtsShutdownAndRelease() = Unit

                        override fun onTtsSpeakError(
                            utteranceId: String,
                            errorCode: Int,
                        ) = Unit
                    },
            )

        private val _uiState = MutableStateFlow(NavigationUiState.Idle)
        val uiState: StateFlow<NavigationUiState> = _uiState.asStateFlow()

        private val _resumePrompt = MutableStateFlow<NavigationResumePrompt?>(null)
        val resumePrompt: StateFlow<NavigationResumePrompt?> = _resumePrompt.asStateFlow()

        // Etapa 12 (12.8): volume da voz aplicado ao stream de midia do TTS.
        private val audioManager =
            context.getSystemService(android.media.AudioManager::class.java)
        private val previousMusicVolume = AtomicReference<Int?>(null)

        init {
            scope.launch {
                combine(core.state, navLocationProvider.isSimulating) { nav, sim -> nav to sim }
                    .collectLatest { (nav, sim) -> _uiState.value = nav.toUiState(sim) }
            }
            scope.launch {
                navigationPreferences.voiceEnabled.collect { enabled ->
                    ttsObserver.setMuted(!enabled)
                }
            }
            scope.launch {
                navigationPreferences.resumeWindowSeconds.collect { seconds ->
                    resumeWindowSeconds.set(seconds.toLong())
                }
            }
        }

        /** Inicia navegacao para os waypoints (origem..destino) dados. */
        @Suppress("TooGenericExceptionCaught") // fronteira com Ferrostar/Valhalla
        suspend fun startNavigation(waypoints: List<LatLon>) {
            require(waypoints.size >= 2) { "waypoints insuficientes" }
            _uiState.value = NavigationUiState(phase = NavigationPhase.CALCULATING)
            locationSource.start()
            ttsObserver.start()
            applyVoiceVolume()
            try {
                val ferroWaypoints = waypoints.map { it.toWaypoint() }
                val userLocation = awaitUserLocation()
                val routes = core.getRoutes(userLocation, ferroWaypoints)
                val route =
                    routes.firstOrNull() ?: error("provedor nao retornou rota")
                activeRoute.set(route)
                core.startNavigation(route, controllerConfig)
            } catch (e: Exception) {
                Timber.w(e, "falha ao iniciar navegacao")
                _uiState.value =
                    NavigationUiState(
                        phase = NavigationPhase.ERROR,
                        errorMessage = e.message ?: "falha ao calcular rota",
                    )
            }
        }

        /** Retoma sessao persistida, se houver snapshot valido no cache. */
        fun resumeNavigation() {
            _resumePrompt.value = null
            locationSource.start()
            ttsObserver.start()
            core.resumeNavigation()
        }

        /** Descarta o snapshot persistido (sem retomada). */
        fun discardResume() {
            _resumePrompt.value = null
            cacheStore.delete()
        }

        /** Verifica se existe sessao retomavel (chamar na abertura do app). */
        fun refreshResumePrompt(destinationLabel: String = "seu destino") {
            val canResume = runCatching { sessionBuilder.canResume }.getOrDefault(false)
            _resumePrompt.value =
                if (canResume && _uiState.value.phase == NavigationPhase.IDLE) {
                    NavigationResumePrompt(destinationLabel)
                } else {
                    null
                }
        }

        fun stopNavigation() {
            runCatching { core.stopNavigation() }
            runCatching { ttsObserver.stopAndClearQueue() }
            runCatching { ttsObserver.shutdown() }
            locationSource.stop()
            restoreMusicVolume()
            activeRoute.set(null)
            _uiState.value = NavigationUiState.Idle
        }

        /** Ativa/desativa simulacao sobre a rota ativa (testes, tarefa 10.11). */
        fun setSimulationEnabled(enabled: Boolean) {
            val route = activeRoute.get() ?: return
            if (enabled) {
                scope.launch {
                    val warp = navigationPreferences.simulationWarpFactor.first()
                    simulatedProvider.warpFactor = warp.coerceIn(1, NavigationPreferences.MAX_SIM_WARP).toUInt()
                    navLocationProvider.enableSimulationOn(route, LocationBias.None)
                }
            } else {
                navLocationProvider.disableSimulation()
            }
        }

        private suspend fun awaitUserLocation(): UserLocation = liveLocationProvider.lastLocation().toUserLocation()

        /** Ajusta STREAM_MUSIC ao percentual configurado (voz usa esse stream). */
        private suspend fun applyVoiceVolume() {
            val am = audioManager ?: return
            val percent = navigationPreferences.voiceVolumePercent.first()
            if (previousMusicVolume.get() == null) {
                previousMusicVolume.set(
                    am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC),
                )
            }
            val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            am.setStreamVolume(
                android.media.AudioManager.STREAM_MUSIC,
                (max * percent / 100).coerceIn(0, max),
                0,
            )
        }

        private fun restoreMusicVolume() {
            val am = audioManager ?: return
            val previous = previousMusicVolume.getAndSet(null) ?: return
            runCatching {
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, previous, 0)
            }
        }
    }
