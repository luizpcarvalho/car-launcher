package app.carlauncher.feature.media.data

import android.content.Context
import android.media.session.MediaController
import android.os.SystemClock
import app.carlauncher.core.common.media.MediaInterruptionEvent
import app.carlauncher.core.common.media.MediaInterruptionKind
import app.carlauncher.core.common.media.MediaResumeGuardPolicy
import app.carlauncher.core.common.media.MediaResumeProtection
import app.carlauncher.core.common.media.MediaResumeSnapshot
import app.carlauncher.core.ui.debug.FieldLog
import app.carlauncher.feature.media.MediaInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Protege uma midia pausada contra retomadas AVRCP emitidas pela firmware
 * em resposta a eventos do launcher (resume da Activity HOME ou devolver
 * o audio focus do TTS). O estado e process-wide por natureza, mas o acesso e
 * serializado porque os produtores de evento rodam em threads diferentes.
 */
internal class MediaResumeGuardController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val currentInfo: () -> MediaInfo?,
    private val activeController: () -> MediaController?,
) {
    private data class PlaybackObservation(
        val packageName: String,
        val isPlaying: Boolean,
        val playingSinceElapsedMs: Long?,
    )

    private val protections = mutableMapOf<MediaInterruptionKind, MediaResumeProtection>()

    @Volatile
    private var playbackObservation: PlaybackObservation? = null

    private inline fun <T> withProtectionLock(
        block: (MutableMap<MediaInterruptionKind, MediaResumeProtection>) -> T,
    ): T = synchronized(protections) { block(protections) }

    fun onInterruptionEvent(event: MediaInterruptionEvent) {
        val info = currentInfo()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        when (event) {
            is MediaInterruptionEvent.Started -> armIfPaused(event, info, nowElapsedMs)
            is MediaInterruptionEvent.Ended -> activateTail(event, info, nowElapsedMs)
        }
    }

    private fun armIfPaused(
        event: MediaInterruptionEvent.Started,
        info: MediaInfo?,
        nowElapsedMs: Long,
    ) {
        val pending =
            MediaResumeGuardPolicy.begin(
                kind = event.kind,
                packageName = info?.packageName,
                isPlaying = info?.isPlaying == true,
                nowElapsedMs = nowElapsedMs,
            ) ?: return
        withProtectionLock { it[event.kind] = pending }
        FieldLog.log(
            context,
            TAG,
            "guard ${event.kind}: pausa registrada pkg=${pending.packageName}",
        )
    }

    private fun activateTail(
        event: MediaInterruptionEvent.Ended,
        info: MediaInfo?,
        nowElapsedMs: Long,
    ) {
        val playingSinceElapsedMs =
            playbackObservation
                ?.takeIf { it.packageName == info?.packageName && it.isPlaying }
                ?.playingSinceElapsedMs
        val active =
            withProtectionLock { protectionMap ->
                val pending = protectionMap[event.kind] as? MediaResumeProtection.Pending
                if (pending == null) {
                    null
                } else {
                    protectionMap.remove(event.kind)
                    val active =
                        MediaResumeGuardPolicy.end(
                            pending = pending,
                            media =
                                MediaResumeSnapshot(
                                    packageName = info?.packageName,
                                    isPlaying = info?.isPlaying == true,
                                    playingSinceElapsedMs = playingSinceElapsedMs,
                                ),
                            nowElapsedMs = nowElapsedMs,
                        )
                    active?.let { protectionMap[event.kind] = it }
                    active
                }
            }
        if (active != null) {
            FieldLog.log(
                context,
                TAG,
                "guard ${event.kind}: janela ate ${active.expiresAtElapsedMs}",
            )
            if (info?.isPlaying == true) {
                activeController()?.let { enforce(it, info) }
            }
        }
    }

    /**
     * Reverte uma transicao para PLAYING observada dentro da cauda curta.
     * A protecao e consumida no primeiro disparo para nao lutar contra o
     * usuario caso a firmware insista ou o pause seja rejeitado.
     */
    fun enforce(
        controller: MediaController,
        info: MediaInfo,
    ) {
        observePlayback(info)
        val nowElapsedMs = info.positionUpdatedAtElapsedMs
        pruneExpired(nowElapsedMs)
        val matches =
            withProtectionLock { protectionMap ->
                protectionMap
                    .filterValues { protection ->
                        (protection as? MediaResumeProtection.Active)?.let { active ->
                            MediaResumeGuardPolicy.shouldRestorePause(
                                active = active,
                                packageName = info.packageName,
                                isPlaying = info.isPlaying,
                                nowElapsedMs = nowElapsedMs,
                            )
                        } == true
                    }.also { matched ->
                        matched.keys.forEach { protectionMap.remove(it) }
                    }
            }
        if (matches.isEmpty()) return
        val reasons = matches.keys.joinToString("+")
        FieldLog.log(
            context,
            TAG,
            "resume externo em ${info.packageName} apos $reasons; pausando",
        )
        scope.launch(Dispatchers.IO) {
            val pauseResult = runCatching { controller.transportControls.pause() }
            pauseResult.onSuccess {
                FieldLog.log(context, TAG, "guard pause enviado para ${info.packageName}")
            }
            pauseResult.onFailure { error ->
                Timber.w(error, "MediaRepository: guard pause falhou")
                FieldLog.log(context, TAG, "guard pause falhou: ${error.message}")
            }
        }
    }

    private fun observePlayback(info: MediaInfo) {
        val previous = playbackObservation
        val playingSinceElapsedMs =
            when {
                !info.isPlaying -> null
                previous != null && previous.packageName == info.packageName && previous.isPlaying ->
                    previous.playingSinceElapsedMs
                else -> info.positionUpdatedAtElapsedMs
            }
        playbackObservation =
            PlaybackObservation(
                packageName = info.packageName,
                isPlaying = info.isPlaying,
                playingSinceElapsedMs = playingSinceElapsedMs,
            )
    }

    fun cancel() {
        val hadProtections =
            withProtectionLock { protectionMap ->
                val had = protectionMap.isNotEmpty()
                protectionMap.clear()
                had
            }
        if (hadProtections) {
            FieldLog.log(context, TAG, "play do usuario: guard cancelado")
        }
    }

    private fun pruneExpired(nowElapsedMs: Long) {
        val expired =
            withProtectionLock { protectionMap ->
                protectionMap
                    .filterValues { protection ->
                        protection is MediaResumeProtection.Active &&
                            MediaResumeGuardPolicy.isExpired(protection, nowElapsedMs)
                    }.keys
                    .also { kinds -> kinds.forEach { protectionMap.remove(it) } }
            }
        expired.forEach { kind ->
            FieldLog.log(context, TAG, "guard $kind expirou")
        }
    }

    private companion object {
        const val TAG = "MediaGuard"
    }
}
