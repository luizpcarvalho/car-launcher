package app.carlauncher.feature.media.data

import android.content.Context
import android.os.SystemClock
import app.carlauncher.core.common.media.EndOfTrackZombiePolicy
import app.carlauncher.core.ui.debug.FieldLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Invólucro Android da [EndOfTrackZombiePolicy] — ver a policy para o
 * episodio e o discriminante. Alimentada pelo poll do
 * [MediaRepository] com a posicao CRUA do PlaybackState (a extrapolada
 * esconderia o congelamento); consultada pelos dois caminhos de
 * play/pause — volante ([MediaShieldController]) e card
 * ([MediaTransport]) — que reescrevem o toggle para NEXT quando o
 * zumbi esta presente: o unico comando com evidencia de campo de
 * ressuscitar a reproducao.
 *
 * O veredito e preguicoso — medido no instante do toque do usuario.
 * As transicoes do veredito vao para o field log com posicao/duracao:
 * a rodada de campo discrimina se a duracao chega sempre pelo AVRCP e
 * se a cadencia de posicoes do player e como a da amostra original.
 */
@Singleton
class EndOfTrackZombieDetector
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val policy = EndOfTrackZombiePolicy()

        @Volatile
        private var lastVerdict = false

        fun observe(
            positionMs: Long,
            durationMs: Long,
            isPlaying: Boolean,
        ) {
            policy.observe(positionMs, durationMs, isPlaying, SystemClock.elapsedRealtime())
            // Avalia ja no poll: a transicao vai ao log mesmo sem toque
            // do usuario — evidencia de campo tanto da deteccao quanto
            // de falsos positivos que se autocorrigem (veredito que
            // abre e fecha sozinho).
            evaluate()
        }

        /** Sessao morreu ou nao ha selecionada: esquece qualquer veredito. */
        fun reset() {
            policy.observe(0L, 0L, false, SystemClock.elapsedRealtime())
            lastVerdict = false
        }

        /** true se o zumbi de fim de faixa esta presente neste instante. */
        fun isZombie(): Boolean = evaluate()

        private fun evaluate(): Boolean {
            val verdict = policy.isZombie(SystemClock.elapsedRealtime())
            if (verdict != lastVerdict) {
                lastVerdict = verdict
                val (pos, dur, since) = policy.debugSnapshot()
                FieldLog.log(
                    context,
                    TAG,
                    "zumbi fim-de-faixa ${if (verdict) "DETECTADO" else "encerrou"}: " +
                        "pos=$pos dur=$dur congeladoDesde=$since",
                )
            }
            return verdict
        }

        private companion object {
            const val TAG = "AvrcpMedia"
        }
    }
