package app.carlauncher.core.model

import kotlinx.coroutines.flow.Flow

/**
 * Fonte substituivel de posicao (sistema, replay de GPX, rota simulada).
 * Implementacoes vivem em :core:location; telas dependem apenas desta interface.
 */
interface LocationSource {
    val fixes: Flow<GeoFix>
    val status: Flow<GpsStatus>
}
