package app.carlauncher.feature.map.organicmaps

import android.content.Context
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.sound.TtsPlayer
import app.organicmaps.sdk.util.Config
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.util.Locale

/**
 * Ponte entre a navegacao Organic Maps e o TTS do sistema (Opcao A —
 * qualquer engine instalada serve: Google, eSpeak, RHVoice etc.).
 *
 * O core nativo gera os anuncios de manobra localizados
 * ([Framework.nativeGenerateNotifications], incluindo pt-BR e nomes de
 * rua); [TtsPlayer] só fala o que recebe, cuidando de fila, audio focus
 * (abafa a midia) e volume. O idioma da fala e o do conteudo anunciado:
 * [TtsPlayer.setLanguage] liga o locale do engine ao codigo interno que
 * o core usa para montar as frases.
 *
 * Ciclo de vida: [attach] e idempotente e chamado por
 * [OrganicMapsRoute.attach]; o TTS inicializa assincrono e o estado
 * chega em [state]/[voiceEnabled]. Sem voz pt-BR instalada no Android,
 * o estado fica NEEDS_LANGUAGE/UNAVAILABLE e a navegacao segue so
 * visual (fallback do card de manobra).
 */
object OmTurnSpeaker {
    private val mutableState = MutableStateFlow(TtsPlayer.State.INITIALIZING)
    val state: StateFlow<TtsPlayer.State> = mutableState.asStateFlow()

    private val mutableVoiceEnabled = MutableStateFlow(false)
    val voiceEnabled: StateFlow<Boolean> = mutableVoiceEnabled.asStateFlow()

    @Volatile
    private var attached = false

    // Seleciona pt-BR uma vez por processo, quando o engine fica pronto.
    @Volatile
    private var languagePicked = false

    private val stateListener = Runnable { refreshState() }

    /** Registra o listener e inicializa o TTS. Idempotente. */
    @Synchronized
    fun attach(context: Context) {
        if (attached) return
        attached = true
        TtsPlayer.addStateChangedListener(stateListener)
        TtsPlayer.INSTANCE.initialize(context.applicationContext)
        refreshState()
        Timber.d("OM turn speaker attached")
    }

    /**
     * Chamado a cada tick do loop de navegacao (~1 Hz), ANTES de checar
     * `nativeIsRouteFinished` — mesma ordem do NavigationService oficial
     * do OM, para nao perder o anuncio da ultima manobra.
     *
     * Com a voz desligada ([TtsPlayer.setEnabled] →
     * `nativeEnableTurnNotifications(false)`) o core devolve array vazio
     * e nada e falado.
     */
    fun announceTurnNotifications() {
        // Engine TTS quebrada nao pode derrubar o loop de navegacao.
        runCatching {
            val notifications = Framework.nativeGenerateNotifications(Config.TTS.getAnnounceStreets())
            if (notifications == null) {
                Timber.d("OM TTS: sem anuncios (null)")
                return
            }
            if (notifications.isNotEmpty()) {
                Timber.i("OM TTS: %d anuncio(s): %s", notifications.size, notifications.contentToString())
                TtsPlayer.INSTANCE.playTurnNotifications(notifications)
            }
        }.onFailure { Timber.w(it, "OM TTS: anuncio falhou") }
    }

    /** Alterna a voz de navegacao (persistido em Config.TTS do OM). */
    fun toggleVoice() {
        val current = TtsPlayer.getState()
        if (!current.isReady) {
            Timber.w("TTS indisponivel ($current); toggle ignorado")
            return
        }
        TtsPlayer.setEnabled(!TtsPlayer.isEnabled())
        refreshState()
    }

    /** Interrompe a fala em andamento (fim/cancelamento de navegacao). */
    fun stop() {
        if (TtsPlayer.getState().isReady) {
            TtsPlayer.INSTANCE.stop()
        }
    }

    /** Fala um texto arbitrario (ex.: teste de voz nas configuracoes). */
    fun speak(text: String) {
        if (TtsPlayer.getState().isReady) {
            TtsPlayer.INSTANCE.speak(text)
        }
    }

    private fun refreshState() {
        val state = TtsPlayer.getState()
        if (mutableState.value != state) {
            Timber.i("TTS state: %s -> %s", mutableState.value, state)
        }
        mutableState.value = state
        mutableVoiceEnabled.value = state.isReady && TtsPlayer.isEnabled()
        if (state.isReady && !languagePicked) pickPortuguese()
    }

    /**
     * Prefere pt-BR; sem ela, qualquer voz pt baixada; sem pt, mantem o
     * default do engine (o estado NEEDS_LANGUAGE/UNAVAILABLE ja reflete
     * a falta de voz utilizavel para a UI).
     *
     * PRECISA rodar na main thread: `refreshLanguages()` e `setLanguage()`
     * chamam `nativeSetTurnNotificationsLocale`, que tem
     * `CHECK(CalledOnOriginalThread())` no core OM — outra thread = abort.
     *
     * Atalho: aparelho em pt ja recebe pt-BR por default do TtsPlayer —
     * pular o refreshLanguages evita ~50 setLanguage() binder na main.
     */
    private fun pickPortuguese() {
        // Marca ANTES de refreshLanguages: o SDK dispara
        // notifyStateChanged() durante a chamada, o que reentra neste
        // metodo via stateListener — sem a marca era recursao infinita
        // na main thread (ANR).
        languagePicked = true
        if (Locale.getDefault().language == "pt") return
        val languages =
            runCatching { TtsPlayer.INSTANCE.refreshLanguages() }
                .getOrElse {
                    Timber.w(it, "refreshLanguages falhou")
                    return
                }
        val alreadyPt = TtsPlayer.getSelectedLanguage(languages)?.locale?.language == "pt"
        val portuguese =
            if (alreadyPt) {
                null
            } else {
                languages.firstOrNull { it.downloaded && it.locale == Locale("pt", "BR") }
                    ?: languages.firstOrNull {
                        it.downloaded && it.locale.language == "pt"
                    }
            }
        when {
            alreadyPt -> Unit
            portuguese != null -> {
                TtsPlayer.INSTANCE.setLanguage(portuguese)
                Timber.i("TTS: voz ${portuguese.name} (${portuguese.internalCode}) selecionada")
            }
            else -> Timber.w("TTS: nenhuma voz pt-BR instalada no engine")
        }
    }
}
