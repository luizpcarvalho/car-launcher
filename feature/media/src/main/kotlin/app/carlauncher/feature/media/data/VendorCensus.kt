package app.carlauncher.feature.media.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.carlauncher.core.ui.debug.FieldLog
import timber.log.Timber

/**
 * Censo de pacotes vendor relevantes (diagnostico da retomada fantasma —
 * ADR 0010). Roda uma vez por boot e grava no FieldLog quais componentes
 * do ecossistema da head unit existem nesta ROM e suas versoes.
 *
 * Motivacao: as APIs proprietarias documentadas pela comunidade variam
 * por geracao de firmware — a TS18 (UNISOC s9863a, Android 10) expoe a
 * sessao AVRCP via `com.android.bluetooth`, enquanto a T9 (T527,
 * Android 13) usa `com.tw.bt` + servico de comandos `com.tw.service.xt`.
 * Antes de investir em qualquer integracao vendor, precisamos saber o
 * que existe na unidade real.
 */
object VendorCensus {
    private val CANDIDATES =
        listOf(
            // Ecossistema Topway/DoFun (T9/TS10/TS18)
            "com.tw.bt",
            "com.tw.service",
            "com.tw.service.xt",
            "com.tw.radio",
            "com.tw.music",
            "com.dofun.variety",
            "com.dofun.carsetting",
            "com.ts.MainUI",
            // Clinkway/Autochips e Microntek/FYT (para referencia cruzada)
            "com.clw.btmusic",
            "com.microntek.bluetooth",
            "com.syu.bt",
            // Pilha BT padrao (dono da sessao AVRCP nesta ROM)
            "com.android.bluetooth",
            // Projetores e afins que tambem disputam midia/foco
            "com.google.android.projection.gearhead",
            "net.easyconn",
            "com.zjinnova.zlink",
        )

    @Volatile
    private var done = false

    /** Registra no FieldLog uma linha por pacote candidato. Idempotente por processo. */
    fun log(context: Context) {
        if (done) return
        done = true
        val pm = context.packageManager
        for (pkg in CANDIDATES) {
            val line =
                try {
                    val info =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getPackageInfo(pkg, 0)
                        }
                    @Suppress("DEPRECATION")
                    "$pkg PRESENTE v=${info.versionName} (${info.versionCode})"
                } catch (e: PackageManager.NameNotFoundException) {
                    Timber.v("VendorCensus: %s", e.message)
                    "$pkg ausente"
                }
            FieldLog.log(context, TAG, line)
        }
        Timber.d("VendorCensus concluido")
    }

    private const val TAG = "VendorCensus"
}
