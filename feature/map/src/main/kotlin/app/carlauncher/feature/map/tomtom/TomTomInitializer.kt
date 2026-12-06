package app.carlauncher.feature.map.tomtom

import android.content.Context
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
 * - A API key e passada pelo app (`BuildConfig.TOMTOM_API_KEY`, de
 *   local.properties); vazia => init pulado e status DISABLED.
 *
 * Deve ser chamado fora da main thread (docs TomTom: init em worker thread).
 */
object TomTomInitializer {
    enum class Status { DISABLED, INITIALIZING, READY, FAILED }

    @Volatile
    var status: Status = Status.DISABLED
        private set

    val initialized: Boolean get() = status == Status.READY

    @Synchronized
    fun init(
        context: Context,
        apiKey: String,
    ) {
        when {
            TomTomSdk.isInitialized -> status = Status.READY
            status == Status.INITIALIZING || status == Status.READY -> Unit
            apiKey.isBlank() ->
                Timber.w("TomTomInitializer: API key vazia — SDK nao inicializado")
            else -> {
                status = Status.INITIALIZING
                // Nunca derrubar o app por causa do SDK de mapas.
                val result =
                    runCatching {
                        val configuration =
                            buildSdkConfiguration(
                                context = context.applicationContext,
                                apiKey = apiKey,
                                telemetryUserConsent = { UserConsent.TelemetryOff },
                            )
                        TomTomSdk.initialize(context.applicationContext, configuration)
                    }
                result.onSuccess {
                    status = Status.READY
                    Timber.i("TomTomInitializer: TomTomSdk inicializado")
                }
                result.onFailure {
                    status = Status.FAILED
                    Timber.e(it, "TomTomInitializer: falha ao inicializar TomTomSdk")
                }
            }
        }
    }
}
