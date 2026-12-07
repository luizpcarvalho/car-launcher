package app.carlauncher.feature.map.organicmaps

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.organicmaps.sdk.OrganicMaps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.io.IOException

/**
 * SPIKE (feat/organic-maps): dono unico do [OrganicMaps], seguindo o padrao
 * do exemplo oficial (sdk-android). A instancia e criada uma vez por
 * processo e vive no Application; a tela apenas observa [ready].
 */
object OrganicMapsRuntime {
    private var sdk: OrganicMaps? = null
    private val mutableReady = MutableStateFlow(false)
    private val mutableError = MutableStateFlow<String?>(null)

    val ready: StateFlow<Boolean> = mutableReady.asStateFlow()
    val error: StateFlow<String?> = mutableError.asStateFlow()

    @Synchronized
    fun get(context: Context): OrganicMaps {
        sdk?.let { return it }
        val app = context.applicationContext
        val info =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.getPackageInfo(
                    app.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.getPackageInfo(app.packageName, 0)
            }
        val versionCode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        return OrganicMaps(
            app,
            "carlauncher",
            app.packageName,
            versionCode.toInt(),
            info.versionName ?: "0",
        ).also { sdk = it }
    }

    /**
     * Init assincrono do core nativo; chamadas repetidas compartilham o
     * mesmo carregamento de mapas. Falha vira [error], nunca derruba o app.
     */
    @Synchronized
    fun initialize(context: Context) {
        if (mutableReady.value) return
        val om = get(context)
        try {
            om.init { mutableReady.value = true }
        } catch (e: IOException) {
            Timber.e(e, "OrganicMaps init falhou")
            mutableError.value = e.message
        }
    }
}
