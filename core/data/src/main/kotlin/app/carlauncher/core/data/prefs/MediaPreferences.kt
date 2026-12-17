package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.mediaPreferencesDataStore by preferencesDataStore(name = "media_preferences")

/**
 * Preferencias de midia (ADR 0010): comportamento do "wake" da sessao
 * Bluetooth/AVRCP na head unit.
 */
@Singleton
class MediaPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /**
         * Quando true, uma sessao AVRCP pausada recebe `play()` como wake —
         * a musica retoma sozinha ao conectar o Bluetooth. Quando false
         * (padrao), recebe `pause()`: registra a sessao sem iniciar o
         * audio; o som sai no primeiro play (volante ou card).
         */
        val btAutoPlay: Flow<Boolean> =
            context.mediaPreferencesDataStore.data.map {
                it[BT_AUTO_PLAY_KEY] ?: false
            }

        suspend fun setBtAutoPlay(value: Boolean) {
            context.mediaPreferencesDataStore.edit { it[BT_AUTO_PLAY_KEY] = value }
        }

        /**
         * Experimento A/B de campo (ADR 0010): quando true, o app NAO faz
         * bind no `MediaBrowserService` do `com.android.bluetooth` e passa
         * a observar a sessao AVRCP apenas por `getActiveSessions` — o
         * mesmo caminho passivo que o launcher de fabrica usa
         * (`com.dofun.variety` via NotifyService). Se as retomadas
         * fantasma sumirem nesse modo, o bind persistente e a condicao
         * que habilita o auto-resume da firmware; se continuarem, a causa
         * e independente do nosso acesso a midia.
         *
         * Efeito colateral esperado: a sessao BT pode demorar a aparecer
         * no card (ou so aparecer depois de o player de fabrica abrir).
         * Aplicado na proxima subida do processo.
         */
        val passiveMediaMode: Flow<Boolean> =
            context.mediaPreferencesDataStore.data.map {
                it[PASSIVE_MEDIA_MODE_KEY] ?: false
            }

        suspend fun setPassiveMediaMode(value: Boolean) {
            context.mediaPreferencesDataStore.edit { it[PASSIVE_MEDIA_MODE_KEY] = value }
        }

        /**
         * Experimento de campo (ADR 0010): sessao-escudo. Quando true,
         * o app cria uma `MediaSession` propria e uma reproducao
         * continua de zeros digitais (inaudivel) para se tornar a media
         * button session do sistema — as injecoes sinteticas de PLAY
         * da firmware (Home e boot) passam a cair na escudo, onde sao
         * identificadas pelo fingerprint (`eventTime == 0`) e
         * descartadas antes de virar passthrough AVRCP. Teclas reais
         * (volante/card) sao reemitidas por proxy a sessao BT.
         *
         * E o unico caminho conhecido para blip zero no retorno ao
         * Home — a arquitetura de pause reativo tem piso estrutural de
         * ~150-500 ms de reproducao fantasma. Hipotese central a
         * validar em campo: a titularidade e vencivel sem privilegio
         * de sistema (ver MediaShieldController).
         */
        val mediaShieldEnabled: Flow<Boolean> =
            context.mediaPreferencesDataStore.data.map {
                it[MEDIA_SHIELD_ENABLED_KEY] ?: false
            }

        suspend fun setMediaShieldEnabled(value: Boolean) {
            context.mediaPreferencesDataStore.edit { it[MEDIA_SHIELD_ENABLED_KEY] = value }
        }

        private companion object {
            val BT_AUTO_PLAY_KEY = booleanPreferencesKey("bt_auto_play")
            val PASSIVE_MEDIA_MODE_KEY = booleanPreferencesKey("passive_media_mode")
            val MEDIA_SHIELD_ENABLED_KEY = booleanPreferencesKey("media_shield_enabled")
        }
    }
