package app.carlauncher.feature.media.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostico temporario (builds debug): head units chinesas costumam
 * nao criar MediaSession para audio Bluetooth/A2DP — o app de musica so
 * publica sessao quando esta em foreground. Algumas ROMs, porem, transmitem
 * os metadados AVRCP por broadcasts proprietarios.
 *
 * Este sniffer registra um receiver dinamico para as actions candidatas
 * conhecidas (Microntek/SYU/TW e correlatas) e grava action + extras em
 * `<externalFilesDir>/media_broadcasts.log`, para identificarmos no
 * aparelho quais intents a ROM/player realmente emitem ao trocar de faixa.
 *
 * Ativacao: somente quando o app e debuggable (`FLAG_DEBUGGABLE`) — builds
 * release nao pagam custo nenhum.
 */
object MediaBroadcastSniffer {
    private const val FILE_NAME = "media_broadcasts.log"

    /**
     * Actions candidatas observadas em ROMs de head units chinesas
     * (Microntek/TS10/TS18, SYU, TW) mais o botao de midia padrao.
     * Nao e possivel escutar "todo broadcast" — a lista e o que temos.
     */
    private val CANDIDATE_ACTIONS =
        listOf(
            // Padrao Android
            Intent.ACTION_MEDIA_BUTTON,
            // Microntek (comum em TS10/TS18)
            "com.microntek.music.report",
            "com.microntek.btservice.music",
            "com.microntek.avrcp",
            // SYU
            "com.syu.bt.byavrcp",
            "com.syu.music.info",
            // TW
            "com.tw.bt.music.info",
            // MediaTek / genericos BT
            "com.mediatek.bluetooth.avrcp",
            "com.android.bluetooth.avrcp",
            "com.android.bluetooth.avrcp-controller",
            // FYT / outros vendors
            "com.fyt.btmusic.info",
            "com.fyt.music.report",
            "com.topway.music.info",
            "com.ts10.music.info",
            "com.ts18.music.info",
        )

    private var registered = false

    private val logThread by lazy {
        HandlerThread("media-sniffer").apply { start() }
    }
    private val logHandler by lazy { Handler(logThread.looper) }

    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var logFile: File? = null

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                log(intent)
            }
        }

    /** Registra o receiver; no-op fora de builds debuggable ou se ja ativo. */
    fun start(context: Context) {
        if (registered) return
        if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            return
        }
        logFile = context.getExternalFilesDir(null)?.resolve(FILE_NAME)
        val filter = IntentFilter().apply { CANDIDATE_ACTIONS.forEach(::addAction) }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
            registered = true
            Timber.d("MediaBroadcastSniffer ativo (${CANDIDATE_ACTIONS.size} actions)")
            // Marcador de partida: garante que o arquivo exista mesmo sem
            // nenhum broadcast — distingue "sniffer inativo" de "nenhuma
            // action candidata disparou".
            logFile?.let { file ->
                logHandler.post {
                    runCatching {
                        file.appendText(
                            "${dateFormat.format(Date())} === sniffer iniciado ===\n",
                        )
                    }
                }
            }
        }.onFailure { Timber.w(it, "MediaBroadcastSniffer: falha ao registrar") }
    }

    private fun log(intent: Intent) {
        val action = intent.action ?: return
        val extras =
            intent.extras?.let { bundle ->
                bundle.keySet().joinToString("; ") { key ->
                    runCatching { "$key=${bundle.get(key)}" }
                        .getOrElse { "$key=<erro>" }
                }
            } ?: ""
        val component = intent.component?.flattenToString() ?: "-"
        val line =
            "${dateFormat.format(Date())} action=$action component=$component extras=[$extras]\n"
        val file = logFile ?: return
        logHandler.post {
            runCatching { file.appendText(line) }
                .onFailure { Timber.w(it, "MediaBroadcastSniffer: falha ao gravar") }
        }
    }
}
