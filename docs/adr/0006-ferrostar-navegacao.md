# ADR 0006 — Ferrostar como máquina de navegação (Etapa 10, tarefa 10.1)

## Status

Aceito — 2026-12-05.

## Contexto

A Etapa 10 exige navegação turn-by-turn offline: detecção de saída de
rota com recálculo, instruções de voz/banner, chegada, retomada após
reinício e simulador. O decision gate (10.1) pedia avaliar o Ferrostar
contra três requisitos: (a) compilar para `minSdk` 26 e as ABIs da
unidade, (b) aceitar provedor de rota offline próprio, (c) oferecer
detecção de saída de rota e instruções de voz/banner.

## Decisão

**Adotar o Ferrostar** (`com.stadiamaps.ferrostar:core:0.59.0`, Rust +
UniFFI) como máquina de navegação. Versão 0.59.0 escolhida em vez da
0.60.0 (publicada há <7 dias no fechamento desta etapa).

### Como cada requisito é atendido

| Requisito | Verificação |
| --- | --- |
| minSdk/ABI | `minSdk 25` no AAR ≤ nosso 26; `libferrostar.so` publicado para `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` (~2,7 MB/ABI) |
| Provedor offline | `CustomRouteProvider` (SAM) recebe `UserLocation`+`Waypoint`s e devolve `List<Route>`; `createRouteFromOsrmRoute(bytes, waypoints, flags)` constrói `Route` a partir de JSON OSRM — alimentado pelo `routeRaw` do `valhalla-mobile` com `"format":"osrm"` |
| Saída de rota | `RouteDeviationTracking.StaticThreshold` + `RouteDeviationHandler.correctiveActionForDeviation` → recálculo automático via provedor, com `minimumTimeBeforeRecalculation`/`minimumMovementBeforeRecalculation` como debounce |
| Voz/banner | `SpokenInstruction`/`VisualInstruction` nos `RouteStep`; `AndroidTtsObserver` (TextToSpeech + `AudioFocusManager` com duck) e interface `SpokenInstructionObserver` com mute via `StateFlow` |
| Primeiro plano | `FerrostarForegroundService` + `FerrostarForegroundServiceManager` (`foregroundServiceType="location"`) |
| Retomada | `NavigationSessionCache` + `NavigationCache` (interface `save/load/delete` → arquivo local) + `FerrostarSessionBuilder.buildResumedSession()` |
| Simulador | `SimulatedLocationProvider.setRoute(route, bias)` + `NavigationLocationProvider.enableSimulationOn` |

### O que continua nosso

- `ValhallaOsrmRouteProvider`: chama o `valhalla-mobile` local com
  `"format":"osrm"` e converte via `createRouteFromOsrmRoute`.
- `NavigationPhrases`: como o formato OSRM do Valhalla não emite
  `voiceInstructions`, injetamos `SpokenInstruction` pt-BR próprios nos
  `RouteStep` após o parse (gatilhos por distância).
- `LauncherLocationProvider`: ponte `LocationSource.fixes` →
  `NavigationLocationProviding` (`android.location.Location`).
- UI de navegação, persistência do snapshot e configuração.

## Alternativas consideradas

- **Máquina própria (`NavigationSession`)**: descartada — o Ferrostar já
  implementa máquina de estados, map matching (`CourseFiltering.SNAP_TO_ROUTE`),
  avanço de passos, desvio e retomada, tudo testado upstream. Reescrever
  seria semanas de trabalho e risco na parte mais crítica do app.
- **`ui-maplibre`/`ui-compose` do Ferrostar**: não adotados — já temos
  `MapScreen`/`MapLayers` próprios com o estilo do pack; usamos só o
  `core` e implementamos `ForegroundNotificationBuilder` mínimo.

## Consequências

- Nova dependência nativa Rust (~2,7 MB por ABI) — aceitável.
- `OkHttp`/`HttpClientProvider` é exigido pelo construtor do
  `FerrostarCore`, mas nunca é usado: o `CustomRouteProvider` não faz
  rede. Variante `offline` segue sem `INTERNET` efetivo.
- `RouteStep` é mutável: injetamos `spokenInstructions` pt-BR após o
  parse OSRM (ver `NavigationPhrases`).
- Se o `places.db`/tiles e o Ferrostar divergirem em versão de dados,
  não há acoplamento: o Ferrostar só consome a geometria/instruções da
  resposta do Valhalla.
