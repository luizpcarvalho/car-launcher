# Plan: Otimização de inicialização do car-launcher

**Generated**: 2025-12-08
**Estimated Complexity**: Medium

## Overview

Reduzir o tempo de inicialização e de transições do launcher na TS18
(Unisoc, CPU fraca) **sem** degradar features, qualidade de assets,
estabilidade ou segurança. Abordagem em 4 frentes:

1. **Instrumentar** cold/warm start e transições de tela para ter
   baseline mensurável antes/depois.
2. **Quick wins de código**: tirar trabalho bloqueante da main thread
   (init nativo do OM SDK), adiar/precarregar com prioridade baixa o
   que compete com a UI, eliminar flash de tema.
3. **Baseline Profile** gerado por macrobenchmark para AOT dos
   caminhos quentes (startup, HOME, mapa).
4. **Validar na unidade** com as métricas instrumentadas e iterar.

## Prerequisites

- Branch `feat/organic-maps`; APK `app-online-debug.apk` atual como
  baseline de comparação.
- Emulador x86_64 disponível para gerar Baseline Profile
  (abiFilters já incluem `x86_64`); perfil é portável para arm64.
- `docs/testes-no-carro.md` para registrar validação na TS18.
- Restrições do AGENTS.md: sem telemetria externa, strings em
  `strings.xml`, commits convencionais pequenos, detekt ≤ 80 linhas.

## Sprint 1: Instrumentação de startup
**Goal**: baseline mensurável de cold start, warm start e transições.
**Demo/Validation**:
- `adb shell am force-stop app.carlauncher.debug` + `am start -W` +
  logcat mostrando timestamps de cada marco.
- Abrir mapa/gaveta de apps e ver transições cronometradas.

### Task 1.1: StartupTimer local
- **Location**: `app/src/main/java/app/carlauncher/startup/StartupTimer.kt` (novo)
- **Description**: singleton que registra timestamps de marcos
  (`Application.onCreate` início/fim, `MainActivity.onCreate`,
  primeiro frame Compose, HOME interativa) e emite via Timber tag
  `StartupTimer` + append em `filesDir/startup_metrics.jsonl`.
- **Dependencies**: nenhuma
- **Acceptance Criteria**:
  - Cada marco gera uma linha `{"event":"...","tMs":...}` no logcat e no arquivo.
  - Overhead desprezível (<5 ms total); nunca lança exceção.
- **Validation**: unit test do formato do evento; smoke no emulador.

### Task 1.2: Instrumentar marcos existentes
- **Location**: `CarLauncherApp.kt`, `MainActivity.kt`,
  `AppNavHost.kt` (HOME renderizada), `OrganicMapsMapScreen.kt`,
  `AppsScreen.kt`
- **Description**: chamadas `StartupTimer.mark("app_onCreate_end")`,
  `mark("activity_first_frame")` (via `OnPreDrawListener`/`doOnPreDraw`),
  `mark("home_ready")`, `mark("map_open")`, `mark("apps_open")`.
  Transições: medir delta entre `navigate()` e primeiro frame do
  destino.
- **Dependencies**: 1.1
- **Acceptance Criteria**: cold start e 3 transições logam durações.
- **Validation**: rodar no emulador, conferir logcat; anexar números
  baseline ao plano/relatório.

### Task 1.3: Relatório de baseline
- **Location**: `docs/startup-baseline.md` (novo)
- **Description**: registrar medições no emulador (5 cold starts,
  mediana) como referência. Na TS18 fica para Sprint 4.
- **Dependencies**: 1.2
- **Acceptance Criteria**: doc com tabela de tempos baseline.

## Sprint 2: Quick wins de código
**Goal**: remover trabalho bloqueante/pesado do caminho crítico de UI.
**Demo/Validation**:
- StrictMode (debug) não acusa disk read na main no startup.
- Logcat mostra `OM init` concluindo sem frame drop na abertura.
- Tema correto no primeiro frame (sem flash claro→escuro).

### Task 2.1: OM init fora da main thread
- **Location**: `CarLauncherApp.kt:36-39`,
  `feature/map/.../OrganicMapsRuntime.kt:initialize`
- **Description**: `appScope` hoje é `Dispatchers.Main` e
  `om.init {}` é chamada nativa bloqueante — mover o corpo de
  `initialize` para `withContext(Dispatchers.Default)` (ou trocar o
  scope do launch para `Dispatchers.Default`). Manter a espera de
  storage (`awaitExternalStorage`) como está.
- **Dependencies**: nenhuma (paralelo a 1.x)
- **Acceptance Criteria**: `om.init` não roda na main thread;
  mini-mapa/tela cheia continuam funcionando; falha ainda só loga.
- **Validation**: StrictMode penaltyLog sem `DiskReadViolation` no
  init OM; teste manual mapa no emulador.

### Task 2.2: TTS preload com prioridade baixa
- **Location**: `OmTurnSpeaker.kt:94-101`, `initEngine`
- **Description**: manter o preload (decisão do usuário), mas garantir
  `Dispatchers.Default` + `Process.setThreadPriority(THREAD_PRIORITY_BACKGROUND)`
  durante `initEngine` para não competir com a UI no boot. Restaurar
  prioridade ao final.
- **Dependencies**: nenhuma
- **Acceptance Criteria**: modelo continua pronto antes da 1ª
  navegação em condições normais; UI responsiva durante o load.
- **Validation**: logcat `TTS embarcado pronto` sem jank perceptível;
  teste de voz na navegação no emulador.

### Task 2.3: Eliminar flash de tema no cold start
- **Location**: `ThemeViewModel.kt`, novo `core/.../ThemeCache.kt`
  ou object em `app`
- **Description**: `darkTheme` inicia `null` (cai no sistema) e só
  depois do DataStore emite o valor real — com tema AUTO_SUNCALC ou
  DARK fixo há um frame com tema errado. Solução: cache em memória
  estática do último tema resolvido (processo morre → cai no sistema
  só no primeiro boot da história); `initialValue` do `stateIn` usa o
  cache.
- **Dependencies**: nenhuma
- **Acceptance Criteria**: após o 1º boot, cold start já compõe com o
  tema correto no primeiro frame.
- **Validation**: tema DARK fixo → cold start não mostra frame claro;
  conferir via screenshot/screenrecord no emulador.

### Task 2.4: Auditoria de inicializadores eager
- **Location**: `DashboardViewModel`, `MediaViewModel`,
  `WallpaperViewModel`, `LauncherViewModel`
- **Description**: verificar o que cada ViewModel faz no `init`/
  primeira assinatura e garantir que I/O pesado (scan de pacotes,
  bind de MediaController, decode de wallpaper) já está em
  `Dispatchers.IO`/background. Adiar o que não for necessário para o
  primeiro frame (ex.: `loadApps` pode esperar `isLoading` ser
  coletado — já é; conferir).
- **Dependencies**: 1.2 (para medir efeito)
- **Acceptance Criteria**: nenhum I/O de inicialização na main;
  primeiro frame da HOME não espera dados.
- **Validation**: StrictMode limpo; medir delta em `home_ready`.

### Task 2.5: Splash screen nativo (opcional, baixa prioridade)
- **Location**: `app/src/main/res/values/themes.xml`,
  `AndroidManifest.xml`, dep `androidx.core:core-splashscreen`
- **Description**: `windowBackground` preto já evita tela branca;
  splashscreen API dá controle de ícone/animação de saída. Só fazer
  se sobrar tempo — ganho cosmético pequeno.
- **Dependencies**: nenhuma
- **Acceptance Criteria**: (se feito) splash consistente nos dois temas.
- **Validation**: cold start visual no emulador.

## Sprint 3: Baseline Profile
**Goal**: AOT dos caminhos quentes via perfil gerado por benchmark.
**Demo/Validation**:
- `./gradlew :baselineprofile:connectedDebugAndroidTest` gera
  `baseline-prof.txt`; APK passa a conter `assets/dexopt/baseline.prof`.
- Macrobenchmark reporta melhora de StartupMode a verificar na
  Sprint 4.

### Task 3.1: Módulo `:baselineprofile`
- **Location**: `baselineprofile/` (novo módulo androidTest),
  `settings.gradle.kts`, `gradle/libs.versions.toml`
- **Description**: aplicar plugin `androidx.baselineprofile`
  (versão estável ≥7 dias, ex. 1.4.x) no `:app`; criar módulo
  `baselineprofile` (com.android.test / library) com
  `androidx.test.uiautomator:uiautomator` +
  `androidx.benchmark:benchmark-macro-junit4`. Adicionar deps ao
  catálogo.
- **Dependencies**: Sprint 2 (perfil mede o app já otimizado)
- **Acceptance Criteria**: módulo compila; `./gradlew
  :app:assembleOnlineDebug` inclui o plugin sem quebrar variantes
  online/offline.
- **Validation**: build verde nas duas variantes.

### Task 3.2: Jornada de geração
- **Location**: `baselineprofile/src/main/java/.../BaselineProfileGenerator.kt` (novo)
- **Description**: `BaselineProfileRule.collect(
  packageName = "app.carlauncher.debug")` com `StartupMode.COLD`,
  `pressHome()`, lançar app via intent da launcher, esperar HOME
  (`waitForIdle` + tag/texto estável), navegar para mapa fullscreen
  e gaveta de apps dentro da mesma sessão. Iterações default (≥5).
- **Dependencies**: 3.1
- **Acceptance Criteria**: gera `baseline-prof.txt` cobrindo
  Application.onCreate, MainActivity, HOME e transições medidas.
- **Validation**: rodar `connectedDebugAndroidTest` no emulador;
  abrir o `.prof` e conferir regras `L...;->` para classes do app.

### Task 3.3: Empacotar e validar perfil
- **Location**: saída gerada pelo plugin (automática em
  `app/src/main/generated/baselineProfiles` ou similar)
- **Description**: o plugin `androidx.baselineprofile` copia o
  `baseline-prof.txt` para `assets/dexopt/` do APK automaticamente.
  Confirmar presença no APK (`unzip -l | grep baseline`).
- **Dependencies**: 3.2
- **Acceptance Criteria**: `baseline.prof` dentro do APK online e
  offline; sem aumentar tempo de build perceptivelmente no dia a dia.
- **Validation**: `unzip -l` no APK; cold start no emulador.

### Task 3.4: Documentar ciclo de vida do perfil
- **Location**: `docs/` (ex.: `docs/baseline-profile.md`) + nota em
  `AGENTS.md` ou `docs/testes-no-carro.md`
- **Description**: registrar que o Baseline Profile é um snapshot do
  código no momento da geração e **deve ser regenerado sempre que
  houver refatoração relevante** (renomear/mover classes dos caminhos
  quentes, trocar libraries de startup, mudar o grafo de telas
  coberto pelas jornadas). Sem regeneração, regras `L...;->` ficam
  obsoletas e o AOT perde eficiência silenciosamente. Incluir o
  comando de regeneração (`:baselineprofile:connectedDebugAndroidTest`)
  e quando rodar (antes de release, após refactors grandes).
- **Dependencies**: 3.3
- **Acceptance Criteria**: doc existe e está linkado do AGENTS.md ou
  do checklist de release.
- **Validation**: revisão do doc por outra pessoa/agente.

## Sprint 4: Validação na TS18 e iteração
**Goal**: números reais na unidade, sem regressão.
**Demo/Validation**: checklist em `docs/testes-no-carro.md`.

### Task 4.1: Medir antes/depois na unidade
- **Location**: `docs/testes-no-carro.md`, `docs/startup-baseline.md`
- **Description**: repetir as medições do Sprint 1 na TS18 (mesmo
  procedimento: force-stop, cold start, transições), comparar com o
  APK anterior (guardar o APK baseline antes de sobrescrever).
- **Dependencies**: Sprint 3
- **Acceptance Criteria**: tabela antes/depois documentada.

### Task 4.2: Checklist de não-regressão
- **Location**: `docs/testes-no-carro.md`
- **Description**: validar features tocadas indiretamente: mapa OM
  (mini + tela cheia), navegação com voz TTS, gaveta de apps,
  favoritos, wallpaper, temas claro/escuro, modo safe.
- **Dependencies**: 4.1
- **Acceptance Criteria**: todos os itens marcados na unidade.

### Task 4.3: Iteração em hotspots restantes
- **Location**: conforme medições
- **Description**: se ainda houver gargalo (ex.: dex2oat do APK de
  174 MB, scan de pacotes, bind de mídia), endereçar o top-1 com a
  mesma disciplina (medir → corrigir → re-medir). Candidatos já
  mapeados: `LauncherRepository.loadApps`, `MediaViewModel` init,
  split por ABI para APK menor na unidade.
- **Dependencies**: 4.1
- **Acceptance Criteria**: cada iteração com medição antes/depois.

## Testing Strategy

- **Unit/JVM**: testes dos utilitários novos (StartupTimer formato,
  ThemeCache) em `core:common`/`app` test.
- **Macrobenchmark**: jornada do Sprint 3 como regressão contínua —
  rodar `connectedDebugAndroidTest` antes de releases.
- **Manual**: checklist `testes-no-carro.md` obrigatório para
  qualquer mudança em Application/Activity/serviços (regra 10).
- **Métrica de sucesso**: cold start e transições mais rápidos na
  TS18 com todas as features íntegras; meta a definir após baseline
  (ex.: ≥15-20% no cold start).

## Potential Risks & Gotchas

- **`om.init` bloqueante**: mover para `Dispatchers.Default` é seguro,
  mas o `initialize` tem `initMutex` e callbacks — garantir que
  `mutableReady`/`mutableError` seguem thread-safe (já são
  MutableStateFlow, ok).
- **Baseline Profile em emulador x86_64 → arm64**: perfis são
  portáveis (nível dex), mas o ideal é gerar também na TS18 se o
  `connectedDebugAndroidTest` rodar nela via adb — adicionar como
  tentativa na Sprint 4.
- **TTS preload em background**: se a CPU estiver saturada no boot,
  o modelo pode demorar mais; como a decisão é manter preload, só
  garantir que não atrase a UI — não bloquear `initEngine` em fila
  global.
- **ThemeCache**: cache é por processo — após mudança de tema nas
  Configurações, a emissão do DataStore corrige o valor; o cache só
  afeta o primeiro frame do próximo cold start. Não persistir em
  disco (complexidade sem ganho).
- **84 MB de assets nativos (sherpa+modelo)**: dex2oat no boot da
  unidade pode dominar o cold start — se a medição mostrar isso, a
  alavanca é reduzir APK/ABI ou adiar o `System.loadLibrary` do
  sherpa para o attach do TTS (já é lazy via `OmTurnSpeaker.attach`).
- **Regra "nada em detrimento"**: cada task tem checklist de
  não-regressão; reverter é `git revert` do commit da task.
- **Baseline Profile desatualizado**: o perfil é um snapshot —
  refactors que renomeiam/movem classes dos caminhos quentes tornam
  as regras obsoletas e o ganho de AOT some sem erro. Mitigação:
  Task 3.4 documenta a obrigação de regenerar; considerar regenerar
  como passo do checklist de release (Etapa 14).

## Rollback Plan

Cada sprint é uma série de commits pequenos e independentes:
- Instrumentação: commit isolado, fácil reverter (só logging).
- Quick wins: um commit por task; qualquer regressão →
  `git revert <sha>` sem afetar as demais.
- Baseline Profile: módulo novo isolado; remover = deletar módulo +
  plugin do `:app`.
- Nenhuma task altera contrato de dados, permissões ou comportamento
  visível das features — rollback sempre seguro.
