package app.carlauncher.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Fonte substituivel de posicao (sistema, replay de GPX, rota simulada).
 * Implementacoes vivem em :core:location; telas dependem apenas desta interface.
 *
 * [start]/[stop] controlam a producao de fixes (GPS e sensores so rodam
 * quando alguem precisa — RNF-06). O default e no-op para fakes e fontes
 * sempre ativas.
 */
interface LocationSource {
    val fixes: Flow<GeoFix>
    val status: Flow<GpsStatus>

    fun start() {}

    fun stop() {}
}

/**
 * Fonte de posicao que tambem expoe contagem de satelites GNSS
 * (diagnostico, Etapa 4 tarefa 4.1). Implementada por `SystemLocationSource`.
 */
interface GnssLocationSource : LocationSource {
    /** Satelites usados no ultimo fix (CN0 acima do limiar do chipset). */
    val satelliteCount: StateFlow<Int>
}

/** Modo de fonte de localizacao selecionavel nas configuracoes/diagnostico (tarefa 4.2). */
enum class LocationSourceMode {
    SYSTEM,
    REPLAY_GPX,
    SIMULATED_ROUTE,
}
