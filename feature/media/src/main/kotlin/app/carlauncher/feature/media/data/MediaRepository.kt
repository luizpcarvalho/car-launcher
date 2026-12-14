package app.carlauncher.feature.media.data

import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import app.carlauncher.core.common.media.MediaAccessPolicy
import app.carlauncher.core.common.media.MediaPlayState
import app.carlauncher.core.common.media.MediaSessionSelector
import app.carlauncher.core.common.media.MediaSessionSnapshot
import app.carlauncher.core.common.media.PlaybackPosition
import app.carlauncher.core.common.media.playbackPositionMs
import app.carlauncher.feature.media.MediaAction
import app.carlauncher.feature.media.MediaInfo
import app.carlauncher.feature.media.MediaUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fonte unica de estado de midia (Etapa 3, tarefa 3.2): combina as sessoes
 * do [MediaSessionRegistry] com a regra de selecao de
 * [MediaSessionSelector] e expoe [MediaUiState] para o card e o player.
 *
 * Os callbacks de sessao chegam na thread principal; a carga de capa vai
 * para IO dentro de [AlbumArtLoader].
 */
@Singleton
class MediaRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val registry: MediaSessionRegistry,
        private val albumArtLoader: AlbumArtLoader,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private var lastActivePackage: String? = null
        private var lastSignature: String? = null

        private val _uiState = MutableStateFlow<MediaUiState>(MediaUiState.Empty)
        val uiState: StateFlow<MediaUiState> = _uiState.asStateFlow()

        init {
            MediaBroadcastSniffer.start(context)
            registry.start()
            scope.launch {
                registry.sessions.collectLatest { sessions -> rebuild(sessions) }
            }
            scope.launch {
                registry.updates.collectLatest { rebuild(registry.sessions.value) }
            }
            scope.launch {
                // A sessao AVRCP e remota: a ROM pode atrasar ou perder
                // callbacks de PlaybackState (bug de campo — o card
                // ficava em PLAYING por segundos apos pause no celular).
                // Releitura periodica limita a dessincronia e ainda
                // corrige a deriva da posicao estimada.
                while (true) {
                    delay(POLL_INTERVAL_MS)
                    if (_uiState.value is MediaUiState.Active) {
                        rebuild(registry.sessions.value)
                    }
                }
            }
        }

        /** Forca releitura das sessoes (ex.: botao "ativar" ou abertura de tela). */
        fun refresh() = registry.refresh()

        private suspend fun rebuild(sessions: List<MediaController>) {
            // Leituras binder (Settings.Secure, playbackState/metadata dos
            // controllers) fora da main — Sprint 2.4.
            val hasAccess = withContext(Dispatchers.IO) { registry.hasNotificationAccess() }
            // null (provider indisponivel no boot) e otimista: o card
            // fica no estado "Desconhecido" em vez de piscar
            // PermissionMissing; so nega quando a leitura e definitiva.
            if (MediaAccessPolicy.requiresNotificationAccess(hasAccess != false, sessions.isNotEmpty())) {
                if (_uiState.value !is MediaUiState.PermissionMissing) {
                    Timber.w(
                        "MediaRepository: PermissionMissing emitido " +
                            "(hasAccess=$hasAccess, sessions=${sessions.size})",
                    )
                }
                _uiState.value = MediaUiState.PermissionMissing
                return
            }
            val snapshots =
                withContext(Dispatchers.IO) {
                    sessions.map { controller ->
                        MediaSessionSnapshot(
                            packageName = controller.packageName,
                            playState = controller.playbackState.toMediaPlayState(),
                            hasMetadata =
                                controller.metadata
                                    ?.getString(MediaMetadata.METADATA_KEY_TITLE)
                                    ?.isNotBlank() == true,
                        )
                    }
                }
            val selected = MediaSessionSelector.selectActive(snapshots, lastActivePackage)
            // Diagnostico de campo: registra a assinatura das sessoes so
            // quando muda — evidencia sessoes duplicadas/zumbis e a
            // sessao efetivamente escolhida para o card.
            val signature =
                snapshots.joinToString(",") {
                    "${it.packageName}:${it.playState}"
                } + "->${selected ?: "-"}"
            if (signature != lastSignature) {
                lastSignature = signature
                Timber.d("MediaRepository: sessoes=%s", signature)
            }
            val controller =
                selected?.let { pkg -> sessions.firstOrNull { it.packageName == pkg } }
            if (controller == null) {
                lastActivePackage = null
                lastSignature = null
                _uiState.value = MediaUiState.Empty
                return
            }
            lastActivePackage = controller.packageName
            _uiState.value = MediaUiState.Active(buildMediaInfo(controller))
        }

        private suspend fun buildMediaInfo(controller: MediaController): MediaInfo =
            // metadata/playbackState/packageManager sao binder; album art
            // pode decodificar imagem — tudo fora da main (Sprint 2.4).
            withContext(Dispatchers.IO) {
                val metadata = controller.metadata
                val playback = controller.playbackState
                val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                val nowElapsed = SystemClock.elapsedRealtime()
                val isPlaying = playback.toMediaPlayState().isAdvancing
                MediaInfo(
                    packageName = controller.packageName,
                    appLabel = appLabel(controller.packageName),
                    title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
                    artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
                    album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM),
                    durationMs = durationMs,
                    positionMs =
                        playbackPositionMs(
                            PlaybackPosition(
                                positionMs = playback?.position ?: 0L,
                                lastUpdateElapsedMs = playback?.lastPositionUpdateTime ?: nowElapsed,
                                playbackSpeed = playback?.playbackSpeed ?: 1f,
                                isPlaying = isPlaying,
                                durationMs = durationMs,
                            ),
                            nowElapsedMs = nowElapsed,
                        ),
                    positionUpdatedAtElapsedMs = nowElapsed,
                    playbackSpeed = playback?.playbackSpeed ?: 1f,
                    isPlaying = isPlaying,
                    supportedActions = playback.toMediaActions(),
                    cover = albumArtLoader.load(metadata),
                )
            }

        private fun appLabel(packageName: String): String =
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)

        // ---- Controles de transporte (tarefa 3.4) ----

        private fun activeController(): MediaController? {
            val pkg = (_uiState.value as? MediaUiState.Active)?.info?.packageName ?: return null
            return registry.sessions.value.firstOrNull { it.packageName == pkg }
        }

        /** Acoes de transporte delegadas ao controller ativo. */
        val transport = MediaTransport { activeController() }

        /** Abre o app de origem da midia (toque na capa, tarefa 3.6). */
        fun openSourceApp() {
            val pkg = (_uiState.value as? MediaUiState.Active)?.info?.packageName ?: return
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
            runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Timber.w(it, "Falha ao abrir app de midia %s", pkg) }
        }

        /** Comando adb equivalente a tela de acesso (fallback da tarefa 3.7). */
        fun listenerAdbCommand(): String =
            "adb shell cmd notification allow_listener ${registry.listenerComponent.flattenToString()}"

        private companion object {
            const val POLL_INTERVAL_MS = 2_000L
        }
    }

private fun PlaybackState?.toMediaPlayState(): MediaPlayState =
    when (this?.state) {
        PlaybackState.STATE_NONE -> MediaPlayState.Stopped
        PlaybackState.STATE_STOPPED -> MediaPlayState.Stopped
        PlaybackState.STATE_PAUSED -> MediaPlayState.Paused
        PlaybackState.STATE_PLAYING -> MediaPlayState.Playing
        PlaybackState.STATE_BUFFERING -> MediaPlayState.Buffering
        PlaybackState.STATE_FAST_FORWARDING ->
            MediaPlayState.FastForwarding
        PlaybackState.STATE_REWINDING -> MediaPlayState.Rewinding
        PlaybackState.STATE_ERROR -> MediaPlayState.Error
        else -> MediaPlayState.Unknown
    }

private val MediaPlayState.isAdvancing: Boolean
    get() =
        this == MediaPlayState.Playing ||
            this == MediaPlayState.FastForwarding ||
            this == MediaPlayState.Rewinding

private fun PlaybackState?.toMediaActions(): Set<MediaAction> {
    val actions = this?.actions ?: return emptySet()
    val result = mutableSetOf<MediaAction>()
    if ((actions and PlaybackState.ACTION_PLAY) != 0L ||
        (actions and PlaybackState.ACTION_PAUSE) != 0L ||
        (actions and PlaybackState.ACTION_PLAY_PAUSE) != 0L
    ) {
        result += MediaAction.PLAY_PAUSE
    }
    if ((actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L) result += MediaAction.NEXT
    if ((actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L) result += MediaAction.PREVIOUS
    if ((actions and PlaybackState.ACTION_SEEK_TO) != 0L) result += MediaAction.SEEK
    if ((actions and PlaybackState.ACTION_FAST_FORWARD) != 0L) result += MediaAction.SKIP_FORWARD
    if ((actions and PlaybackState.ACTION_REWIND) != 0L) result += MediaAction.SKIP_BACK
    return result
}
