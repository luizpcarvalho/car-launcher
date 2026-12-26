package app.carlauncher.feature.media.data

import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import app.carlauncher.core.common.media.MediaAccessPolicy
import app.carlauncher.core.common.media.MediaInterruptionEvents
import app.carlauncher.core.common.media.MediaPlayState
import app.carlauncher.core.common.media.MediaPlaybackMirror
import app.carlauncher.core.common.media.MediaSessionSelector
import app.carlauncher.core.common.media.MediaSessionSnapshot
import app.carlauncher.core.common.media.NotificationAccessTrust
import app.carlauncher.core.common.media.PlaybackPosition
import app.carlauncher.core.common.media.isUsefulMediaTitle
import app.carlauncher.core.common.media.playbackPositionMs
import app.carlauncher.core.data.prefs.MediaPreferences
import app.carlauncher.core.ui.debug.FieldLog
import app.carlauncher.feature.media.MediaAction
import app.carlauncher.feature.media.MediaInfo
import app.carlauncher.feature.media.MediaUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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
@Suppress("LongParameterList", "TooManyFunctions") // colaboradores coesos da fonte unica de midia
class MediaRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val registry: MediaSessionRegistry,
        private val albumArtLoader: AlbumArtLoader,
        private val mediaShield: MediaShieldController,
        private val mediaPreferences: MediaPreferences,
        private val zombieDetector: EndOfTrackZombieDetector,
        private val queueFallback: NowPlayingQueueFallback,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private var lastActivePackage: String? = null
        private var lastSignature: String? = null
        private val lastQueueEvidenceSigs = mutableMapOf<String, String>()
        private var accessTrust = NotificationAccessTrust.State()

        /** Cache da ultima faixa por dispositivo BT (ADR 0023) — display apenas. */
        private val lastTrackStore = LastTrackStore(context)
        private val btDeviceIdentity = BtDeviceIdentity(context)
        private var lastPersistedEvidenceSig: String? = null

        private val _uiState = MutableStateFlow<MediaUiState>(MediaUiState.Empty)
        val uiState: StateFlow<MediaUiState> = _uiState.asStateFlow()

        /** Cache local da preferencia "retomar musica ao conectar BT". */
        private var btAutoPlay = false

        /** Cache local do kill-switch de vinculacao de audio (ADR 0024). */
        private var audioBindingEnabled = true

        private val resumeGuard =
            MediaResumeGuardController(
                context = context,
                scope = scope,
                currentInfo = { (_uiState.value as? MediaUiState.Active)?.info },
                activeController = { activeController() },
                shieldActive = { mediaShield.isActive },
                lastLegitimateKeyAtElapsedMs = { mediaShield.lastEffectfulProxyAtElapsedMs },
                btAutoPlay = { btAutoPlay },
                audioBindingEnabled = { audioBindingEnabled },
            )

        init {
            MediaBroadcastSniffer.start(context)
            registry.start()
            MediaInterruptionEvents.registerListener(resumeGuard::onInterruptionEvent)
            scope.launch {
                mediaPreferences.btAutoPlay.collect { btAutoPlay = it }
            }
            scope.launch {
                mediaPreferences.audioBindingEnabled.collect { audioBindingEnabled = it }
            }
            // Sessao-escudo (ADR 0010): comportamento permanente do
            // sistema desde a promocao de 18/12 — validada em campo nas
            // rodadas logs-test8/10/11, todas as defesas de midia
            // (probe/wake suprimidos, play fantasma descartado, defesa
            // de boot, proxy das teclas reais) existem somente atraves
            // dela. Sem toggle: desligar seria abrir mao de tudo.
            mediaShield.start()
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
                //
                // O rebuild roda em QUALQUER estado, nao so Active: o
                // PermissionMissing precisa se autocorrigir quando a
                // leitura do settings se estabiliza (ou a permissao e
                // concedida) — antes ele era um estado terminal ate
                // alguma sessao aparecer, e o flash falso do boot
                // ficava preso na tela.
                //
                // Backoff ocioso: sem nenhuma sessao por varios ciclos
                // (tipico: celular longe do carro por dias), o poll
                // relaxa — os eventos (attach, callback, ACL) seguem
                // disparando rebuild imediato, o poll aqui e so a rede
                // de seguranca. PermissionMissing e Active mantem o
                // ritmo cheio: um espera autocorrecao, o outro corrige
                // deriva de posicao/dessincronia.
                var quietCycles = 0
                while (true) {
                    val idle =
                        quietCycles >= QUIET_CYCLES_FOR_BACKOFF &&
                            _uiState.value is MediaUiState.Empty
                    delay(if (idle) IDLE_POLL_INTERVAL_MS else POLL_INTERVAL_MS)
                    val sessions = registry.sessions.value
                    quietCycles =
                        if (sessions.isEmpty() && _uiState.value is MediaUiState.Empty) {
                            quietCycles + 1
                        } else {
                            0
                        }
                    rebuild(sessions)
                    val info = (_uiState.value as? MediaUiState.Active)?.info
                    progressSampler.sample(info, activeController())
                }
            }
        }

        /** Forca releitura das sessoes (ex.: botao "ativar" ou abertura de tela). */
        fun refresh() = registry.refresh()

        /**
         * Rebuild protegido: excecao de binder/transiente NUNCA pode
         * escapar — ela mataria a coroutine coletora (poll ou updates)
         * e congelaria o card de midia pelo resto do processo.
         */
        private suspend fun rebuild(sessions: List<MediaController>) {
            try {
                rebuildUnsafe(sessions)
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Timber.w(e, "MediaRepository: rebuild falhou")
            }
        }

        private suspend fun rebuildUnsafe(sessions: List<MediaController>) {
            // Leituras binder (Settings.Secure, playbackState/metadata dos
            // controllers) fora da main — Sprint 2.4.
            val hasAccess = withContext(Dispatchers.IO) { registry.hasNotificationAccess() }
            // Ceticismo com negativas: o settings e re-escrito
            // incrementalmente no boot e uma leitura azarada ve a lista
            // sem o nosso listener — falso negativo definitivo. So
            // negativas CONSECUTIVAS suficientes exibem o aviso
            // (NotificationAccessTrust); null segue otimista.
            val (newTrust, trusted) = NotificationAccessTrust.evaluate(accessTrust, hasAccess)
            accessTrust = newTrust
            if (MediaAccessPolicy.requiresNotificationAccess(trusted, sessions.isNotEmpty())) {
                if (_uiState.value !is MediaUiState.PermissionMissing) {
                    Timber.w(
                        "MediaRepository: PermissionMissing emitido " +
                            "(hasAccess=$hasAccess, sessions=${sessions.size})",
                    )
                }
                _uiState.value = MediaUiState.PermissionMissing
            } else {
                val snapshots =
                    withContext(Dispatchers.IO) {
                        sessions.map { controller -> buildSnapshot(controller) }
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
                    MediaPlaybackMirror.update(isPlaying = false)
                    // Sem sessao selecionada nao ha o que remediar — sem
                    // o reset, um veredito zumbi velho sobreviveria a
                    // morte da sessao e contaminaria o play/pause de uma
                    // sessao futura.
                    zombieDetector.reset()
                    // Baseline de legitimidade e intra-sessao (ADR 0020):
                    // sem o reset, um baseline de ciclo de ignicao
                    // anterior auto-legitimaria o fantasma no connect.
                    resumeGuard.onSessionLost()
                } else {
                    lastActivePackage = controller.packageName
                    val newInfo = buildMediaInfo(controller)
                    MediaPlaybackMirror.update(isPlaying = newInfo.isPlaying)
                    resumeGuard.enforce(controller, newInfo)
                    if (zombieDetector.consumeAutoRemedyFire()) {
                        fireAutonomousZombieNext(controller)
                    }
                    // Dedupe semantica: o poll de 2 s existe para cobrir
                    // callbacks perdidos e corrigir deriva de posicao — nao
                    // para recompor o card quando nada mudou. Se o conteudo e
                    // identico e a posicao lida bate com a extrapolacao local
                    // (drift abaixo da tolerancia), a emissao e pulada: a UI
                    // ja interpola o progresso sozinha. Posicao congelada
                    // (pausado) nunca recompoe; seeks e dessincronias reais
                    // excedem a tolerancia e emitem normalmente.
                    val currentInfo = (_uiState.value as? MediaUiState.Active)?.info
                    val stale =
                        currentInfo == null ||
                            !currentInfo.contentEquals(newInfo) ||
                            driftExceeded(currentInfo, newInfo)
                    if (stale) {
                        _uiState.value = MediaUiState.Active(newInfo)
                    }
                }
            }
        }

        /**
         * Ultimo fallback de display do cache por dispositivo (ADR 0023):
         * nesta ROM o titulo real nao passa nem pelo metadado nem pela
         * fila — o card nasceria vazio em toda reconexao. Usado SOMENTE
         * quando nem direto nem fila trazem titulo util, e nunca alimenta
         * legitimidade/zumbi/transporte: dado potencialmente velho nao
         * pode decidir nada. A evidencia throttled registra cada uso no
         * field-debug.
         */
        private fun resolvePersistedTrack(
            deviceKey: String,
            directUseful: Boolean,
            queueTitle: String?,
        ): LastTrackStore.LastTrack? {
            val persisted =
                if (!directUseful && queueTitle == null) {
                    lastTrackStore.load(deviceKey)
                } else {
                    null
                }
            if (persisted != null) {
                val sig = "$deviceKey|${persisted.title}"
                if (sig != lastPersistedEvidenceSig) {
                    lastPersistedEvidenceSig = sig
                    FieldLog.log(
                        context,
                        TAG,
                        "cache ultima faixa: exibindo '${persisted.title}' dev=$deviceKey",
                    )
                }
            } else {
                lastPersistedEvidenceSig = null
            }
            return persisted
        }

        /**
         * Foto de uma sessao para o seletor (roda em IO). Leituras binder
         * de estado/metadados mais a evidencia throttled do canal de
         * browse — a decisao definitiva de que esta ROM nao expoe titulo
         * real na fila saiu daqui (logs-test13).
         */
        private fun buildSnapshot(controller: MediaController): MediaSessionSnapshot {
            val playback = controller.playbackState
            val directTitle =
                controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val directUseful = isUsefulMediaTitle(directTitle)
            var fallbackItem: MediaSession.QueueItem? = null
            if (!directUseful) {
                val reading = queueFallback.read(controller, playback)
                fallbackItem = reading.item
                // Evidencia de campo do canal de browse — decide
                // definitivamente se a fila traz titulos reais. Throttle
                // por assinatura e por pacote: o poll roda a cada 2 s e
                // pode haver mais de uma sessao.
                val pkg = controller.packageName
                if (reading.evidence != lastQueueEvidenceSigs[pkg]) {
                    lastQueueEvidenceSigs[pkg] = reading.evidence
                    FieldLog.log(
                        context,
                        TAG,
                        "fila np: ${reading.evidence} direto=${directTitle ?: "null"}",
                    )
                }
            }
            return MediaSessionSnapshot(
                packageName = controller.packageName,
                playState = playback.toMediaPlayState(),
                hasMetadata =
                    directUseful ||
                        fallbackItem != null ||
                        lastTrackStore.load(btDeviceIdentity.currentDeviceKey()) != null,
                canPlay = playback.hasPlayAction(),
            )
        }

        /** Mesma faixa/estado/controles/capa — ignora os campos de tempo. */
        private fun MediaInfo.contentEquals(other: MediaInfo): Boolean =
            packageName == other.packageName &&
                title == other.title &&
                artist == other.artist &&
                album == other.album &&
                durationMs == other.durationMs &&
                isPlaying == other.isPlaying &&
                playbackSpeed == other.playbackSpeed &&
                supportedActions == other.supportedActions &&
                cover == other.cover

        /**
         * true quando a posicao lida diverge da extrapolacao do ultimo
         * estado emitido alem de [DRIFT_TOLERANCE_MS] — sinal de seek,
         * dessincronia da ROM ou velocidade errada; abaixo disso a
         * emissao seria redundante (a UI extrapola sozinha).
         */
        private fun driftExceeded(
            current: MediaInfo,
            new: MediaInfo,
        ): Boolean {
            val expectedMs =
                playbackPositionMs(
                    PlaybackPosition(
                        positionMs = current.positionMs,
                        lastUpdateElapsedMs = current.positionUpdatedAtElapsedMs,
                        playbackSpeed = current.playbackSpeed,
                        isPlaying = current.isPlaying,
                        durationMs = current.durationMs,
                    ),
                    nowElapsedMs = new.positionUpdatedAtElapsedMs,
                )
            return kotlin.math.abs(new.positionMs - expectedMs) > DRIFT_TOLERANCE_MS
        }

        /**
         * Remediacao autonoma do zumbi de fim de faixa (ADR 0019): a
         * histerese completou — a musica esta morta ha ~10-12 s sem
         * nenhum sinal de recuperacao. O NEXT e deliberado do sistema
         * mas a servico da intencao do usuario, que estava ouvindo
         * quando a interrupcao matou a faixa: cancelar o guarda impede
         * que as defesas pausem a retomada que o proprio NEXT produz.
         * Disparo unico por episodio, re-verificado no instante da
         * decisao pela propria histerese.
         */
        private fun fireAutonomousZombieNext(controller: MediaController) {
            resumeGuard.cancel(reason = "NEXT autonomo do zumbi")
            scope.launch(Dispatchers.IO) {
                val result = runCatching { controller.transportControls.skipToNext() }
                result.onSuccess {
                    FieldLog.log(
                        context,
                        TAG,
                        "zumbi: NEXT autonomo entregue para ${controller.packageName}",
                    )
                }
                result.onFailure { error ->
                    Timber.w(error, "MediaRepository: NEXT autonomo do zumbi falhou")
                    FieldLog.log(
                        context,
                        TAG,
                        "zumbi: NEXT autonomo falhou: ${error.message}",
                    )
                }
            }
        }

        /**
         * Leitura crua do espelho de uma sessao: metadados, estado e a
         * consulta a fila now-playing — tudo binder, antes de qualquer
         * fallback de display ou alimentacao de observadores.
         */
        private data class MirrorRead(
            val metadata: MediaMetadata?,
            val playback: PlaybackState?,
            val directTitle: String?,
            val directUseful: Boolean,
            val queueTitle: String?,
            val queueSubtitle: String?,
            val rawArtist: String?,
            val rawAlbum: String?,
            val rawDurationMs: Long,
            val isPlaying: Boolean,
        )

        private suspend fun buildMediaInfo(controller: MediaController): MediaInfo =
            // metadata/playbackState/packageManager sao binder; album art
            // pode decodificar imagem — tudo fora da main (Sprint 2.4).
            withContext(Dispatchers.IO) {
                val mirror = readMirror(controller)
                val nowElapsed = SystemClock.elapsedRealtime()
                val deviceKey = btDeviceIdentity.currentDeviceKey()
                if (mirror.directUseful && mirror.directTitle != null) {
                    lastTrackStore.saveIfChanged(
                        deviceKey = deviceKey,
                        title = mirror.directTitle,
                        artist = mirror.rawArtist,
                        album = mirror.rawAlbum,
                        durationMs = mirror.rawDurationMs,
                    )
                }
                val persisted =
                    resolvePersistedTrack(deviceKey, mirror.directUseful, mirror.queueTitle)
                feedObservers(controller, mirror, nowElapsed)
                assembleMediaInfo(controller, mirror, persisted, nowElapsed)
            }

        private fun readMirror(controller: MediaController): MirrorRead {
            val metadata = controller.metadata
            val playback = controller.playbackState
            val directTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val directUseful = isUsefulMediaTitle(directTitle)
            val fallback =
                if (directUseful) {
                    null
                } else {
                    queueFallback.read(controller, playback).item
                }
            // Titulo da fila so testemunha se for util — "Not Provided"
            // dentro do item (padrao desta ROM, logs-test13) e ausencia.
            return MirrorRead(
                metadata = metadata,
                playback = playback,
                directTitle = directTitle,
                directUseful = directUseful,
                queueTitle =
                    fallback
                        ?.description
                        ?.title
                        ?.toString()
                        ?.takeIf { isUsefulMediaTitle(it) },
                queueSubtitle = fallback?.description?.subtitle?.toString(),
                rawArtist =
                    metadata
                        ?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        ?.takeIf { isUsefulMediaTitle(it) },
                rawAlbum =
                    metadata
                        ?.getString(MediaMetadata.METADATA_KEY_ALBUM)
                        ?.takeIf { isUsefulMediaTitle(it) },
                rawDurationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
                isPlaying = playback.toMediaPlayState().isAdvancing,
            )
        }

        private fun feedObservers(
            controller: MediaController,
            mirror: MirrorRead,
            nowElapsed: Long,
        ) {
            // Canal de legitimidade phone-side (ADR 0020): alimentado
            // com dados GENUINOS do telefone — metadado direto ou fila
            // now-playing — JAMAIS o cache persistido, que e display
            // velho e corromperia o baseline de troca de faixa.
            resumeGuard.observeTrackIdentity(
                packageName = controller.packageName,
                title = if (mirror.directUseful) mirror.directTitle else mirror.queueTitle,
                artist = mirror.rawArtist ?: mirror.queueSubtitle,
                durationMs = mirror.rawDurationMs,
                nowElapsedMs = nowElapsed,
            )
            // Detector do zumbi de fim de faixa: alimentado com a
            // posicao CRUA do PlaybackState — a extrapolada da UI
            // avanca sozinha e esconderia o congelamento. A duracao
            // tambem e a crua: a persistida e display e poderia
            // posicionar a regiao de fim de faixa em lugar errado.
            zombieDetector.observe(
                positionMs = mirror.playback?.position ?: 0L,
                durationMs = mirror.rawDurationMs,
                isPlaying = mirror.isPlaying,
            )
        }

        private suspend fun assembleMediaInfo(
            controller: MediaController,
            mirror: MirrorRead,
            persisted: LastTrackStore.LastTrack?,
            nowElapsed: Long,
        ): MediaInfo {
            val displayDurationMs =
                if (mirror.rawDurationMs > 0L) mirror.rawDurationMs else persisted?.durationMs ?: 0L
            return MediaInfo(
                packageName = controller.packageName,
                appLabel = appLabel(controller.packageName),
                title =
                    when {
                        mirror.directUseful -> mirror.directTitle
                        mirror.queueTitle != null -> mirror.queueTitle
                        else -> persisted?.title
                    },
                artist = mirror.rawArtist ?: mirror.queueSubtitle ?: persisted?.artist,
                album = mirror.rawAlbum ?: persisted?.album,
                durationMs = displayDurationMs,
                positionMs =
                    playbackPositionMs(
                        PlaybackPosition(
                            positionMs = mirror.playback?.position ?: 0L,
                            lastUpdateElapsedMs = mirror.playback?.lastPositionUpdateTime ?: nowElapsed,
                            playbackSpeed = mirror.playback?.playbackSpeed ?: 1f,
                            isPlaying = mirror.isPlaying,
                            durationMs = displayDurationMs,
                        ),
                        nowElapsedMs = nowElapsed,
                    ),
                positionUpdatedAtElapsedMs = nowElapsed,
                playbackSpeed = mirror.playback?.playbackSpeed ?: 1f,
                isPlaying = mirror.isPlaying,
                supportedActions = mirror.playback.toMediaActions(),
                cover = albumArtLoader.load(mirror.metadata),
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

        private val progressSampler = PlaybackProgressSampler(context)

        /** Acoes de transporte delegadas ao controller ativo. */
        val transport =
            MediaTransport(
                activeController = { activeController() },
                isPlaying = {
                    (_uiState.value as? MediaUiState.Active)?.info?.isPlaying == true
                },
                onUserPlay = { resumeGuard.cancel() },
                isEndOfTrackZombie = zombieDetector::isZombie,
                onZombieRemediatedManually = zombieDetector::notifyManualRemediation,
            )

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
            const val TAG = "AvrcpMedia"
            const val POLL_INTERVAL_MS = 2_000L
            const val DRIFT_TOLERANCE_MS = 1_500L

            /** Poll ocioso: sem sessoes por tanto tempo, relaxa para este passo. */
            const val IDLE_POLL_INTERVAL_MS = 15_000L

            /** Ciclos vazios consecutivos antes do backoff (~1 min a 2 s). */
            const val QUIET_CYCLES_FOR_BACKOFF = 30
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

/** A sessao anuncia que um comando de play faria algo (ADR 0022). */
private fun PlaybackState?.hasPlayAction(): Boolean {
    val actions = this?.actions ?: return false
    return (actions and PlaybackState.ACTION_PLAY) != 0L ||
        (actions and PlaybackState.ACTION_PLAY_PAUSE) != 0L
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
