package app.carlauncher.feature.media.data

import android.content.Context
import org.json.JSONObject
import timber.log.Timber

/**
 * Ultima faixa conhecida por dispositivo Bluetooth (ADR 0023).
 *
 * Na TS18 o espelho AVRCP nunca expoe o titulo real — nem pelo metadado
 * direto nem pela fila now-playing, que carrega o placeholder
 * "Not Provided" dentro dos proprios itens (logs-test13). O unico
 * canal que resta para o card nao nascer vazio e lembrar o que este
 * telefone tocava da ultima vez em que os metadados fluiram.
 *
 * Contrato de uso — display apenas:
 * - NUNCA alimenta legitimidade, baseline de troca de faixa, detector
 *   de zumbi ou qualquer decisao de transporte: o dado e potencialmente
 *   velho (o usuario pode ter trocado de musica longe do carro) e
 *   decisoes com dado inventado sao o pecado capital do projeto;
 * - e substituido na hora em que qualquer metadado real chega;
 * - capa nao e persistida (bitmap) — so texto e duracao.
 *
 * Persistencia: SharedPreferences, um JSON por chave de dispositivo
 * (ver [BtDeviceIdentity]), no maximo [MAX_DEVICES] entradas — as mais
 * recentes. Todo o acesso acontece em Dispatchers.IO pelos chamadores.
 */
internal class LastTrackStore(
    context: Context,
) {
    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class LastTrack(
        val title: String,
        val artist: String?,
        val album: String?,
        val durationMs: Long,
        val savedAtMs: Long,
    )

    fun load(deviceKey: String): LastTrack? =
        runCatching {
            val raw = prefs.getString(entryKey(deviceKey), null) ?: return null
            val json = JSONObject(raw)
            LastTrack(
                title = json.getString(KEY_TITLE),
                artist = json.optString(KEY_ARTIST).ifEmpty { null },
                album = json.optString(KEY_ALBUM).ifEmpty { null },
                durationMs = json.optLong(KEY_DURATION_MS, 0L),
                savedAtMs = json.optLong(KEY_SAVED_AT, 0L),
            )
        }.onFailure {
            Timber.w(it, "LastTrackStore: load falhou para %s", deviceKey)
        }.getOrNull()

    /**
     * Grava a faixa se a assinatura mudou desde o ultimo save — chamado
     * a cada observacao de metadado util, mas so escreve em troca real
     * de faixa/dispositivo.
     */
    fun saveIfChanged(
        deviceKey: String,
        title: String,
        artist: String?,
        album: String?,
        durationMs: Long,
    ) {
        val nowMs = System.currentTimeMillis()
        runCatching {
            val signature = "$deviceKey|$title|$artist|$durationMs"
            if (prefs.getString(KEY_LAST_SIGNATURE, null) == signature) return
            val entry =
                JSONObject()
                    .put(KEY_TITLE, title)
                    .put(KEY_ARTIST, artist.orEmpty())
                    .put(KEY_ALBUM, album.orEmpty())
                    .put(KEY_DURATION_MS, durationMs)
                    .put(KEY_SAVED_AT, nowMs)
                    .toString()
            val recency =
                (
                    prefs
                        .getString(KEY_RECENCY, null)
                        .orEmpty()
                        .split(',')
                        .filter { it.isNotEmpty() && it != deviceKey } + deviceKey
                ).takeLast(MAX_DEVICES)
            val editor =
                prefs
                    .edit()
                    .putString(entryKey(deviceKey), entry)
                    .putString(KEY_LAST_SIGNATURE, signature)
                    .putString(KEY_RECENCY, recency.joinToString(","))
            // Expurgo: entradas de dispositivos fora da janela de
            // recencia sao removidas para o arquivo nao crescer sem
            // bound em familias multi-pareadas.
            val survivors = recency.toSet()
            prefs.all.keys
                .filter { it.startsWith(ENTRY_PREFIX) && it.removePrefix(ENTRY_PREFIX) !in survivors }
                .forEach { editor.remove(it) }
            editor.apply()
        }.onFailure {
            Timber.w(it, "LastTrackStore: save falhou")
        }
    }

    private fun entryKey(deviceKey: String) = "$ENTRY_PREFIX$deviceKey"

    private companion object {
        const val PREFS_NAME = "last_track_store"
        const val ENTRY_PREFIX = "t_"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_ALBUM = "album"
        const val KEY_DURATION_MS = "duration_ms"
        const val KEY_SAVED_AT = "saved_at"
        const val KEY_LAST_SIGNATURE = "last_signature"
        const val KEY_RECENCY = "recency"
        const val MAX_DEVICES = 8
    }
}
