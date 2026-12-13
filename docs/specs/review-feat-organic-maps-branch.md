# Review - Leitura geral da branch feat/organic-maps

- **Plano de referencia:** `docs/specs/task-car-launcher.md` (e ADRs `0009-organic-maps-unico-motor.md` e `0010-avrcp-mediasession-via-mediabrowser.md`)
- **Escopo revisado:** codebase completo atual da branch `feat/organic-maps` (`app`, `core:*`, `feature:*`)
- **Data:** 2026-12-11

## Hints for a reviewer

Esta revisao cobre o estado consolidado da branch `feat/organic-maps`, que substituiu o stack MapLibre/TomTom/Valhalla/Ferrostar pelo Organic Maps SDK unico (ADR 0009), adicionou sintese de voz pt-BR embarcada (`sherpa-onnx` + `piper-phonemize`), adotou `MediaBrowser` para AVRCP no media center da TS18 com `KeepAliveService` e `AvrcpAudioWaker` (ADR 0010), e trouxe gaveta de apps propria, picker de papel de parede via MediaStore/scan e favoritos de lugares. O foco aqui e apontar bugs latentes de runtime, features desconectadas entre camadas e lacunas de testes/conformidade em relacao ao plano.

## General

A arquitetura modular (`core:model` e `core:common` em JVM puro, `core:data`/`core:location`/`core:ui`, e `feature:*` desacoplados) esta bem preservada, e os mecanismos criticos de campo - contrato de `MapView` unico compartilhado (`OrganicMapsSurface`), lease de GPS por referencia, `CarDatabase` com migracoes e guards RNF-01/RNF-05 no Gradle - demonstram cuidado real com hardware de head unit.

Pontos transversais de atencao:

1. **Features com UI/preferencia mas sem ligacao ponta a ponta:** `UnitsPreferences` (`KMH`/`MPH`, `KM`/`MILE`) nao e consumida por nenhum card; `AppsScreen` nao expoe long-press para favoritar/ocultar nem existe dock na HOME, deixando `FavoriteAppDao`, `HiddenAppDao` (lado de ocultar) e `LauncherViewModel.dockApps` inacessiveis ao usuario.
2. **Alinhamento com o plano (`task-car-launcher.md`) e ADR 0009:** medidores (RF-06), clima `online` (RF-14), retomada pos-process-death (RF-12), rotas alternativas/evitar pedagio ou terra (RF-10) e modo passageiro / bloqueio de teclado em movimento (RNF-04 / AGENTS.md #12) nao estao implementados nesta branch; por outro lado, o TTS embarcado (`OmTurnSpeaker`) trouxe `espeak-ng-data` e `sherpa-onnx`/`piper-phonemize` sem atualizacao das licencas na tela Sobre (regra 11).
3. **Cobertura de testes nos modulos de feature:** enquanto `core:common` e `core:model` tem boa cobertura unitaria, `feature:map`, `feature:media`, `feature:dashboard`, `feature:navigation`, `feature:settings` e `core:data` possuem apenas `SmokeTest.kt` (alem de `LauncherViewModelTest` em `feature:launcher`), deixando maquinas de estado criticas (`AvrcpAudioWaker`, `OrganicMapsRuntime` mode machine, `WallpaperStore`, `SettingsBackup`, `PlaceFavoritesStore`) sem testes automatizados.

## Comments

**feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/data/IconPackManager.kt:141**

`readParser` le apenas eventos `XmlResourceParser.TEXT`, descartando todas as tags `START_TAG` e seus atributos. Como `appfilter.xml` define `<item component="..." drawable="..."/>` em atributos, pacotes de icones que colocam o arquivo em `res/xml/appfilter.xml` retornam string vazia e nunca casam nenhum icone (so `assets/appfilter.xml` funciona); vale reconstruir `<tag attr="val"/>` ao ler `START_TAG` (ou parsear os atributos direto no `XmlResourceParser`). Tambem vale mover `loadMap(pack)` na linha 72 para dentro de `Dispatchers.IO` e limpar `LauncherRepository.iconCache` quando `IconPackPreferences.selectedPackage` mudar.

**feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaRepository.kt:71**

`rebuild` retorna `MediaUiState.PermissionMissing` antes de checar `sessions` quando `hasNotificationAccess()` e falso. Como `AvrcpMediaBrowser` entrega o `MediaController` BT sem depender de notification access (ADR 0010), esse early return bloqueia o card de midia Bluetooth enquanto o usuario nao conceder acesso as notificacoes; sugiro so emitir `PermissionMissing` quando `!hasAccess && sessions.isEmpty()`.

**feature/media/src/main/kotlin/app/carlauncher/feature/media/data/AvrcpAudioWaker.kt:154**

`WakerStateStore` persiste o ultimo estado em `SharedPreferences` e so limpa em `onSessionGone()`. Se o carro desligar a ignicao sem desconectar o BT antes (ou o processo cair), na proxima partida a frio `seedFromPersisted` enxerga o estado da viagem anterior, marca `preexistingSession = true` / `probeSent = true` e suprime o probe de `PAUSED`/`STOPPED`; comparar um boot marker ou `SystemClock.elapsedRealtime()` menor que o salvo resolve distinguir restart de processo de reboot da unidade.

**feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsScreen.kt:299**

`gpxPicker.launch(GPX_MIME_TYPES)` chama `launch` direto em vez de `gpxPicker.launchSaf(GPX_MIME_TYPES, context)`. Na TS18 sem `DocumentsUI`, tocar em "Escolher arquivo GPX" dispara `ActivityNotFoundException` na main thread igual ao bug ja corrigido em `BackupSection`.

**app/src/main/java/app/carlauncher/ScreenPowerReceiver.kt:41**

O receiver escuta apenas `ACTION_SCREEN_OFF` e chama `locationSource.stop()`, sem tratar `ACTION_SCREEN_ON` e sem sincronizar `DashboardViewModel.active`. Se a tela apagar e acender com o launcher ainda em `ON_START`, `setActive(true)` retorna cedo por `this.active == active` e o velocimetro/gravador de viagem ficam sem GPS ate sair e voltar para a HOME; alem disso, o lease de `LocationHelper` do `OrganicMapsRuntime` nao e pausado no `SCREEN_OFF`.

**app/src/main/java/app/carlauncher/BootReceiver.kt:37**

`BootReceiver` mantem `PendingResult` (`goAsync()`) aberto durante `delay(delaySeconds)` + `delay(returnDelaySeconds)` (ate 60 s no maximo). Em Android moderno, segurar um broadcast receiver por mais de ~10 s dispara timeout/ANR de `BOOT_COMPLETED`; para atrasos de segundos, vale disparar uma coroutine no escopo de `CarLauncherApp` (ja garantido pelo `KeepAliveService`) ou `WorkManager`/`Handler` e chamar `pending.finish()` logo apos ler a configuracao.

**feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:69**

`SpeedContent` exibe `"$it km/h"` fixo e `DashboardViewModel.kt:60` multiplica `speedMps` por `3.6f` direto, ignorando `UnitsPreferences.speedUnit` (`KMH`/`MPH`) e `distanceUnit` (`KM`/`MILE`, tambem ignorada em `TripRecorder` e `AppearanceAndTrips`). Sugiro plugar `UnitsPreferences` no `DashboardViewModel` / `SettingsViewModel` (ou remover a secao de unidades se nao for usada).

**feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/AppsScreen.kt:125**

`AppCell` implementa apenas clique simples (`viewModel.launch(app)`): nao ha menu de pressao longa (`combinedClickable`) para `toggleFavorite` ou `setHidden`, nem chamada a `onBack()` ao abrir o app (ao contrario do comentario na linha 64). Como resultado, a secao "Apps ocultos" em Configuracoes nunca recebe itens e o dock de favoritos (`LauncherViewModel.dockApps`) nao tem UI.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsRegionsScreen.kt:70**

`MainActivity.kt:36` habilita `enableEdgeToEdge()`, mas `OrganicMapsRegionsScreen` usa `Surface(Modifier.fillMaxSize())` sem `systemBarsPadding()`/`statusBarsPadding()` (o mesmo ocorre nos overlays superiores de `OrganicMapsMapScreen.kt:134` e `175`). Em telas com barra de status/navegacao visivel, o cabecalho e os botoes superiores ficam sob as barras do sistema.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt:182**

`navInfoLoop()` roda `while (true)` a cada 1 s por toda a vida do processo apos o primeiro `attach()`, mesmo em `RouteState.Idle`, acordando a thread principal e consultando JNI/escrevendo `FieldLog` continuamente com o `KeepAliveService` ativo. Iniciar o job apenas quando `routeState` entra em `Navigating` e cancela-lo ao sair elimina esse polling ocioso.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRegions.kt:246**

Quando `dataVersionCode` ainda e `null` durante o startup, `installedItems` cai no fallback `ctx.getExternalFilesDir(null)` e percorre toda a arvore recursivamente, incluindo pastas antigas de mapas e `logs/`. Se dois diretorios de versao existirem no disco, `.mwm` obsoletos aparecem como regioes instaladas; melhor retornar `emptyList()` ate `ready` emitir e `dataVersionCode` estar resolvido.

**feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPersonalizationActions.kt:75**

`onBackupExport` e `onBackupImport` registram erros apenas com `Timber.w`, que nao tem tree em builds release. Se um arquivo JSON de backup for invalido ou falhar a escrita SAF, o usuario nao recebe nenhum aviso; aplicar o mesmo `Toast` ja usado em `onWallpaperPicked` evita falha silenciosa.

**feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaBroadcastSniffer.kt:66**

`HandlerThread("media-sniffer").apply { start() }` e criado e iniciado na inicializacao do objeto mesmo em builds `release`, em que `start()` retorna imediatamente na linha 88 sem nunca usar a thread. Tornar `logThread`/`logHandler` `by lazy` evita manter uma thread ociosa em producao.

**app/src/main/java/app/carlauncher/MainThreadWatchdog.kt:27**

`running` nao e `@Volatile` e o loop grava uma entrada em `crash-log.txt` a cada 5 s enquanto houver travamento sem deduplicar o mesmo incidente. Marcar `running` como `@Volatile` e registrar uma vez por episodio de travamento evita spam no arquivo de log.

**app/src/main/java/app/carlauncher/ui/AboutScreen.kt:105**

`LICENSES` lista OpenStreetMap, Organic Maps e Noto Sans, mas omite as dependencias e dados embarcados de voz adicionados nesta branch em `OmTurnSpeaker` (`sherpa-onnx`, `piper-phonemize`, modelo Piper pt-BR e `espeak-ng-data` sob GPLv3).

**feature/media/src/main/kotlin/app/carlauncher/feature/media/ui/MediaCard.kt:79**

Em `MediaUiState.Empty`, o card exibe "Desconhecido" com botoes de transporte habilitados (inclusive o botao primario de play) que silenciosamente nao fazem nada ao toque, enquanto `PlayerScreen` mostra `MediaEmptyContent`. Desabilitar/atenuar os botoes ou alinhar com um estado vazio explicito deixa a UX consistente.

## Issue Summary

1. High / P1 / Bug funcional
   Location: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/data/IconPackManager.kt:141`
   `readParser` ignora `START_TAG` e atributos de `XmlResourceParser`, quebrando todos os icon packs que usam `res/xml/appfilter.xml`.

2. High / P1 / Bug de integracao
   Location: `feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaRepository.kt:71`
   Early return em `!hasAccess` esconde a sessao BT/AVRCP do `AvrcpMediaBrowser` quando o acesso a notificacoes nao foi concedido.

3. High / P1 / Bug de campo (TS18)
   Location: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsScreen.kt:299`
   `gpxPicker.launch(...)` sem `.launchSaf(...)` causa `ActivityNotFoundException` em unidades sem `DocumentsUI`.

4. High / P1 / Edge case de reboot
   Location: `feature/media/src/main/kotlin/app/carlauncher/feature/media/data/AvrcpAudioWaker.kt:154`
   `WakerStateStore` nao distingue restart de processo de reboot do carro sem desconexao BT previa, suprimindo probes na partida seguinte.

5. High / P1 / Ciclo de vida / ANR
   Location: `app/src/main/java/app/carlauncher/BootReceiver.kt:37`
   `goAsync()` mantem o broadcast `BOOT_COMPLETED` pendente durante `delay()` de ate 60 s, arriscando timeout/ANR de broadcast.

6. Medium / P2 / Regressao de ciclo de vida
   Location: `app/src/main/java/app/carlauncher/ScreenPowerReceiver.kt:41`
   `ACTION_SCREEN_OFF` para `locationSource`, mas nao ha `ACTION_SCREEN_ON` nem ressincronizacao com `DashboardViewModel`, deixando o velocimetro sem GPS apos apagar a tela.

7. Medium / P2 / Feature desconectada
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:69`
   `UnitsPreferences` (`SpeedUnit`/`DistanceUnit`) e configuravel e exportada no backup, mas nenhum card nem tela de viagem aplica a unidade selecionada.

8. Medium / P2 / Feature desconectada
   Location: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/AppsScreen.kt:125`
   Falta menu de pressao longa para ocultar/favoritar apps e falta `onBack()` ao lancar um app; dock e apps ocultos ficam sem ponto de entrada na UI.

9. Medium / P2 / UI edge-to-edge
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsRegionsScreen.kt:70`
   Falta `systemBarsPadding()`/`statusBarsPadding()` em `OrganicMapsRegionsScreen` e nos overlays superiores de `OrganicMapsMapScreen`.

10. Medium / P2 / Consumo em background
    Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt:182`
    `navInfoLoop` faz polling a cada 1 s indefinidamente mesmo em `RouteState.Idle`.

11. Medium / P2 / UX / Falha silenciosa
    Location: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPersonalizationActions.kt:75`
    Falhas em `onBackupExport` e `onBackupImport` so logam via `Timber` (mudo em release), sem feedback ao usuario.

12. Medium / P3 / Edge case
    Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRegions.kt:246`
    Fallback de `installedItems` antes de `dataVersionCode` existir varre `externalFilesDir` inteiro e pode listar `.mwm` de versoes antigas.

13. Medium / P3 / Conformidade e licencas
    Location: `app/src/main/java/app/carlauncher/ui/AboutScreen.kt:105`
    `LICENSES` nao menciona `sherpa-onnx`, `piper-phonemize`, Piper pt-BR nem `espeak-ng-data` embarcados no `OmTurnSpeaker`.

14. Low / P3 / Recursos em release
    Location: `feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaBroadcastSniffer.kt:66`
    `HandlerThread` do sniffer de debug e iniciada tambem em builds release sem ser usada.

15. Low / P3 / Concorrencia e diagnostico
    Location: `app/src/main/java/app/carlauncher/MainThreadWatchdog.kt:27`
    `running` nao e `@Volatile` e travamentos continuos geram entradas repetidas a cada 5 s no `crash-log.txt`.

16. Low / P3 / UX
    Location: `feature/media/src/main/kotlin/app/carlauncher/feature/media/ui/MediaCard.kt:79`
    Estado `Empty` mostra botoes de transporte visivelmente ativos que nao executam acao ao toque.
