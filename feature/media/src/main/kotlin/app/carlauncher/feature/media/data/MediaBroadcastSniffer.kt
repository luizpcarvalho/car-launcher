package app.carlauncher.feature.media.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostico: head units chinesas costumam nao criar MediaSession para
 * audio Bluetooth/A2DP — o app de musica so publica sessao quando esta em
 * foreground. Algumas ROMs, porem, transmitem os metadados AVRCP por
 * broadcasts proprietarios.
 *
 * Este sniffer registra um receiver dinamico para as actions candidatas
 * conhecidas (Microntek/SYU/TW e correlatas) e grava action + extras em
 * `<externalFilesDir>/media_broadcasts.log` e no FieldLog, para
 * identificarmos no aparelho quais intents a ROM/player realmente emitem
 * — inclusive na investigacao da retomada fantasma (ADR 0010), onde um
 * broadcast vendor no instante do `PLAY` externo seria a evidencia
 * decisiva do mecanismo.
 *
 * Roda em release tambem: o custo e um receiver dinamico para ~25
 * actions raras — desprezivel — e a unidade de campo instala o APK
 * release, entao limitar a debug inviabilizaria a coleta.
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
            // Documentadas pelo projeto StradaOS (reverse engineering de
            // head units Topway/Clinkway): o player BT de fabrica responde
            // ID3 por broadcast e a conexao do celular tem aviso proprio.
            "com.unisound.intent.action.SEND_ID3_INFO",
            "com.android.bt.connected",
            // Canal AVRCP controller do proprio Android: em ROMs que o
            // emitem, traz MediaMetadata/PlaybackState sem bind nenhum.
            "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT",
            "android.bluetooth.avrcp-controller.profile.action.CONNECTION_STATE_CHANGED",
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
                log(context, intent)
            }
        }

    /** Registra o receiver; no-op se ja ativo. */
    fun start(context: Context) {
        if (registered) return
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

    private fun log(
        context: Context,
        intent: Intent,
    ) {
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
        logFile?.let { file ->
            logHandler.post {
                runCatching { file.appendText(line) }
                    .onFailure { Timber.w(it, "MediaBroadcastSniffer: falha ao gravar") }
            }
        }
        // Tambem no FieldLog: o arquivo separado raramente volta do campo
        // junto com o field-debug.log — broadcasts sao raros, o custo e
        // desprezivel, e ter tudo num arquivo so garante a evidencia.
        app.carlauncher.core.ui.debug.FieldLog.log(
            context,
            "MediaSniffer",
            "action=$action component=$component extras=[$extras]",
        )
    }
}
