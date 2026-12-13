package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.WakerProbeVariant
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
         * Variante do probe de wake AVRCP (experimento de campo, builds
         * debug). Default [WakerProbeVariant.PLAY_PAUSE_FIXED] — o
         * comportamento de producao.
         */
        val wakerProbeVariant: Flow<WakerProbeVariant> =
            context.mediaPreferencesDataStore.data.map {
                it[WAKER_PROBE_VARIANT_KEY]
                    ?.let { name -> WakerProbeVariant.entries.firstOrNull { v -> v.name == name } }
                    ?: WakerProbeVariant.PLAY_PAUSE_FIXED
            }

        suspend fun setWakerProbeVariant(value: WakerProbeVariant) {
            context.mediaPreferencesDataStore.edit {
                it[WAKER_PROBE_VARIANT_KEY] = value.name
            }
        }

        private companion object {
            val BT_AUTO_PLAY_KEY = booleanPreferencesKey("bt_auto_play")
            val WAKER_PROBE_VARIANT_KEY = stringPreferencesKey("waker_probe_variant")
        }
    }
