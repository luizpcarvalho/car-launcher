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
         * Vinculacao automatica do caminho de audio BT (ADR 0024):
         * quando true (padrao), todo PLAYING tolerado pelas defesas
         * recebe um play() de vinculacao — no-op para o telefone, mas
         * abre a saida de hardware do MCU — e episodios pausados pela
         * defesa que revelam troca de faixa sao retomados. Quando
         * false, o comportamento e exatamente o da era anterior: play
         * phone-side so sai mudo ate a primeira tecla manual.
         * Kill-switch de reversao em campo, documentado no ADR.
         */
        val audioBindingEnabled: Flow<Boolean> =
            context.mediaPreferencesDataStore.data.map {
                it[AUDIO_BINDING_KEY] ?: true
            }

        suspend fun setAudioBindingEnabled(value: Boolean) {
            context.mediaPreferencesDataStore.edit { it[AUDIO_BINDING_KEY] = value }
        }

        private companion object {
            val BT_AUTO_PLAY_KEY = booleanPreferencesKey("bt_auto_play")
            val AUDIO_BINDING_KEY = booleanPreferencesKey("audio_binding_enabled")
        }
    }
