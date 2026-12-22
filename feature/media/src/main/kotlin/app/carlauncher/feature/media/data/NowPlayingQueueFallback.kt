package app.carlauncher.feature.media.data

import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import app.carlauncher.core.common.media.isUsefulMediaTitle
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fallback de metadados pela fila now-playing (rodada logs-test12).
 *
 * A notificacao AVRCP `track_changed` do telefone nao carrega atributos
 * quando a sessao do player esta inativa no telefone (player frio ou
 * sessao desativada na pausa longa) — o espelho da ROM publica o
 * placeholder "Not Provided" e nunca repete a leitura. Mas o escopo
 * NOW_PLAYING do browse AVRCP e sincronizado pela propria ROM na
 * conexao (evidencia: 1 item nos dois episodios da rodada) e seus itens
 * viram a `queue` da sessao espelhada — um canal independente e
 * somente-leitura para o titulo da faixa carregada.
 *
 * Toda leitura e binder: chamar sempre em contexto IO.
 */
@Singleton
class NowPlayingQueueFallback
    @Inject
    constructor() {
        /** Item escolhido (ou null) mais a linha compacta de evidencia da fila. */
        data class Reading(
            val item: MediaSession.QueueItem?,
            val evidence: String,
        )

        /**
         * Le a fila do [controller] uma unica vez e resolve o item de
         * fallback: preferencia ao apontado por `activeQueueItemId`; sem
         * ele (o espelho reporta -1 antes do primeiro play), o primeiro
         * item com titulo util — no escopo now-playing a faixa corrente
         * e a primeira. Null quando nada na fila tem titulo util.
         */
        fun read(
            controller: MediaController,
            playback: PlaybackState?,
        ): Reading {
            val queue = runCatching { controller.queue }.getOrNull()
            val activeId = playback?.activeQueueItemId ?: -1L
            val item =
                queue?.let { items ->
                    val active =
                        items.firstOrNull {
                            it.queueId == activeId &&
                                isUsefulMediaTitle(it.description.title?.toString())
                        }
                    active
                        ?: items.firstOrNull {
                            isUsefulMediaTitle(it.description.title?.toString())
                        }
                }
            val titles =
                queue
                    ?.take(EVIDENCE_MAX_ITEMS)
                    ?.joinToString(";") { it.description.title?.toString() ?: "null" }
                    ?: "erro-leitura"
            val evidence =
                "ctrl=#${System.identityHashCode(controller)} " +
                    "n=${queue?.size ?: -1} activeId=$activeId titulos=[$titles]"
            return Reading(item, evidence)
        }

        private companion object {
            /** Titulos despejados na evidencia — os primeiros bastam. */
            const val EVIDENCE_MAX_ITEMS = 4
        }
    }
