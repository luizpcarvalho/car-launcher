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
