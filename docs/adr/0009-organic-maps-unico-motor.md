# 0009 — Organic Maps SDK como único motor de mapas

- Data: 2026-12-07
- Status: aceita

## Contexto

A branch `feat/organic-maps` avaliava o Organic Maps SDK 0.3.1
(`io.github.fred-apina:organicmaps-sdk`, AAR reempacotado) como
alternativa ao stack montado nas Etapas 7–10: MapLibre (render), TomTom
(dados NDS + busca offline), Valhalla (roteamento) e Ferrostar
(navegação turn-by-turn com TTS e serviço em foreground).

O spike mostrou que o Organic Maps cobre mapa + busca offline + rota +
navegação turn-by-turn no mesmo SDK, com regiões offline baixáveis
(`MapManager`), drastically reduzindo o número de dependências nativas.

## Decisão

A branch passa a conter **somente** o stack Organic Maps:

- `feature:map/organicmaps/` — runtime, rota, regiões e UI.
- `OrganicMapsMapScreen`, `OrganicMapsRegionsScreen`,
  `OrganicMapsMiniMapCard`.
- Dependências `organicmaps-sdk` e `organicmaps-sdk-location-core`.

Removidos do repositório: `feature:search`, `feature:routing`, pacote
TomTom, MapLibre (`style/`, `MapScreen`, `MapViewModel`), Valhalla
(`ValhallaOsrmRouteProvider`, pipeline `places.db`), Ferrostar
(`NavigationController`, `NavigationScreen`, serviço em foreground,
TTS), `MapPackScreen`/`MapPackRepository` e preferências
`NavigationPreferences`/`RoutingPreferences`/`SearchPreferences`.

## Alternativas consideradas

- Manter os dois stacks em paralelo: dobra o tamanho do APK (~550 MB →
  ~86 MB offline debug), duplica manutenção de mapa/rota e confunde o
  produto.
- Hybrid (OM para mapa + Valhalla para rota): o `RoutingController` do
  OM já entrega rotas rodoviárias offline com os dados NDS baixados.

## Consequências

- **Perdido:** TTS de manobras, serviço em foreground de navegação e
  retomada de sessão pós-process-death (eram do Ferrostar).
  `ScreenPowerReceiver` agora consulta `OrganicMapsRoute.routeState`.
- **Ganho:** APK ~6× menor, um único SDK para mapa+busca+rota+nav,
  sem pipeline de dados próprio (`places.db`, pipelines de Valhalla).
- `CarDatabase` v4 remove `saved_places`/`recent_places` (migração
  `MIGRATION_3_4`); busca de destinos passa a ser do OM.
- Licenças na tela "Sobre" citam Organic Maps (MIT) + OSM (ODbL).
- Itens pendentes de validação em carro (TTS/foreground) devem ser
  reavaliados — ver `docs/testes-no-carro.md`.

## Emenda (14/12) — morte do LocationHelper e corrida de storage no boot

Dois bugs de campo intermitentes com causa raiz no SDK
(`organicmaps-sdk:0.3.1`, fontes lidas do sources jar):

1. **GPS da navegacao morre e nunca volta** (seta some, follow quebra,
   rotas acusam "Aguardando sinal de GPS" — enquanto a barra de status,
   alimentada pelo `SystemLocationSource` proprio, seguia ok):
   - quando TODOS os providers ficam disabled mesmo por um instante
     (flicker de power management do GNSS), `AndroidNativeProvider`
     dispara `onLocationDisabled` -> o `LocationHelper` chama `stop()`
     em si mesmo e manda `ERROR_GPS_OFF` ao core. Nada religa: a flag
     `locationStarted` do runtime ficava obsoleta e os
     `restartWithNewMode` sao gated por `isActive()`;
   - o provider nativo so inscreve `requestLocationUpdates` para os
     providers habilitados NO INSTANTE do start — GPS que liga depois
     (corrida de boot) nunca entrega fixes ao OM.
   Contramedida (sem mexer no SDK): **watchdog auto-curativo** no
   `OrganicMapsRuntime` — a cada 5 s, havendo holds e o helper morto,
   religa; `acquireLocation` passa a tentar o start a cada acquire
   (idempotente); um `LocationListener` registra
   `onLocationDisabled`/`onLocationUpdateTimeout` no FieldLog
   (tag `OmLoc`), junto com acquire/release dos holds.
2. **Mapa nao renderiza apos o boot** mesmo com a regiao baixada: o
   scan de `.mwm` roda uma unica vez no init nativo e o SDK nunca
   re-escaneia (o watcher de storage dele so atende a tela de
   settings). `MEDIA_MOUNTED` sobe antes do FUSE expor
   `/sdcard/Android/data`, entao a espera anterior (state + 500 ms)
   nao bastava. Nova condicao de espera: sandbox do app existir/ser
   criavel de verdade, SEM teto de tempo — melhor mapa tarde do que
   nunca. Diagnostico (tag `OmMap`): espera de storage, `engine ready:
   mwm visiveis=N` e trilha de `surface created/destroyed` — distingue
   scan de surface na proxima rodada de campo.
