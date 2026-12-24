package app.carlauncher.feature.media.data

import android.content.Context
import android.os.SystemClock
import app.carlauncher.core.common.media.EndOfTrackZombiePolicy
import app.carlauncher.core.common.media.ZombieAutoRemedyPolicy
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
 * Desde o ADR 0019 tambem alimenta a histerese da remediacao autonoma
 * ([ZombieAutoRemedyPolicy]): veredito sustentado autoriza UM NEXT sem
 * toque por episodio, consumido pelo [MediaRepository]; gestos manuais
 * de remediacao suprimem a autonomia do episodio
 * ([notifyManualRemediation]).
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
        private val autoRemedy = ZombieAutoRemedyPolicy()

        @Volatile
        private var lastVerdict = false

        @Volatile
        private var autoRemedyFirePending = false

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
            autoRemedy.reset()
            autoRemedyFirePending = false
            lastVerdict = false
        }

        /** true se o zumbi de fim de faixa esta presente neste instante. */
        fun isZombie(): Boolean = evaluate()

        /**
         * O usuario remedia o episodio com as proprias maos — toggle
         * reescrito para NEXT no volante ou no card. A autonomia se cala
         * neste episodio: sem a supressao o NEXT autonomo sairia no poll
         * seguinte, colado no manual em propagacao — pulo duplo.
         */
        fun notifyManualRemediation() {
            autoRemedy.suppressEpisode()
            autoRemedyFirePending = false
        }

        /**
         * Remediacao autonoma (ADR 0019): true uma unica vez quando a
         * histerese da [ZombieAutoRemedyPolicy] completa — o consumidor
         * (MediaRepository) dispara o NEXT no controller ativo. O veredito
         * que autoriza esta presente no instante da decisao, avaliado
         * sobre a observacao crua mais recente: e a re-verificacao do
         * disparo por construcao.
         */
        fun consumeAutoRemedyFire(): Boolean {
            val pending = autoRemedyFirePending
            autoRemedyFirePending = false
            return pending
        }

        private fun evaluate(): Boolean {
            val nowElapsedMs = SystemClock.elapsedRealtime()
            val verdict = policy.isZombie(nowElapsedMs)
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
            if (autoRemedy.observe(verdict, nowElapsedMs)) {
                autoRemedyFirePending = true
                val (pos, dur, since) = policy.debugSnapshot()
                FieldLog.log(
                    context,
                    TAG,
                    "zumbi: histerese completa, NEXT autonomo autorizado " +
                        "(pos=$pos dur=$dur congeladoDesde=$since)",
                )
            }
            return verdict
        }

        private companion object {
            const val TAG = "AvrcpMedia"
        }
    }
