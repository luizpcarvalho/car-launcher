# Plan: Limpeza de Escopo, Correções de Campo, Clima, Favoritos e RF-10/RF-12

**Generated**: 2026-12-11
**Estimated Complexity**: High

## Overview

Plano consolidado para a branch `feat/organic-maps` com base na revisão completa do código (`docs/specs/review-feat-organic-maps-branch.md`) e nas definições de produto:

1. **Remoção completa (código, escopo, strings e plano)** dos itens descartados: medidores por sensores (`RF-06` / `SensorMath`), bloqueio de teclado / modo passageiro (`AGENTS.md` #12), pacotes de ícones (`IconPack*` / `AppFilterParser`), preferências de unidades (`UnitsPreferences` / `UnitConverter`), e substituição do card de Velocímetro (`SPEED`) pelo card de Clima (`WEATHER`).
2. **Correções de bugs e pontos de atenção**: mídia BT/AVRCP sem depender de Notification Access, detecção de reboot frio no `AvrcpAudioWaker`, `launchSaf` no seletor GPX, `BootReceiver` sem segurar `goAsync()`, padding `edge-to-edge` nas telas do mapa/regiões, e licenças de TTS embarcado na tela Sobre.
3. **Melhorias de consumo, robustez e cobertura de testes**: `navInfoLoop` ativo apenas durante navegação, thread lazy no `MediaBroadcastSniffer`, atualização reativa de wallpaper sem polling, feedback em backup, guarda de `dataVersionCode` em `OrganicMapsRegions`, deduplicação no `MainThreadWatchdog`, botões inativos no `MediaCard` vazio, e testes unitários nos módulos de feature e `core:data`.
4. **Novas implementações / ajustes solicitados**:
   - **Apps favoritos na barra inferior**: até 4 atalhos centralizados na `StatusBar` (com `+` à direita enquanto `< 4`), pressão longa na `AppsScreen` para favoritar/ocultar/info + fechar gaveta ao abrir app, e gerenciamento (remover/reordenar) em `SettingsScreen`.
   - **Clima no lugar do Velocímetro**: `WeatherCard` sempre visível no lugar do antigo `SPEED`; a consulta Open-Meteo é opcional e só ocorre quando há internet nos primeiros minutos após o boot. O resultado é cacheado localmente (até 16 dias retornados pela API) e o card exibe 4 dias com fundos visuais por condição climática.
   - **RF-10 e RF-12 no Organic Maps**: opções de evitar pedágio/estrada de terra (e alternativas se suportadas pelo SDK, documentadas em ADR) e persistência/retomada de navegação após morte de processo/ignição com diálogo de confirmação.

## Prerequisites

- JDK 17 e Android SDK instalados; `./gradlew` funcional no ambiente.
- Acesso ao AAR `io.github.fred-apina:organicmaps-sdk:0.3.1` no cache local para inspeção da API de `RoutingOptions` / `RoutingController` antes da Task 6.1.
- O app terá uma única variante de distribuição, `online`; atualizar a configuração e documentação que ainda pressupõem uma variante `offline`.
- Dispositivo/emulador Android (e unidade TS18 para itens marcados com 🧑 em `docs/testes-no-carro.md`).

---

## Sprint 1: Remoção de escopo morto, código não utilizado e atualização de licenças/docs

**Goal**: Eliminar código morto e preferências desconectadas (`IconPack*`, `Units*`, `SensorMath`, `SPEED`, strings de modo passageiro), atualizar licenças de TTS na tela Sobre e alinhar documentação/plano mestre (`task-car-launcher.md`, `AGENTS.md`, `manual-do-dono.md`, `testes-no-carro.md`).

**Demo/Validation**:
- `./gradlew :app:assembleOnlineDebug :core:common:test :core:data:test ktlintCheck detekt` passam sem referências quebradas.
- Tela "Sobre" exibe OpenStreetMap, Organic Maps, Noto Sans, sherpa-onnx, piper-phonemize, Piper pt-BR e eSpeak NG.
- Tela "Configurações" não exibe mais as seções "Unidades" nem "Pacote de ícones".

### Task 1.1: Remover pacotes de ícones (`IconPack*` e `AppFilterParser`)
- **Location**:
  - Deletar: `core/common/src/main/kotlin/app/carlauncher/core/common/launcher/AppFilterParser.kt`
  - Deletar: `core/common/src/test/kotlin/app/carlauncher/core/common/launcher/AppFilterParserTest.kt`
  - Deletar: `core/data/src/main/kotlin/app/carlauncher/core/data/prefs/IconPackPreferences.kt`
  - Deletar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/data/IconPackManager.kt`
  - Editar: `core/data/src/main/kotlin/app/carlauncher/core/data/backup/SettingsBackup.kt`
  - Editar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/data/LauncherRepository.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPreferenceStores.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsViewModel.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPersonalizationActions.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsPreferenceSections.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/PersonalizationSections.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsScreen.kt`
  - Editar: `feature/settings/src/main/res/values/strings.xml`
- **Description**: Remover todo o subsistema de pacotes de ícones ADW/Nova, sua preferência em `SettingsPreferenceStores` e `SettingsBackup` (ignorando chave legada `iconPack` no `importJson` para retrocompatibilidade de JSON antigos), a seção `IconPackSection` e as strings `settings_iconpack*`.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - `LauncherRepository.iconFor` carrega apenas o ícone original via `PackageManager`.
  - Backup JSON antigo contendo `"iconPack"` não quebra `SettingsBackup.importJson`.
- **Validation**: `./gradlew :core:common:test :feature:launcher:testDebugUnitTest :feature:settings:testDebugUnitTest`.

### Task 1.2: Remover preferências e utilitários de unidades (`UnitsPreferences` e `UnitConverter`)
- **Location**:
  - Deletar: `core/common/src/main/kotlin/app/carlauncher/core/common/units/Units.kt`
  - Deletar: `core/common/src/test/kotlin/app/carlauncher/core/common/units/UnitsTest.kt`
  - Deletar: `core/data/src/main/kotlin/app/carlauncher/core/data/prefs/UnitsPreferences.kt`
  - Editar: `core/data/src/main/kotlin/app/carlauncher/core/data/backup/SettingsBackup.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPreferenceStores.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsViewModel.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPersonalizationActions.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsPreferenceSections.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/PersonalizationSections.kt`
  - Editar: `feature/settings/src/main/res/values/strings.xml`
- **Description**: Remover `UnitsPreferences`, `UnitConverter`, `UnitsSection`, `onUnitsChange` e strings `settings_units`, `settings_speed_unit`, `settings_distance_unit`, `unit_kmh`, `unit_mph`, `unit_km`, `unit_mile`. Manter `SettingsBackup.importJson` tolerante a JSONs legados que contenham `"units"`.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Nenhuma referência a `SpeedUnit`, `DistanceUnit`, `UnitsPreferences` ou `UnitConverter` permanece no código-fonte.
  - Exibição de distâncias no app permanece padronizada no sistema métrico (km/m).
- **Validation**: `./gradlew :core:common:test :core:data:testDebugUnitTest :feature:settings:compileDebugKotlin`.

### Task 1.3: Remover resíduos de medidores (`SensorMath`), modo passageiro e strings órfãs
- **Location**:
  - Deletar: `core/common/src/main/kotlin/app/carlauncher/core/common/sensors/SensorMath.kt`
  - Deletar: `core/common/src/test/kotlin/app/carlauncher/core/common/sensors/SensorMathTest.kt`
  - Editar: `feature/dashboard/src/main/res/values/strings.xml`
  - Editar: `feature/settings/src/main/res/values/strings.xml`
  - Editar: `core/data/src/main/kotlin/app/carlauncher/core/data/prefs/LauncherPreferences.kt`
  - Editar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/DashboardViewModel.kt`
  - Editar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/DashboardCards.kt`
- **Description**: Remover `SensorMath` e seu teste; remover strings órfãs de medidores (`cardinal_*`, `gforce_label`, `altitude_label`) e de modo passageiro/busca (`settings_search`, `settings_passenger_mode`, `settings_passenger_mode_hint`); limpar comentários que citavam medidores e modo passageiro.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - `core:common` e XMLs de strings sem referências a sensores, medidores ou modo passageiro.
- **Validation**: `./gradlew :core:common:test lintOnlineDebug`.

### Task 1.4: Atualizar licenças de TTS embarcado na tela Sobre e alinhar documentação/plano
- **Location**:
  - Editar: `app/src/main/java/app/carlauncher/ui/AboutScreen.kt`
  - Editar: `AGENTS.md`
  - Editar: `docs/specs/task-car-launcher.md`
  - Editar: `docs/manual-do-dono.md`
  - Editar: `docs/testes-no-carro.md`
- **Description**:
  - Em `AboutScreen.kt`, incluir na lista `LICENSES`: `sherpa-onnx` (Apache-2.0), `piper-phonemize` (MIT), modelo `Piper pt-BR (faber-medium)` (MIT) e `eSpeak NG data` (GPLv3).
  - Atualizar `AGENTS.md` (regra 11 com licenças reais; regra 12 mantendo alvos >= 56 dp e alto contraste, removendo bloqueio de teclado/modo passageiro), `docs/specs/task-car-launcher.md` (remover RF-06, modo passageiro, pacotes de ícones, unidades configuráveis e velocímetro; refletir card Clima sempre visível, atualização opcional do cache nos primeiros minutos após boot e RF-02 com quatro favoritos), `docs/manual-do-dono.md` e `docs/testes-no-carro.md`.
- **Dependencies**: Tasks 1.1, 1.2, 1.3.
- **Acceptance Criteria**:
  - Documentação e `AboutScreen` refletem exatamente o escopo real da branch.
- **Validation**: `./gradlew ktlintCheck detekt`.

### Task 1.5: Consolidar o app em uma única variante `online`
- **Location**:
  - Editar: `app/build.gradle.kts`
  - Editar: `app/src/main/AndroidManifest.xml` e manifests de flavor relacionados, se necessário
  - Editar: `docs/specs/task-car-launcher.md`, `AGENTS.md`, `docs/manual-do-dono.md` e scripts/documentação que mencionem `offline`
- **Description**: Remover a variante `offline` e manter apenas `online`, com a permissão `INTERNET` necessária ao recurso opcional de atualização do clima. Remover ou adaptar a task `verifyOfflineManifest` e ajustar comandos, relatórios e referências de variante nos documentos. A rede continua restrita à atualização Open-Meteo durante a janela definida na Task 5.2.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - O Gradle oferece somente variantes `online` para o app.
  - Documentação e verificações não alegam que exista uma variante offline sem permissão `INTERNET`.
  - `verifyNoTelemetry` continua protegendo contra SDKs de telemetria.
- **Validation**: `./gradlew :app:tasks` (confirmar variantes), `./gradlew :app:assembleOnlineDebug :app:verifyNoTelemetry`.

---

## Sprint 2: Correções de mídia BT, boot, SAF e edge-to-edge

**Goal**: Corrigir os bugs identificados de runtime, boot, mídia AVRCP e layout sob barras do sistema.

**Demo/Validation**:
- Card de mídia exibe música BT/AVRCP mesmo sem `NotificationListener` habilitado.
- Seletor de GPX em Configurações não crasha sem `DocumentsUI`.
- Telas de Mapa e Regiões respeitam `statusBars` e `navigationBars`.

### Task 2.1: Liberar sessão AVRCP no `MediaRepository` sem exigir Notification Access
- **Location**:
  - Editar: `feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaRepository.kt`
- **Description**: Em `MediaRepository.rebuild(sessions)`, mover a verificação de `!hasAccess` para depois da verificação de disponibilidade de sessões: se `!hasAccess && sessions.isEmpty()`, emitir `MediaUiState.PermissionMissing`; caso haja controller vindo do `AvrcpMediaBrowser`, processar `MediaSessionSelector` e publicar `MediaUiState.Active` normalmente.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Sem permissão de acesso às notificações, sessões locais não aparecem, mas sessão AVRCP conectada aparece e responde a play/pause/next/previous.
  - Sem permissão e sem sessão AVRCP, continua exibindo `MediaUiState.PermissionMissing`.
- **Validation**: Teste unitário em `feature:media` cobrindo `hasAccess = false` com e sem controller AVRCP.

### Task 2.2: Distinguir reboot da unidade de restart de processo no `AvrcpAudioWaker`
- **Location**:
  - Editar: `feature/media/src/main/kotlin/app/carlauncher/feature/media/data/AvrcpAudioWaker.kt`
  - Editar: `feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaPreferences` (se aplicável, apenas corrigir KDoc desatualizado de `btAutoPlay`)
- **Description**: Persistir no `WakerStateStore` o `Settings.Global.BOOT_COUNT` (API 24+, ou fallback comparando `System.currentTimeMillis() - SystemClock.elapsedRealtime()`, isto é, timestamp aproximado de boot com tolerância de alguns segundos) além de `last_pkg`/`last_state`. Em `seedFromPersisted`, só considerar `preexistingSession = true` se o estado salvo pertencer ao **mesmo boot** da unidade; em boot novo, limpar e tratar a conexão BT como nova para que o probe `PAUSED`/`STOPPED` volte a disparar. Também garantir leitura/escrita assíncrona ou cache em memória para não disparar StrictMode `detectDiskReads` na main thread.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Restart do app no mesmo boot mantém supressão de probe em sessão pausada/em andamento.
  - Novo boot da unidade zera `preexistingSession` mesmo que o carro tenha desligado sem desconectar o BT antes.
- **Validation**: Testes unitários de `AvrcpAudioWaker` / `WakerStateStore` (Task 7.2).

### Task 2.3: Corrigir `BootReceiver` para não segurar `goAsync()` durante delays longos
- **Location**:
  - Editar: `app/src/main/java/app/carlauncher/BootReceiver.kt`
  - Editar: `app/src/main/java/app/carlauncher/CarLauncherApp.kt`
- **Description**: Em `BootReceiver.onReceive`, ler o snapshot de `AutoStartPreferences` rapidamente em `Dispatchers.IO`, iniciar `MainActivity`, delegar o agendamento de `delaySeconds` / `returnDelaySeconds` para um método/coroutine em `CarLauncherApp` (que já possui `appScope` e `KeepAliveService` em foreground) ou `Handler(Looper.getMainLooper()).postDelayed`, e chamar `pending.finish()` imediatamente no `finally` (em < 1 s), eliminando o risco de ANR de `BOOT_COMPLETED`.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - `pending.finish()` é chamado logo após ler `autoStartPreferences.snapshot()` e iniciar o agendamento, sem `delay(15_000L)` dentro do `goAsync()`.
  - Auto-start e retorno à HOME após os atrasos continuam funcionando normalmente.
- **Validation**: Teste unitário/manual no emulador simulando `adb shell am broadcast -a android.intent.action.BOOT_COMPLETED`.

### Task 2.4: Proteger seletor GPX com `.launchSaf` e corrigir `edge-to-edge` em Mapa/Regiões
- **Location**:
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsScreen.kt` (linha 299)
  - Editar: `feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsRegionsScreen.kt`
  - Editar: `feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsMapScreen.kt`
- **Description**:
  - Substituir `gpxPicker.launch(GPX_MIME_TYPES)` por `gpxPicker.launchSaf(GPX_MIME_TYPES, context)`.
  - Adicionar `systemBarsPadding()` na `Column` raiz de `OrganicMapsRegionsScreen` e `statusBarsPadding()`/`navigationBarsPadding()` nos containers de overlay de `OrganicMapsMapScreen` (sem recortar o `OrganicMapsSurface` de fundo que deve continuar edge-to-edge).
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Toque em "Escolher arquivo GPX" sem `DocumentsUI` mostra Toast amigável em vez de crashar.
  - Barra superior/botões do mapa e cabeçalho de regiões não ficam atrás da status bar ou barra de navegação.
- **Validation**: Inspeção visual em emulador com barras do sistema visíveis e `./gradlew lintOnlineDebug`.

---

## Sprint 3: Melhorias de consumo, diagnóstico e UX de mídia/backup/regiões

**Goal**: Eliminar polling ocioso desnecessário, threads ociosas em release, falhas silenciosas no backup e melhorar consistência visual.

**Demo/Validation**:
- `navInfoLoop` não roda fora de `RouteState.Navigating`.
- Import/export de backup exibe Toast de sucesso/erro.
- `MediaCard` vazio exibe botões visualmente atenuados/desabilitados.

### Task 3.1: Otimizar `OrganicMapsRoute.navInfoLoop`, `OrganicMapsRegions.installedItems` e `MediaBroadcastSniffer`
- **Location**:
  - Editar: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt`
  - Editar: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRegions.kt`
  - Editar: `feature/media/src/main/kotlin/app/carlauncher/feature/media/data/MediaBroadcastSniffer.kt`
- **Description**:
  - Em `OrganicMapsRoute`: iniciar a coroutine do `navInfoLoop` somente quando `navigationListener` / `routeState` entrar em `Navigating`, e cancelar o `Job` (zerando `mutableNavInfo.value = null`) ao sair de `Navigating`.
  - Em `OrganicMapsRegions.installedItems`: quando `versionDir == null` (`dataVersionCode` ainda não resolvido), retornar `emptyList()` em vez de varrer `ctx.getExternalFilesDir(null)` inteiro; quando `ready` emitir, `attach` já dispara `refresh()`.
  - Em `MediaBroadcastSniffer`: declarar `logThread` e `logHandler` com `by lazy` para não iniciar `HandlerThread` em builds `release`.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Em estado `Idle`, `navInfoLoop` não executa ticks nem grava em `FieldLog`.
  - `.mwm` em diretórios obsoletos não aparecem como regiões baixadas antes do engine inicializar.
  - Builds release não criam a thread `media-sniffer`.
- **Validation**: `./gradlew :feature:map:testDebugUnitTest :feature:media:testDebugUnitTest`.

### Task 3.2: Substituir polling de 2 s do `WallpaperViewModel` por evento reativo do `WallpaperStore`
- **Location**:
  - Editar: `core/data/src/main/kotlin/app/carlauncher/core/data/wallpaper/WallpaperStore.kt`
  - Editar: `app/src/main/java/app/carlauncher/WallpaperViewModel.kt`
- **Description**: Adicionar em `WallpaperStore` um `MutableStateFlow<Int>` (contador de versão) ou `MutableSharedFlow<Unit>` incrementado/emitido ao final de `import()` (sucesso) e `clear()`, e fazê-lo ser observado por `WallpaperViewModel` em vez de `while (true) { delay(2_000L); store.file.lastModified() }`.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Alterar ou remover o papel de parede atualiza `WallpaperBackdrop` imediatamente, sem polling contínuo de disco a cada 2 s.
- **Validation**: Teste unitário em `core:data` verificando emissão após `import`/`clear`.

### Task 3.3: Adicionar feedback de erro/sucesso no Backup JSON, deduplicação no Watchdog e estado `Empty` no `MediaCard`
- **Location**:
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPersonalizationActions.kt`
  - Editar: `feature/settings/src/main/res/values/strings.xml`
  - Editar: `app/src/main/java/app/carlauncher/MainThreadWatchdog.kt`
  - Editar: `feature/media/src/main/kotlin/app/carlauncher/feature/media/ui/MediaCard.kt`
- **Description**:
  - Em `onBackupExport` e `onBackupImport`: exibir `Toast` de sucesso e de erro ao usuário (em `Dispatchers.Main`), sem deixar falha silenciosa apenas no `Timber`.
  - Em `MainThreadWatchdog`: marcar `running` como `@Volatile` e usar flag `stallLogged` para registrar apenas uma entrada por episódio de travamento (resetada quando `lastBeatMs` voltar a avançar).
  - Em `MediaCard.kt`: quando `MediaUiState.Empty`, passar `enabled = false` para `ActiveMediaCard` / `CardTransportControls` de forma que os botões mantenham a estética sem clique ativo e com opacidade reduzida (`0.38f`), evitando parecerem funcionais.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Falha ao importar JSON inválido mostra mensagem clara na tela.
  - Travamento prolongado da main thread gera 1 entrada por incidente no `crash-log.txt`.
  - Botões no `MediaCard` vazio não animam nem disparam `onClick` enganoso.
- **Validation**: `./gradlew :app:testOnlineDebugUnitTest :feature:media:testDebugUnitTest :feature:settings:testDebugUnitTest`.

---

## Sprint 4: Apps favoritos na barra inferior (máx. 4 + `+`), gaveta e gerenciamento

**Goal**: Implementar o fluxo completo de apps favoritos centralizados na `StatusBar` (máximo 4 + botão `+` à direita), pressão longa na `AppsScreen` (favoritar/ocultar/info + fechar ao abrir) e gerenciamento (remover/reordenar) em `SettingsScreen`.

**Demo/Validation**:
- Na `StatusBar` da HOME (sem favoritos), aparece apenas o ícone `+` centralizado; tocar em `+` abre seletor e adiciona o app ao lado esquerdo do `+`.
- Ao adicionar 4 favoritos, o botão `+` desaparece; todos os 4 atalhos ficam centralizados sem aumentar a altura da `StatusBar`.
- Pressão longa em um app na `AppsScreen` permite favoritar (ou remover dos favoritos), ocultar e abrir Info do app; toque simples abre o app e retorna da gaveta.
- Em Configurações -> Apps favoritos, é possível remover e reordenar os favoritos.

### Task 4.1: Evoluir `FavoriteAppDao`, `LauncherRepository` e `LauncherViewModel` para limite 4 e reordenação
- **Location**:
  - Editar: `core/data/src/main/kotlin/app/carlauncher/core/data/dao/FavoriteAppDao.kt`
  - Editar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/data/LauncherRepository.kt`
  - Editar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/LauncherViewModel.kt`
- **Description**:
  - Definir constante `MAX_DOCK_FAVORITES = 4` (em `:core:model` ou `LauncherRepository`).
  - Em `LauncherRepository`: impedir inclusão de favorito quando `count() >= MAX_DOCK_FAVORITES` (retornando `Boolean` indicando sucesso/limite atingido); expor `addFavorite(app)` / `removeFavorite(appKey)` / `moveFavorite(appKey, up: Boolean)` executando atualização transacional de `position` em `FavoriteAppDao`.
  - Garantir em `LauncherViewModel.uiState` que `dockApps` limite a `.take(4)` e exponha `canAddMoreFavorites: Boolean` (`dockApps.size < 4`) e `allLaunchableApps` para o seletor de `+`.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Nunca é possível persistir mais que 4 apps via API do repositório; `moveFavorite` reordena corretamente os `position` no Room.
- **Validation**: Testes unitários em `LauncherViewModelTest` para limite 4, adição, remoção e reordenação.

### Task 4.2: Centralizar até 4 atalhos favoritos + `+` na `StatusBar` respeitando altura existente
- **Location**:
  - Editar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/StatusBar.kt`
  - Editar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/LauncherScreen.kt`
  - Editar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/AppsScreen.kt`
  - Editar: `feature/launcher/src/main/res/values/strings.xml`
- **Description**:
  - Atualizar `StatusBar` para receber `dockApps`, `canAddFavorite`, ações de lançamento (`onLaunchFavorite`), abertura do seletor (`onAddFavoriteClick`) ou usar `LauncherViewModel` / parâmetros passados por `LauncherScreen` e `AppsScreen` (verificando se a `StatusBar` na `AppsScreen` também deve exibir os atalhos ou mantê-los consistentes).
  - Usar layout com `Box` ou `Row` com pesos simétricos (ou `Box(Modifier.weight(1f))` / `Spacer(Modifier.weight(1f))` antes e depois do grupo central) para manter os ícones realmente centralizados na barra inferior.
  - Renderizar cada `LauncherApp` favorito em `CarIconButton` com altura máxima <= altura existente da barra (`56.dp`, ícone `32.dp`–`36.dp` carregado via `iconFor(app)`), e se `dockApps.size < 4`, renderizar à direita o `CarIconButton` com `Icons.Default.Add` (`+`) abrindo `AddFavoriteAppDialog` (lista de apps lançáveis não ocultos e ainda não favoritados).
- **Dependencies**: Task 4.1.
- **Acceptance Criteria**:
  - Com 0 favoritos, apenas `+` aparece centralizado na barra inferior.
  - Com 1..3 favoritos, os ícones aparecem centralizados com `+` à direita; com 4 favoritos, `+` desaparece.
  - Altura da `StatusBar` não aumenta em relação ao comportamento atual.
- **Validation**: Inspeção visual em emulador 1024x600 e 1280x720 (0, 1, 4 favoritos).

### Task 4.3: Adicionar menu de pressão longa e fechamento pós-lançamento na `AppsScreen`
- **Location**:
  - Editar: `feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/AppsScreen.kt`
  - Editar: `feature/launcher/src/main/res/values/strings.xml`
- **Description**:
  - Em `AppCell`, substituir `.clickable` por `.combinedClickable(onClick = ..., onLongClick = ...)` abrindo um menu/diálogo contextual (`AlertDialog` ou `DropdownMenu` com alvos >= 56 dp) contendo:
    - "Adicionar aos favoritos" / "Remover dos favoritos" (desabilitado com aviso caso já existam 4 favoritos).
    - "Ocultar app" (`viewModel.setHidden(app, true)`).
    - "Informações do app" (abrindo `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` com `package:${app.packageName}` protegido por `runCatching`).
  - No `onClick` do `AppCell`, após `viewModel.launch(app)`, chamar `onBack()` para que ao voltar pela tecla HOME a gaveta já esteja fechada.
- **Dependencies**: Task 4.1.
- **Acceptance Criteria**:
  - Pressão longa em qualquer app permite favoritar (até 4), ocultar e abrir informações do pacote.
  - Tocar em um app o abre e retira `AppsScreen` da pilha de volta.
- **Validation**: Teste manual na gaveta de apps + verificação de atualização de `HiddenApps` em Configurações.

### Task 4.4: Criar seção "Apps favoritos" em Configurações (remover e reordenar)
- **Location**:
  - Criar ou editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/FavoriteAppsSection.kt` (ou em `HiddenApps.kt`)
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsViewModel.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsScreen.kt`
  - Editar: `feature/settings/src/main/res/values/strings.xml`
- **Description**: Expor `favoriteApps: List<FavoriteAppItem>` no `SettingsUiState` (observando `repository.favorites` + `allApps`), permitindo mover para cima/baixo (reordenar `position`) e remover (botão remover/lixeira com alvo >= 56 dp). Atualizar `SettingsBackup` doc/hint se necessário (favoritos continuam no Room, fora do backup JSON, como já documentado).
- **Dependencies**: Task 4.1.
- **Acceptance Criteria**:
  - Ordem alterada em Configurações reflete imediatamente na barra inferior (`StatusBar`).
  - Remover um favorito libera vaga para o botão `+` reaparecer na barra inferior.
- **Validation**: `./gradlew :feature:settings:testDebugUnitTest` + teste manual no emulador.

---

## Sprint 5: Card de Clima no lugar do Velocímetro (Open-Meteo + cache máximo + 4 dias)

**Goal**: Substituir o card de Velocímetro (`SPEED`) pelo card de Clima (`WEATHER`) no mesmo espaço do dashboard, com cache máximo (16 dias do Open-Meteo), exibição de 4 dias (hoje + 3 seguintes) e fundos ilustrativos por condição climática.

**Demo/Validation**:
- O card Clima está sempre visível. Com cache disponível, exibe os quatro dias seguintes; sem cache, mostra o estado vazio.
- A atualização Open-Meteo é opcional: só pode ocorrer com conectividade e dentro dos primeiros 5 minutos após o boot. Ao concluir uma consulta com sucesso e salvar o cache, a janela se encerra imediatamente. Falhas não encerram a janela, permitindo novas tentativas enquanto ela estiver aberta. O cache existente continua visível quando não há internet ou a janela já terminou.
- O app tem somente a variante `online`; a permissão `INTERNET` pertence a essa única variante.

### Task 5.1: Modelos, mapeamento WMO e parser/cache Open-Meteo em `:core:common`
- **Location**:
  - Criar: `core/common/src/main/kotlin/app/carlauncher/core/common/weather/WeatherModels.kt`
  - Criar: `core/common/src/main/kotlin/app/carlauncher/core/common/weather/OpenMeteoParser.kt`
  - Criar: `core/common/src/test/kotlin/app/carlauncher/core/common/weather/OpenMeteoParserTest.kt`
- **Description**:
  - Definir em `:core:common` (JVM puro): `WeatherCondition` (`CLEAR`, `PARTLY_CLOUDY`, `CLOUDY`, `FOG`, `DRIZZLE`, `RAIN`, `THUNDERSTORM`, `SNOW`), `DailyWeather(dateIso, condition, tempMinC, tempMaxC)`, `WeatherForecast(fetchedAtMs, lat, lon, currentTempC, currentCondition, days: List<DailyWeather>)`.
  - Implementar `wmoCodeToCondition(code: Int): WeatherCondition` seguindo tabela oficial WMO do Open-Meteo.
  - Implementar `OpenMeteoParser.parse(json: String, lat: Double, lon: Double, nowMs: Long): WeatherForecast?` e `OpenMeteoParser.encode(forecast)` / `decode(json)` para cache local.
  - Implementar função pura `WeatherForecast.visibleDays(todayLocalDateIso: String, limit: Int = 4): List<DailyWeather>` que filtra `dateIso >= todayLocalDateIso` e pega até 4 dias (atual + 3 seguintes) mesmo se o cache tiver sido baixado dias antes!
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Código 100% JVM puro sem dependência Android.
  - `visibleDays` seleciona corretamente hoje + 3 dias mesmo com cache de dias anteriores (até esgotar os 16 dias em cache).
- **Validation**: `./gradlew :core:common:test` com testes cobrindo JSON real do Open-Meteo, códigos WMO, cache multi-dia e bordas de data.

### Task 5.2: Persistência de cache e atualização Open-Meteo limitada ao início do boot
- **Location**:
  - Criar: `core/data/src/main/kotlin/app/carlauncher/core/data/weather/WeatherCacheStore.kt`
  - Editar: `core/data/src/main/kotlin/app/carlauncher/core/data/di/DataModule.kt` (se necessário)
  - Criar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt`
  - Criar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRemoteSource.kt`
  - Editar: `app/src/main/AndroidManifest.xml` e configuração Gradle apenas se necessário para confirmar que a única variante `online` declara `INTERNET`.
- **Description**:
  - `WeatherCacheStore`: DataStore/arquivo JSON em `core:data` salvando o último `WeatherForecast` (16 dias).
  - `WeatherRemoteSource` consulta `https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=16&timezone=auto` usando `HttpURLConnection` (timeouts curtos, ex. 8 s, em `Dispatchers.IO`, sem novas dependências externas). A documentação oficial confirma suporte a até 16 dias e exige `timezone` quando variáveis `daily` são solicitadas: [Open-Meteo Forecast API](https://open-meteo.com/en/docs).
  - `WeatherRepository`: observa `LastLocationStore.lastFix` e conectividade. Durante uma janela de até 5 minutos contada desde o boot, tenta atualizar quando houver internet e coordenadas válidas, inclusive se rede ou posição chegarem depois do início. Deduplica chamadas concorrentes. Se uma resposta válida for recebida e o cache for salvo com sucesso, encerra a janela imediatamente e não faz outras consultas nesse boot. Se a consulta falhar ou o salvamento não concluir, pode tentar novamente enquanto a janela continuar aberta; após os 5 minutos, não inicia requisições até o próximo boot. Executa em background e atualiza o cache de forma atômica. A idade do cache não autoriza requisições fora da janela.
- **Dependencies**: Task 5.1.
- **Acceptance Criteria**:
  - Existe somente a variante `online`; a antiga variante `offline` e sua verificação específica foram removidas ou atualizadas.
  - Nenhuma requisição é iniciada sem rede, sem coordenadas ou depois de encerrada a janela de atualização. Uma atualização bem-sucedida e salva fecha a janela antes dos 5 minutos; falhas podem ser tentadas novamente dentro do prazo. O cache previamente salvo continua disponível.
  - Uma resposta válida armazena até 16 dias de dados de forma atômica.
- **Validation**: `./gradlew :app:verifyNoTelemetry :feature:dashboard:testDebugUnitTest :feature:dashboard:compileDebugKotlin` e teste com conectividade ausente/presente dentro e fora da janela de boot.

### Task 5.3: Substituir `DashboardCardId.SPEED` por `WEATHER` e implementar `WeatherCard` estilizado
- **Location**:
  - Editar: `core/model/src/main/kotlin/app/carlauncher/core/model/DashboardCardId.kt`
  - Editar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/DashboardUiState.kt`
  - Editar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/DashboardViewModel.kt`
  - Editar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/DashboardCards.kt`
  - Editar: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt`
  - Editar: `feature/dashboard/src/main/res/values/strings.xml`
  - Adicionar drawables em `feature/dashboard/src/main/res/drawable-nodpi/` (`weather_clear.jpg`, `weather_cloudy.jpg`, `weather_rain.jpg`, `weather_storm.jpg`, `weather_fog.jpg` - ou equivalentes livres/gerados)
- **Description**:
  - Trocar `DashboardCardId.SPEED` por `DashboardCardId.WEATHER` (e atualizar `cardTitle` para `R.string.card_weather` = "Clima"). Remover `SpeedContent` e `speedKmh` do `DashboardUiState`.
  - No `DashboardCardSlot` para `WEATHER`, ocupar exatamente o mesmo slot/peso do antigo `SPEED` (sem `ALPHA` reduzido quando houver imagem de fundo — usando `CarCard(background = painterResource(...))` que já aplica o véu escuro `IMAGE_SCRIM_ALPHA = 0.55f` para alto contraste).
  - Exibir:
    - Condição e máx/mín de hoje em destaque; mostrar temperatura atual apenas junto de uma indicação de quando foi obtida, pois o cache pode estar desatualizado;
    - Linha/grade compacta com os próximos 3 dias (dia da semana abreviado pt-BR, ícone vetorial `Material Icons` compatível com a condição, mín/máx);
    - Indicação discreta caso esteja sem dados em cache ("Sem dados de clima").
  - Selecionar a imagem de fundo do `CarCard` conforme `currentCondition` (ou do dia atual em cache): ensolarado, parcialmente nublado/nublado, chuvoso, tempestade, neblina.
- **Dependencies**: Task 5.2.
- **Acceptance Criteria**:
  - Card de Clima ocupa exatamente o mesmo slot do antigo velocímetro na coluna direita do dashboard.
  - Exibe previsão de 4 dias (hoje + 3 dias seguintes) com texto branco legível sobre a imagem de fundo temática.
  - `CardEditorDialog` mantém o card Clima sempre incluído; permite reordená-lo, mas não removê-lo.
- **Validation**: Teste visual no emulador online com cache, sem cache e sem conectividade.

---

## Sprint 6: RF-10 (Opções de rota) e RF-12 (Retomada de navegação) no Organic Maps

**Goal**: Verificar o suporte de opções de rota do `organicmaps-sdk:0.3.1`, implementar evitar pedágio / estrada de terra (e alternativas se suportadas) e implementar persistência/retomada de navegação após morte de processo/ignição.

**Demo/Validation**:
- Em Configurações -> Navegação/Roteamento, switches "Evitar pedágio" e "Evitar estrada de terra" funcionam e persistem no backup JSON.
- Encerrar o processo do launcher enquanto há navegação ativa e iniciar o launcher novamente exibe o diálogo "Retomar navegação para X?", sem depender do motivo do encerramento.

### Task 6.1: Auditar API de roteamento do `organicmaps-sdk:0.3.1` e registrar ADR 0011
- **Location**:
  - Criar: `docs/adr/0011-opcoes-rota-organic-maps.md`
  - Editar: `docs/specs/task-car-launcher.md` (se "até 3 rotas alternativas" não for suportada pelo SDK)
- **Description**: Inspecionar via `javap` no cache do AAR `io.github.fred-apina:organicmaps-sdk:0.3.1` as classes `app.organicmaps.sdk.routing.RoutingOptions`, `app.organicmaps.sdk.routing.RoadType`, `app.organicmaps.sdk.routing.RoutingController` e `app.organicmaps.sdk.Framework` para confirmar exatamente os métodos públicos disponíveis (evitar pedágio/não pavimentada/rodovia/balsa e suporte ou não a múltiplas rotas alternativas). Registrar em ADR `0011` e ajustar o texto de RF-10 em `task-car-launcher.md` se o SDK só produzir 1 rota por cálculo.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Assinaturas exatas da API do SDK verificadas e documentadas antes de qualquer uso em código (`AGENTS.md` #1).
- **Validation**: Revisão do ADR `0011`.

### Task 6.2: Preferências de roteamento (evitar pedágio / estrada de terra) + integração em `OrganicMapsRoute`
- **Location**:
  - Criar: `core/data/src/main/kotlin/app/carlauncher/core/data/prefs/RoutingPreferences.kt`
  - Editar: `core/data/src/main/kotlin/app/carlauncher/core/data/backup/SettingsBackup.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPreferenceStores.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsViewModel.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsNavigationActions.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsNavSections.kt`
  - Editar: `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsPreferenceSections.kt`
  - Editar: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt`
- **Description**:
  - Persistir `avoidTolls` e `avoidUnpaved` em `RoutingPreferences` DataStore (com suporte em `SettingsBackup`).
  - Reativar a UI em Configurações usando as strings já existentes `settings_routing`, `settings_avoid_tolls`, `settings_avoid_unpaved`.
  - Em `OrganicMapsRoute`: sincronizar os flags confirmados na Task 6.1 no `RoutingOptions` do SDK ao inicializar `attach()` e ao alterar preferências antes de `RoutingController.get().prepare(...)`. (Se o SDK não expuser algum dos flags em `0.3.1`, manter a preferência desabilitada/documentada no ADR 0011 em vez de inventar API).
- **Dependencies**: Task 6.1.
- **Acceptance Criteria**:
  - Switches de evitar pedágio e evitar estrada de terra salvam, entram no backup JSON e aplicam as flags suportadas pelo SDK ao calcular rota.
- **Validation**: `./gradlew :core:data:testDebugUnitTest :feature:map:compileDebugKotlin :feature:settings:compileDebugKotlin`.

### Task 6.3: Persistência de navegação ativa e diálogo de retomada (`RF-12`)
- **Location**:
  - Criar: `core/data/src/main/kotlin/app/carlauncher/core/data/prefs/ActiveRouteStore.kt`
  - Editar: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt`
  - Editar: `app/src/main/java/app/carlauncher/ui/AppNavHost.kt` (ou `LauncherScreen` / `OrganicMapsMapScreen`)
  - Editar: `feature/map/src/main/res/values/strings.xml`
- **Description**:
  - `ActiveRouteStore`: persiste destino (`title`, `subtitle`, `lat`, `lon`, `updatedAtMs`) em DataStore quando a navegação inicia (`RouteState.Navigating`) e limpa em `clearRoute()` ou `finishByArrival`.
  - No `OrganicMapsRoute.attach(context)` + `OrganicMapsRuntime.ready`: se houver destino salvo no `ActiveRouteStore`, publicar `pendingResume: StateFlow<Place?>` e oferecer retomada sempre que o launcher iniciar sem processo prévio, independentemente do motivo pelo qual foi encerrado. Não exigir um sinal confiável de morte do processo.
  - Exibir `AlertDialog` ("Retomar navegação para X?", botões "Retomar" e "Descartar" >= 56 dp) na tela ativa (HOME/Mapa); ao confirmar, chamar `selectDestination(place)` com flag de auto-início quando `RouteState.Ready` chegar (e abrir tela do mapa se acionado da HOME, ou iniciar direto no mini-mapa/mapa); ao descartar, limpar `ActiveRouteStore`.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - Encerrar o processo do launcher durante navegação ativa e iniciá-lo novamente mostra o diálogo de retomada com o destino exato; a oferta não depende do motivo do encerramento.
  - Cancelar navegação ou chegar ao destino limpa `ActiveRouteStore` (não pergunta no próximo boot).
- **Validation**: Teste no emulador encerrando o processo durante navegação ativa e iniciando o launcher novamente; verificar destino, confirmar retomada e também descartar.

---

## Sprint 7: Cobertura de testes unitários, verificação final e Baseline Profile

**Goal**: Garantir que fluxos críticos não dependam apenas de `SmokeTest`, validar build completo da única variante `online`, análise estática e atualizar checklist/Baseline Profile.

**Demo/Validation**:
- `./gradlew build ktlintCheck detekt verifyNoTelemetry` 100% verdes.
- Todos os testes unitários novos passam.

### Task 7.1: Extrair máquina de estados de modo do `OrganicMapsRuntime` para `:core:common` e testar
- **Location**:
  - Criar: `core/common/src/main/kotlin/app/carlauncher/core/common/map/LocationModeMachine.kt`
  - Criar: `core/common/src/test/kotlin/app/carlauncher/core/common/map/LocationModeMachineTest.kt`
  - Editar: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt`
- **Description**: Extrair a lógica pura de decisão da máquina de modos (`desiredMode`, `modeAdvancing`, `modeSteps`, `cooldownUntil`, reação a `onModeChanged`, `giveUp`, `retry` somente em `FOLLOW`, respeito a pan manual `NOT_FOLLOW`) para uma classe JVM pura em `:core:common` e cobrir todos os cenários com testes unitários.
- **Dependencies**: Nenhuma.
- **Acceptance Criteria**:
  - `OrganicMapsRuntime` delega decisões de transição à `LocationModeMachine` sem alterar comportamento validado em campo.
  - Pan manual (`NOT_FOLLOW`) nunca dispara passo automático; `FOLLOW` -> `FOLLOW_AND_ROTATE` dispara correção.
- **Validation**: `./gradlew :core:common:test`.

### Task 7.2: Adicionar testes unitários em `:feature:media`, `:core:data` e `:feature:launcher`
- **Location**:
  - Criar: `feature/media/src/test/kotlin/app/carlauncher/feature/media/data/AvrcpAudioWakerTest.kt`
  - Criar: `feature/media/src/test/kotlin/app/carlauncher/feature/media/data/MediaRepositoryTest.kt`
  - Criar: `core/data/src/test/kotlin/app/carlauncher/core/data/backup/SettingsBackupTest.kt`
  - Criar: `core/data/src/test/kotlin/app/carlauncher/core/data/prefs/PlaceFavoritesStoreTest.kt` (ou testar codec + dedupe)
  - Editar: `feature/launcher/src/test/kotlin/app/carlauncher/feature/launcher/LauncherViewModelTest.kt`
- **Description**:
  - Testar `AvrcpAudioWaker` (wake em `PLAYING`, probe `play()`->`pause()` em `PAUSED`/`STOPPED`, supressão pós-`seenPlaying`, distinção entre restart no mesmo boot vs novo boot).
  - Testar `MediaRepository` com `hasAccess = false` + sessão AVRCP ativa.
  - Testar `SettingsBackup` (round-trip export/import + tolerância a campos legados `units`/`iconPack`).
  - Testar `LauncherViewModel` (limite de 4 favoritos, adição/remoção/reordenação).
- **Dependencies**: Sprints 1–6 concluídos.
- **Acceptance Criteria**:
  - Nenhum dos novos fluxos críticos depende apenas de `SmokeTest`.
- **Validation**: `./gradlew :feature:media:testDebugUnitTest :core:data:testDebugUnitTest :feature:launcher:testDebugUnitTest`.

### Task 7.3: Verificação integral do build e regeneração do Baseline Profile
- **Location**:
  - Editar: `docs/testes-no-carro.md`
  - Atualizar: Baseline Profile da variante `online` (via task Gradle, somente se caminhos quentes forem alterados)
- **Description**: Rodar suíte completa (`./gradlew build ktlintCheck detekt verifyNoTelemetry koverHtmlReport`), atualizar `docs/testes-no-carro.md` com os novos itens 🧑 (Clima 4 dias + cache local, barra de 4 favoritos + `+`, retomada RF-12, opções de rota RF-10) e regenerar o Baseline Profile conforme regra 14 do `AGENTS.md` se as tarefas tiverem alterado caminhos quentes.
- **Dependencies**: Todas as tasks anteriores.
- **Acceptance Criteria**:
  - Build da variante online, lint, detekt, `verifyNoTelemetry` e todos os testes unitários passam sem falhas.
- **Validation**: `./gradlew build ktlintCheck detekt verifyNoTelemetry`; se houve alteração em caminho quente, executar `./gradlew :app:generateOnlineReleaseBaselineProfile` (quando o ambiente suportar emulador/managed device; senão documentar pendência).

---

## Testing Strategy

- **JVM puro (`:core:common`, `:core:model`)**: `OpenMeteoParserTest`, `LocationModeMachineTest`, além de toda a suíte existente (`MediaSessionSelectorTest`, `TripLogicTest`, `SunCalcTest`, `FavoritePlaceTest`, etc.).
- **Unidade Android (`:core:data`, `:feature:*`)**: MockK + `kotlinx-coroutines-test` para `AvrcpAudioWakerTest`, `MediaRepositoryTest`, `SettingsBackupTest`, `LauncherViewModelTest`.
- **Verificações estáticas e de segurança**: `ktlintCheck`, `detekt`, `lintOnlineDebug` e `verifyNoTelemetry` (RNF-05) ao final de cada sprint; remover ou atualizar verificações e documentação que exijam a variante `offline`.
- **Hardware real TS18 (🧑)**: itens atualizados em `docs/testes-no-carro.md` para validar clima com cache local, barra inferior de favoritos, reboot AVRCP, auto-start e retomada de rota.

## Potential Risks & Gotchas

- **Risco 1 — API do `organicmaps-sdk:0.3.1` para RF-10**: O AAR reempacotado pode não expor todas as opções do app oficial (como múltiplas rotas alternativas ou `RoadType.Dirty`). Mitigação: Task 6.1 audita o bytecode via `javap` antes de codar e registra em ADR `0011`.
- **Risco 2 — Migração de `DashboardCardId.SPEED` -> `WEATHER`**: Usuários com `dashboard_preferences` salvos contendo `SPEED` podem perder a posição do card se `SPEED` simplesmente desaparecer. Mitigação: no `DashboardPreferences`, mapear legado `"SPEED"` -> `WEATHER` (ou `effectiveOrder` coloca `WEATHER` automaticamente no lugar padrão).
- **Risco 3 — Open-Meteo `forecast_days=16` e fuso horário**: Se o cache ficar sem atualização por dias, os dias passados do array `daily.time` precisam ser filtrados pela data local atual (`LocalDate.now()`) para sempre exibir hoje + 3 dias seguintes enquanto houver saldo no cache.
- **Risco 4 — `BOOT_COUNT` em head unit TS18**: Algumas ROMs chinesas (MCU/Android 10) resetam ou congelam `Settings.Global.BOOT_COUNT`; comparar `bootEpochApprox = now - elapsedRealtime` ou combinar `BOOT_COUNT` + `elapsedRealtime < savedElapsedRealtime` cobre os dois casos com segurança.
- **Risco 5 — Baseline Profile**: Em Windows sem emulador Gradle Managed Device configurado, a regeneração do perfil pode exigir emulador conectado manualmente (ver `docs/baseline-profile.md`); regenerar apenas se caminhos quentes forem alterados.

## Rollback Plan

- Cada task gera um commit atômico seguindo Conventional Commits (`feat:`, `fix:`, `chore:`, `test:`, `docs:`).
- Em caso de regressão na TS18 (especialmente em `BootReceiver`, `AvrcpAudioWaker` ou `OrganicMapsRoute`), é possível reverter isoladamente o commit da task afetada sem impactar o restante das entregas.
