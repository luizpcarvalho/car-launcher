package app.carlauncher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.geo.SunCalc
import app.carlauncher.core.data.location.LastLocationStore
import app.carlauncher.core.data.prefs.AppearanceCache
import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.model.AppThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

private const val AUTO_TICK_MS = 60_000L

/**
 * Resolve o tema claro/escuro (Etapa 5, tarefa 5.6): `null` segue o
 * sistema; AUTO_SUNCALC usa [SunCalc] com a ultima posicao conhecida —
 * sem fix, cai no tema do sistema.
 */
@HiltViewModel
class ThemeViewModel
    @Inject
    constructor(
        appearancePreferences: AppearancePreferences,
        lastLocationStore: LastLocationStore,
        private val appearanceCache: AppearanceCache,
    ) : ViewModel() {
        private val ticker =
            flow {
                while (true) {
                    emit(System.currentTimeMillis())
                    delay(AUTO_TICK_MS)
                }
            }

        private val autoDark: Flow<Boolean?> =
            combine(lastLocationStore.lastFix, ticker) { fix, nowMs ->
                fix?.let { !SunCalc.isDaylight(it.lat, it.lon, nowMs) }
            }

        /** Cor de destaque personalizada (Etapa 13, 13.1); null = padrao. */
        val accentArgb: StateFlow<Int?> =
            appearancePreferences.accentArgb.stateIn(
                scope = viewModelScope,
                // Eagerly: os coletores do init abaixo vivem enquanto o
                // VM existir, entao WhileSubscribed nunca chegaria a
                // idlar — explicito em vez de implicito.
                started = SharingStarted.Eagerly,
                initialValue = appearanceCache.accentArgb,
            )

        /** Escala da fonte global (Etapa 13, 13.4). */
        val fontScale: StateFlow<Float> =
            appearancePreferences.fontScale.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = appearanceCache.fontScale ?: 1f,
            )

        val darkTheme: StateFlow<Boolean?> =
            appearancePreferences.themeMode
                .flatMapLatest { mode ->
                    when (mode) {
                        AppThemeMode.SYSTEM -> flowOf<Boolean?>(null)
                        AppThemeMode.LIGHT -> flowOf(false)
                        AppThemeMode.DARK -> flowOf(true)
                        AppThemeMode.AUTO_SUNCALC -> autoDark
                    }
                }.stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.Eagerly,
                    // Ultimo valor resolvido: evita flash de tema no
                    // cold start enquanto o DataStore nao emite (Sprint 2.3).
                    initialValue = appearanceCache.darkTheme,
                )

        init {
            // Persiste os valores resolvidos para o proximo cold start.
            darkTheme
                .onEach { appearanceCache.darkTheme = it }
                .launchIn(viewModelScope)
            accentArgb
                .onEach { appearanceCache.accentArgb = it }
                .launchIn(viewModelScope)
            fontScale
                .onEach { appearanceCache.fontScale = it }
                .launchIn(viewModelScope)
        }
    }
