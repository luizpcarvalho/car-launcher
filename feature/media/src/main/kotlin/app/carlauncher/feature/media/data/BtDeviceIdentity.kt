package app.carlauncher.feature.media.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import app.carlauncher.core.ui.debug.FieldLog
import timber.log.Timber

/**
 * Identidade do telefone conectado para o cache de ultima faixa por
 * dispositivo (ADR 0023).
 *
 * O espelho AVRCP chega como `com.android.bluetooth` — o pacote nao
 * distingue QUAL telefone esta conectado. Esta ROM nao emite bordas
 * ACL (BtLinkMonitor nunca observou uma) e o broadcast vendor
 * `com.android.bt.connected` nao carrega extras — as fontes diretas de
 * identidade estao mortas. O que resta neste ambiente e a lista de
 * dispositivos pareados:
 *
 * - exatamente um pareado: e o telefone — chave estavel pelo MAC;
 * - zero ou varios pareados: ambiguo — cai no slot compartilhado
 *   `solo`, que atende a realidade de um unico telefone por carro ao
 *   custo de, na troca de telefone de uma familia multi-pareada,
 *   exibir a faixa do outro ate o metadado real chegar (custo
 *   visual temporario e autocorrigido — documentado no ADR).
 *
 * Refinamento pendente de campo: proxies de perfil (HEADSET/A2DP)
 * resolveriam a ambiguidade multi-pareada, mas exigem plumbing assincrono
 * de service-bind; a evidencia de campo decide se vale.
 */
internal class BtDeviceIdentity(
    private val context: Context,
) {
    private var cachedKey: String? = null
    private var cachedAtElapsedMs = 0L

    /** Chave do dispositivo atual: `mac:<endereco>` ou `solo`. */
    @SuppressLint("MissingPermission") // BLUETOOTH e install-time nesta API; ver abaixo
    fun currentDeviceKey(): String {
        val now = SystemClock.elapsedRealtime()
        cachedKey?.let { key ->
            if (now - cachedAtElapsedMs < CACHE_TTL_MS) return key
        }
        val key = resolveKey()
        if (key != cachedKey) {
            FieldLog.log(context, TAG, "identidade BT: $key")
        }
        cachedKey = key
        cachedAtElapsedMs = now
        return key
    }

    @SuppressLint("MissingPermission")
    private fun resolveKey(): String =
        runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val bonded = manager?.adapter?.bondedDevices.orEmpty()
            if (bonded.size == 1) {
                "mac:${bonded.first().address.uppercase()}"
            } else {
                SOLO_KEY
            }
        }.getOrElse { error ->
            // SecurityException em API 31+ sem BLUETOOTH_CONNECT concedida
            // — a unidade de campo e API 29, mas o fallback protege outros
            // dispositivos.
            Timber.w(error, "BtDeviceIdentity: bondedDevices falhou")
            SOLO_KEY
        }

    private companion object {
        const val TAG = "AvrcpMedia"
        const val SOLO_KEY = "solo"
        const val CACHE_TTL_MS = 60_000L
    }
}
