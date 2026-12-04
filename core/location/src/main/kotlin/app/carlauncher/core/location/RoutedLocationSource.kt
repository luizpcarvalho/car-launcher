package app.carlauncher.core.location

import app.carlauncher.core.data.prefs.LocationPreferences
import app.carlauncher.core.model.GnssLocationSource
import app.carlauncher.core.model.LocationSource
import app.carlauncher.core.model.LocationSourceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

private data class LocationRuntimeConfig(
    val mode: LocationSourceMode,
    val replayGpxPath: String?,
    val replaySpeedMultiplier: Float,
    val simulatedSpeedMps: Float,
)

/**
 * Ponto unico de injecao de [LocationSource] (Etapa 4, tarefa 4.2):
 * troca a fonte ativa conforme as preferencias de localizacao sem que
 * consumidores precisem conhecer os modos. `fixes`/`status` sao
 * `flatMapLatest` sobre a fonte ativa — coletores existentes acompanham
 * a troca automaticamente.
 *
 * Implementa [GnssLocationSource] delegando a contagem de satelites da
 * fonte de sistema (unica que a produz; nos demais modos fica em 0).
 */
@Singleton
class RoutedLocationSource
    @Inject
    constructor(
        private val preferences: LocationPreferences,
        private val systemLocationSource: SystemLocationSource,
        private val replayLocationSource: ReplayLocationSource,
        private val simulatedRouteFactory: SimulatedRouteFactory,
    ) : GnssLocationSource {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val _activeSource = MutableStateFlow<LocationSource>(systemLocationSource)

        /** Fonte atualmente ativa (diagnostico/testes). */
        val activeSource: StateFlow<LocationSource> = _activeSource

        override val fixes = _activeSource.flatMapLatest { it.fixes }
        override val status = _activeSource.flatMapLatest { it.status }
        override val satelliteCount = systemLocationSource.satelliteCount

        private var started = false

        init {
            scope.launch {
                combine(
                    preferences.sourceMode,
                    preferences.replayGpxPath,
                    preferences.replaySpeedMultiplier,
                    preferences.simulatedSpeedMps,
                ) { mode, path, replaySpeed, simSpeed ->
                    LocationRuntimeConfig(mode, path, replaySpeed, simSpeed)
                }.collect { config -> apply(config) }
            }
        }

        private suspend fun apply(config: LocationRuntimeConfig) {
            when (config.mode) {
                LocationSourceMode.SYSTEM -> activate(systemLocationSource)
                LocationSourceMode.SIMULATED_ROUTE ->
                    activate(simulatedRouteFactory.demoSource(config.simulatedSpeedMps))
                LocationSourceMode.REPLAY_GPX -> {
                    val path = config.replayGpxPath
                    val loaded =
                        path != null &&
                            replayLocationSource.configure(path, config.replaySpeedMultiplier)
                    if (loaded) {
                        activate(replayLocationSource)
                    } else {
                        Timber.w("GPX indisponivel (%s); usando GPS do sistema", path)
                        activate(systemLocationSource)
                    }
                }
            }
        }

        private fun activate(source: LocationSource) {
            val previous = _activeSource.value
            if (previous === source) {
                // Mesma instancia: reload de replay precisa reiniciar o playback.
                if (started && source is ReplayLocationSource) {
                    previous.stop()
                    source.start()
                }
                return
            }
            previous.stop()
            _activeSource.value = source
            if (started) source.start()
        }

        override fun start() {
            if (started) return
            started = true
            _activeSource.value.start()
        }

        override fun stop() {
            if (!started) return
            started = false
            _activeSource.value.stop()
        }

        /** Leitura unica do modo atual (usada por telas de diagnostico). */
        suspend fun currentMode(): LocationSourceMode = preferences.sourceMode.first()
    }
