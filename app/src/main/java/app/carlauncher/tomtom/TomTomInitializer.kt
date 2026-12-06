package app.carlauncher.tomtom

import android.content.Context
import app.carlauncher.BuildConfig
import com.tomtom.sdk.common.configuration.buildSdkConfiguration
import com.tomtom.sdk.init.TomTomSdk
import com.tomtom.sdk.telemetry.UserConsent
import timber.log.Timber

/**
 * Inicializacao unica do TomTom Maps & Navigation SDK (branch feat/tomtom-sdk,
 * plano docs/specs/task-tomtom-sdk-plan.md).
 *
 * - Telemetria sempre desligada ([UserConsent.TelemetryOff]) — RNF-05.
 * - Sem `regionStorePath` nesta fase: configuracao online-only. O fallback
 *   onboard (Sprint 1) passa a usar o overload com `regionStorePath`.
 * - API key vem de `local.properties` via `BuildConfig.TOMTOM_API_KEY`;
 *   vazia => init pulado (build/testes sem credencial continuam validos).
 *
 * Deve ser chamado fora da main thread (docs TomTom: init em worker thread).
 */
object TomTomInitializer {
    @Volatile
    var initialized: Boolean = false
        private set

    @Synchronized
    fun init(context: Context) {
        if (TomTomSdk.isInitialized) {
            initialized = true
            return
        }
        val apiKey = BuildConfig.TOMTOM_API_KEY
        if (apiKey.isBlank()) {
            Timber.w("TomTomInitializer: TOMTOM_API_KEY vazia — SDK nao inicializado")
            return
        }
        try {
            val configuration =
                buildSdkConfiguration(
                    context = context.applicationContext,
                    apiKey = apiKey,
                    telemetryUserConsent = { UserConsent.TelemetryOff },
                )
            TomTomSdk.initialize(context.applicationContext, configuration)
            initialized = true
            Timber.i("TomTomInitializer: TomTomSdk inicializado")
        } catch (t: Throwable) {
            // Nunca derrubar o app por causa do SDK de mapas.
            Timber.e(t, "TomTomInitializer: falha ao inicializar TomTomSdk")
        }
    }
}
