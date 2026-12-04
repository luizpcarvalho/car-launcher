# Changelog

## [0.2.0] — 2026-12-04 — Etapa 2: Launcher base

### Adicionado
- `MainActivity` agora é HOME de verdade: intent-filter `MAIN`+`HOME`+`DEFAULT`
  (mais `LAUNCHER` para a gaveta), `<queries>` MAIN/LAUNCHER sem
  `QUERY_ALL_PACKAGES` (tarefa 2.1).
- `feature:launcher`: `LauncherRepository` (lista apps via `PackageManager`,
  callback `LauncherApps` para instalação/remoção, cache LRU de ícones,
  lançamento com `FLAG_ACTIVITY_NEW_TASK`), `LauncherViewModel` e
  `LauncherScreen` com grade responsiva (`GridCells.Adaptive`), busca sem
  acento, ordenação alfabética/mais usados/recentes, dock de favoritos,
  menu de pressão longa (dock/ocultar/info) e barra de status própria
  (hora 24h, Wi-Fi via `ConnectivityManager`, Bluetooth quando a permissão
  `BLUETOOTH_CONNECT` existir, volume −/+).
- `feature:settings`: tela de Configurações com ordem da grade e lista de
  apps ocultos com opção de reexibir.
- `core:data`: Room (`car_launcher.db`) com `favorite_apps`, `hidden_apps` e
  `app_usage`; `LauncherPreferences` em DataStore; módulo Hilt `DataModule`.
  Decisão em `docs/adr/0003` (uso próprio em vez de `UsageStatsManager`).
- Modo de segurança (RNF-02): `CrashGuard` registra crashes via
  `UncaughtExceptionHandler`; 3 crashes em 60 s abrem `SafetyScreen` com
  "Abrir launcher original" e "Tentar novamente" (`CrashWindow` em
  `core:common`).
- Estado restaurado após morte de processo: rota de navegação (Navigation
  Compose) e query de busca via `SavedStateHandle` (tarefa 2.9).
- Botão voltar consumido dentro do launcher (tarefa 2.7).
- `tools/emulator-setup.sh`: cria os 3 AVDs da matriz 5.4 (API 29,
  1280×720, 1024×600 e variante 2 GB RAM) + `docs/emulador.md` com o
  passo a passo de instalação, definição como HOME e GPS simulado.

### Alterado
- `core:common` agora depende de `core:model` (para `AppListSorter`).
- `PlaceholderScreen` removida; strings de placeholder saíram do app.
- `versionName` 0.1.0 → 0.2.0.

### Testes
- `AppListSorterTest` (filtro sem acento, 3 ordenações), `CrashWindowTest`
  (janela de 60 s/limite), `LauncherViewModelTest` (carga, filtro, launch).

## [0.1.0] — 2026-12-04 — Etapa 1: Fundação

### Adicionado
- Projeto Gradle multi-módulo (Kotlin DSL + version catalog) com os 14 módulos
  do plano: `app`, `core:{model,common,data,location,ui}`, `feature:{launcher,
  dashboard,media,map,routing,search,navigation,settings}`.
- Contratos em `core:model` (GeoFix, GpsStatus, LocationSource, RoutingEngine,
  PlaceSearch, MapPackRepository) + fakes de teste reutilizáveis.
- `core:common`: GeoMath, conversão de unidades, normalização de texto para busca.
- `core:ui`: tema Material 3 para carro (claro/escuro, tipografia grande) e
  componentes `CarCard`, `CarPrimaryButton`, `CarSecondaryButton`, `CarIconButton`
  com alvo mínimo de 56 dp.
- Flavors `offline` (sem `INTERNET`) e `online` (só clima); task
  `verifyOfflineManifest` garante RNF-01; `verifyNoTelemetry` garante RNF-05.
- ktlint, detekt, Kover, StrictMode (debug), CI GitHub Actions.
- `tools/device-probe.sh` (sonda ADB), `tools/data-pipeline/` (stub da Etapa 6).
- Docs: `device-profile.md` (assumido), `recuperacao.md`, `riscos.md`,
  `testes-no-carro.md`, `BLOQUEIOS.md`, ADRs 0001 e 0002.
