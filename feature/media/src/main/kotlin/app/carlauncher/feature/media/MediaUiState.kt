package app.carlauncher.feature.media

import android.graphics.Bitmap

/** Acoes de transporte suportadas pela sessao ativa (tarefa 3.4). */
enum class MediaAction {
    PLAY_PAUSE,
    NEXT,
    PREVIOUS,
    SEEK,
    SKIP_BACK,
    SKIP_FORWARD,
}

/**
 * Fotografia da midia ativa. A posicao e um snapshot: para animar o
 * progresso sem polling, use [positionMs] + [positionUpdatedAtElapsedMs]
 * + [playbackSpeed] com `playbackPositionMs` de core:common (tarefa 3.5).
 */
data class MediaInfo(
    val packageName: String,
    val appLabel: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val positionMs: Long,
    val positionUpdatedAtElapsedMs: Long,
    val playbackSpeed: Float,
    val isPlaying: Boolean,
    val supportedActions: Set<MediaAction>,
    /** Capa ja reduzida (max. 512 px); null quando a fonte nao tem arte. */
    val cover: Bitmap?,
) {
    val hasAction: (MediaAction) -> Boolean = { it in supportedActions }
}

/** Estado da area de midia: permissao ausente, nada tocando ou faixa ativa. */
sealed interface MediaUiState {
    /** Listener de notificacoes nao autorizado (tarefa 3.7). */
    data object PermissionMissing : MediaUiState

    /** Permissao ok, mas nenhuma sessao relevante (tarefa 3.3, caso 3). */
    data object Empty : MediaUiState

    data class Active(
        val info: MediaInfo,
    ) : MediaUiState
}
