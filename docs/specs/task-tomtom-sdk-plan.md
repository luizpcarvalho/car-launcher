# Plan: Migração do stack de mapas para TomTom Maps & Navigation SDK

**Gerado**: 2026-02-14
**Branch**: `feat/tomtom-sdk`
**Complexidade**: Alta

## Overview

Substituir **por completo** o stack atual de mapas — MapLibre + Protomaps/MBTiles
(`feature:map`, `feature:routing`, `feature:navigation`, `feature:search`) — pelo
**TomTom Maps and Navigation SDK for Android v2.7.2** (flavor `complete`).

Decisões já tomadas com o usuário:

- **Escopo**: migração completa em fases, nesta branch. Ao final, o usuário
  compara as duas soluções e decide qual vira a versão final.
- **UI**: manter o design de cards/telas atual (Compose); usar o **núcleo** do
  TomTom (mapa, busca, rota, instruções), não a UI nativa de navegação.
- **Voz**: usar voice instructions do TomTom — validar suporte a **pt-BR** no POC.
- **Telemetria**: `telemetryUserConsent` sempre **negado** (RNF-05 do projeto).
- **Offline**: mapas onboard do **Brasil inteiro** via `RegionStore` (NDS) —
  **primeiro avaliar o tamanho** do pacote; se inviável, considerar regiões
  metropolitanas antes de cobrir o país.
- **Conta/API key**: ainda não existe — obtida como pré-requisito (ação do usuário).
- **Fallback RNF-01 (decidido)**: se o spike provar que o SDK exige
  `INTERNET` em runtime, **aceitar `INTERNET` também na variante offline** —
  o app não fará chamadas indevidas por construção de código, mas perde a
  garantia "sem permissão" do RNF-01. Deve ser documentado no ADR.

### Fatos técnicos levantados na documentação oficial (v2.7.2)

- Repositório Maven: `https://repositories.tomtom.com/artifactory/maven`
  (sem credenciais para flavor `complete`).
- Dependências: `com.tomtom.sdk:init`, `com.tomtom.sdk.maps:map-display-premium`,
  módulos de `search`, `routing` e `navigation` (artefatos exatos confirmados
  durante a implementação via API reference).
- **Flavors do SDK**: dimensão Gradle `tomtom-sdk-version` com `complete` /
  `extended` → exige `missingDimensionStrategy("tomtom-sdk-version", "complete")`.
- Requisitos: minSdk 26 ✅, compileSdk 35+ ✅ (projeto usa 36), **NDK 26**,
  ABIs **arm64-v8a + x86_64** (exige `abiFilters`), **Vulkan 1.0**.
- **Emulador**: requer Android **API 36** + aceleração de hardware + Vulkan —
  os AVDs atuais (API 29 / API 35) provavelmente não atendem; criar AVD novo.
- **Modelo de dados (CRÍTICO)**: o SDK é *online-first* — tiles online + cache
  prefetch limitado + `RegionStore` onboard (NDS) como fallback. Mesmo com
  onboard, **"connection-dependent services (fresh traffic, new routes,
  search) stay unavailable beyond what was cached"** — ou seja, mapa e
  guidance funcionam offline, mas **busca e novas rotas dependem dos módulos
  offline** (`search-offline`, `route-planner`) e da região instalada.
  Instalação/atualização de regiões **exige conectividade periódica**.
- API key via `my.tomtom.com` → produto "Maps and Navigation SDK for Android";
  eval gratuita de 3 meses; vai em `BuildConfig.TOMTOM_API_KEY` via
  `gradle.properties` (nunca commitar a key).
- Compose: existe `TomTomMap` composable + `MapViewState` +
  `MapDisplayInfrastructure` (guia "Map display for Compose").

## Pré-requisitos (ação do usuário)

- [ ] Criar conta em `my.tomtom.com` e gerar **API key** do produto
      "Maps and Navigation SDK for Android".
- [ ] Aceitar os termos de avaliação/licença do SDK.
- [ ] Informar a key ao agente (será gravada em `gradle.properties`,
      fora do git — `gradle.properties` deve estar no `.gitignore` ou a key
      em `local.properties`; verificar convenção do projeto).

## Sprint 0 — Fundação e Spike de viabilidade

**Goal**: projeto compila com o SDK, mapa TomTom renderiza, e respondemos às
duas perguntas-gate: (1) SDK funciona **sem permissão INTERNET** usando só
onboard? (2) voz TomTom fala **pt-BR**?

**Demo/Validation**:
- `./gradlew :app:assembleOfflineDebug` compila.
- App abre e tela de mapa mostra mapa TomTom (online primeiro).
- Respostas documentadas no ADR das duas perguntas-gate.

### Task 0.1 — Conta e credenciais TomTom
- **Localização**: `gradle.properties` / `local.properties` (fora do git)
- **Descrição**: usuário cria conta e gera API key; agente configura
  `tomtomApiKey` em `local.properties` (verificar `.gitignore`) e injeta em
  `BuildConfig.TOMTOM_API_KEY` no `app/build.gradle.kts`.
- **Dependências**: pré-requisito do usuário.
- **Acceptance**: `BuildConfig.TOMTOM_API_KEY` disponível no código.
- **Validation**: build compila; log de init mostra key configurada.

### Task 0.2 — Repositório Maven e dependências do SDK
- **Localização**: `settings.gradle.kts`, `gradle/libs.versions.toml`,
  `app/build.gradle.kts`, `feature/map/build.gradle.kts`
- **Descrição**:
  - Adicionar `maven { url = uri("https://repositories.tomtom.com/artifactory/maven") }`
    em `dependencyResolutionManagement`.
  - Version catalog: `tomtom = "2.7.2"` + libs `tomtom-sdk-init`,
    `tomtom-maps-map-display-premium` (e demais módulos conforme necessário).
  - `app`: `missingDimensionStrategy("tomtom-sdk-version", "complete")`,
    `abiFilters += listOf("arm64-v8a", "x86_64")`, `ndkVersion = "26"` (verificar
    compatibilidade com `desugar_jdk_libs`/AGP 8.13).
  - `buildConfigField("String", "TOMTOM_API_KEY", ...)` por build type.
- **Dependências**: 0.1
- **Acceptance**: `./gradlew :feature:map:dependencies` resolve os artefatos
  `com.tomtom.sdk:*` sem erro de repositório.
- **Validation**: sync + compile do módulo.

### Task 0.3 — Inicialização do `TomTomSdk` com telemetria off
- **Localização**: novo `feature/map/.../tomtom/TomTomSdkInitializer.kt`
  (ou `app/.../TomTomApp.kt` — seguir padrão Hilt do projeto)
- **Descrição**: `TomTomSdk.initialize` com `buildSdkConfiguration`:
  `apiKey = BuildConfig.TOMTOM_API_KEY`,
  `telemetryUserConsent = { UserConsent.DENIED }` (verificar nome exato do
  enum na API reference), `loggingConfiguration.level = WARN`.
  Inicializar uma única vez, em worker thread, com `applicationContext`.
- **Dependências**: 0.2
- **Acceptance**: log do SDK confirma init; zero chamadas de telemetria
  (verificar via logcat/StrictMode).
- **Validation**: app sobe sem crash; teste de ausência de telemetria.

### Task 0.4 — Spike A: mapa Compose mínimo
- **Localização**: `feature/map/.../ui/TomTomMapScreen.kt` (tela temporária
  ou substituta direta da `MapScreen`)
- **Descrição**: `TomTomMap` composable + `MapViewState`, câmera na posição
  atual, `MapDisplayInfrastructure` conectado à init surface. Substituir
  temporariamente o conteúdo da `MapScreen` para validar render.
- **Dependências**: 0.3
- **Acceptance**: mapa TomTom visível no emulador, pan/zoom funcionais.
- **Validation**: screenshot + interação manual.

### Task 0.5 — AVD de testes API 36 + Vulkan
- **Localização**: ambiente local (não é código)
- **Descrição**: criar AVD Android **API 36** com imagem que suporte Vulkan
  (provável `google_apis`/`playstore` x86_64); verificar aceleração HAXM/AEHD.
  Rodar o app de 0.4 nele.
- **Dependências**: 0.4
- **Acceptance**: SDK renderiza mapa no emulador API 36.
- **Validation**: mapa funcional; anotar se API 29/35 atuais são inviáveis.
- **RESULTADO (parcial, 2026-12-06)**: `TomTomSdk.initialize` OK em todos os
  AVDs testados. `TomTomMap` renderiza em **API 35 (car-api35) e API 36
  (tomtom-api36)**. Em **API 29 (Tablet_9)** o renderer Unity do TomTom
  (`RpcBindingsUnityProject`) chama `SIGKILL` no processo ~2 ms após o init —
  reproduzido com `-gpu host` e `-gpu swiftshader_indirect`, ou seja não é
  driver Vulkan: provável gate de versão de API no build Unity do SDK
  (doc exige emulador API 36+). **RISCO CRÍTICO para a TS18 (Android 10 /
  API 29)**: se o gate for `SDK_INT`, a unidade não roda o mapa TomTom —
  validar na TS18 é item 🧑 bloqueante antes de comprometer a migração.
  Detalhe extra: socket EPERM inicial era estado corrompido de install
  (offline→online via `install -r`); `pm uninstall` + install limpo resolveu.
- **RESULTADO 2 (2026-12-06)**: AVD `tomtom-api30` (Tablet 9", API 30,
  Vulkan level=1 exposto) testado com `-gpu host` **e**
  `-gpu swiftshader_indirect` — `TomTomMap` dá SIGKILL self-inflicted ~2 ms
  após init do Unity nos dois modos. Conclusão: a fronteira prática do
  Vulkan no emulador é API 31/32+; imagens ≤30 não servem para testes de
  mapa. AVDs de teste: `tomtom-api30` (UI sem mapa) e `tomtom-api36`
  (mapa OK), ambos perfil Tablet 9".
- **RESULTADO 3 (2026-12-06)**: AVD `tomtom-api31` (Tablet 9",
  `-gpu host`) — **mapa TomTom renderiza e processo estável**. Fronteira
  real do emulador: **API 31 é a mínima com Vulkan utilizável**; 29 e 30
  falham em todos os modos de GPU. AVDs ativos: `tomtom-api31` (melhor
  aproximação da TS18/API 29), `tomtom-api30` (só UI), `tomtom-api36`.

### Task 0.6 — SPIKE GATE 1: funciona sem INTERNET?
- **Localização**: `app/src/offline/AndroidManifest.xml` (teste temporário)
- **Descrição**: com a variante `offline` (sem `INTERNET`), testar:
  (a) mapa online-only → esperado falhar; (b) após instalar região onboard
  Brasil, mapa/guidance offline → **passa ou não?**
  Se o SDK exigir `INTERNET` em runtime → **decisão já tomada: aceitar
  `INTERNET` na variante offline** e documentar no ADR a renúncia consciente
  ao RNF-01 (manter `verifyNoTelemetry`; a verificação de manifest passa a
  permitir INTERNET ou é adaptada).
- **Dependências**: 0.5
- **Acceptance**: resposta binária documentada no ADR.
- **Validation**: `verifyNoInternet`/teste de manifest + teste manual em
  modo avião.

### Task 0.7 — SPIKE GATE 2: voz pt-BR
- **Localização**: docs + teste manual
- **Descrição**: verificar na doc "Voice instructions" se o SDK suporta pt-BR;
  se sim, validar no emulador; se não, decidir fallback (Android TTS com
  nossas strings — reverte a decisão "voz TomTom").
- **Dependências**: 0.3
- **Acceptance**: pt-BR confirmado ou fallback decidido.
- **Validation**: instrução de voz audível em pt-BR.

### Task 0.8 — ADR da migração TomTom
- **Localização**: `docs/adr/0009-tomtom-sdk-migracao.md`
- **Descrição**: registrar decisão, fatos do SDK (online-first + onboard),
  resultados dos gates 0.6/0.7, telemetria off, licenciamento/atribuição
  TomTom na tela "Sobre", e plano de comparação final com stack MapLibre.
- **Dependências**: 0.6, 0.7
- **Acceptance**: ADR commitado.
- **Validation**: revisão do documento.

## Sprint 1 — Mapas offline (Brasil) e substituição do renderer

**Goal**: `MapScreen`, mini-mapa do dashboard e mapa de rota exibem mapa
TomTom **offline** com regiões do Brasil instaladas; MapLibre removido do
caminho de renderização.

**Demo/Validation**:
- Baixar região onboard Brasil no app; modo avião → mapa renderiza offline.
- Mini-mapa da home e mapa de planejamento de rota usam TomTom.
- Tema claro/escuro aplicado ao estilo TomTom.

### Task 1.1 — RegionStore e download de regiões
- **Localização**: `feature/map/.../tomtom/OnboardMapManager.kt` +
  `MapPackViewModel`/`MapPackScreen` (adaptar)
- **Descrição**: `regionStorePath` em `filesDir` via `buildSdkConfiguration`;
  implementar fluxo de instalação de regiões (API de "Manage onboard
  regions"), progresso, estado (baixando/pronto/erro) e persistência.
  **Começar medindo**: instalar primeiro uma região pequena (ex.: capital/SP)
  para medir tamanho/tempo, depois escalar para o Brasil inteiro conforme
  viabilidade de armazenamento. Instalação exige rede → alinhar com gate 0.6.
- **Dependências**: 0.8
- **Acceptance**: região instalada; tamanho real documentado; decisão
  Brasil-inteiro vs. regiões tomada com dados.
- **Validation**: download completo; tamanho em disco anotado.

### Task 1.2 — `TomTomMap` nos pontos de uso
- **Localização**: `MapScreen.kt`, `MiniMapCard.kt`, `RoutePlanScreen.kt`,
  `NavigationScreen.kt` (mapa de navegação), `MapQuickRoute.kt`
- **Descrição**: substituir `MapView`/MapLibre por `TomTomMap` Compose em
  todos os usos; `MapViewState` compartilhado/hoistado por tela; câmera
  inicial e seguimento de puck via `user location` do SDK.
- **Dependências**: 1.1
- **Acceptance**: todas as telas renderizam mapa TomTom.
- **Validation**: smoke manual em cada tela + screenshots.

### Task 1.3 — Estilo claro/escuro e design
- **Localização**: `feature/map/.../style/` (novo `TomTomMapStyle.kt`)
- **Descrição**: mapear `LightPalette`/`DarkPalette` para os estilos TomTom
  disponíveis (ou `MapStyleConfig` custom); manter aparência próxima do
  atual. Marcar/remover `MapLayers.kt`, `MapStyleProvider.kt`,
  `StyleTemplate.kt`, `PuckLayer.kt`, `PuckResources.kt` quando sem uso.
- **Dependências**: 1.2
- **Acceptance**: troca de tema reflete no mapa.
- **Validation**: screenshots claro/escuro.

### Task 1.4 — Puck/localização do usuário
- **Localização**: `feature/map/.../ui/` + `core:location`
- **Descrição**: usar location provider do SDK (ou manter `core:location`
  e alimentar `MapViewState`); animação de câmera seguindo o usuário;
  comportamento norte-cima vs. heading-up (RF-08).
- **Dependências**: 1.2
- **Acceptance**: puck segue usuário; modos de câmera funcionam.
- **Validation**: teste em movimento (emulador com GPS simulado + unidade 🧑).

### Task 1.5 — Remoção do MapLibre do módulo de mapa
- **Localização**: `feature/map/build.gradle.kts`, `libs.versions.toml`
- **Descrição**: remover dependência `maplibre-android-sdk` quando nenhuma
  tela a usar; verificar usos remanescentes em `feature:navigation` e
  `feature:routing` (podem exigir manter até sprints seguintes — remover só
  quando compilação passar sem ela).
- **Dependências**: 1.4
- **Acceptance**: build verde sem MapLibre nos módulos migrados.
- **Validation**: `./gradlew build`, ktlint, detekt.

## Sprint 2 — Busca offline TomTom

**Goal**: `feature:search` usa `OfflineSearch`/Search do SDK; FTS5/Places DB
aposentados; UI de busca inalterada.

**Demo/Validation**:
- Busca "padaria" / endereço em SP retorna resultados offline (modo avião).
- Favoritos e "levar ao mapa" continuam funcionando.

### Task 2.1 — Search API do SDK
- **Localização**: `feature/search/.../TomTomPlaceSearch.kt` (novo) +
  `SearchDataSource`/`FtsPlaceSearch` (adaptar/substituir)
- **Descrição**: integrar módulo `search` (offline search via NDS quando
  aplicável — confirmar artefato `search-offline` na API reference);
  query → resultados → modelo `Place`/`SearchResult` atual; debounce e
  cancelamento como hoje.
- **Dependências**: 1.5
- **Acceptance**: busca retorna resultados do SDK mapeados ao modelo atual.
- **Validation**: testes unitários do mapper + busca manual offline.

### Task 2.2 — Reverse geocoding
- **Localização**: `feature/search` / `feature:map`
- **Descrição**: substituir reverse geocode atual (se houver) pelo
  `ReverseGeocoding` do SDK para "endereço atual" e labels.
- **Dependências**: 2.1
- **Acceptance**: endereço da posição atual exibido corretamente.
- **Validation**: comparação com app Google Maps no mesmo ponto.

### Task 2.3 — Limpeza do pipeline de busca
- **Localização**: `tools/data-pipeline/scripts/build_places_db.py`,
  `places.db`, Room/FTS5 em `core:data`/`feature:search`
- **Descrição**: remover geração de `places.db` e entidades FTS5 se sem uso;
  favoritos (Room próprio) são mantidos — são dados do usuário, não do mapa.
- **Dependências**: 2.1
- **Acceptance**: build sem `places.db`; favoritos intactos.
- **Validation**: teste de favoritos + build limpo.

## Sprint 3 — Roteamento TomTom

**Goal**: `feature:routing` calcula rotas com `RoutePlanner` do SDK
(offline via NDS), com até 3 alternativas e opções (pedágio, terra);
Valhalla aposentado.

**Demo/Validation**:
- Planejar rota A→B offline retorna polyline + resumo (distância/tempo)
  exibidos no `RoutePlanScreen` atual.
- Até 3 alternativas selecionáveis.

### Task 3.1 — RoutePlanner e modelo de rota
- **Localização**: `feature/routing/.../TomTomRoutingEngine.kt` (novo) +
  `ValhallaRoutingEngine`/`RouteResponseParser`/`ValhallaRequestFactory`
- **Descrição**: adaptar `RoutingEngine` interface atual ao `RoutePlanner`
  do SDK; mapear `Route` TomTom → modelo interno (polyline para exibição,
  trechos, manobras para navegação depois); opções deAvoid
  (tollRoad, unpaved...) → parâmetros TomTom.
- **Dependências**: 2.3
- **Acceptance**: rota calculada e renderizada no mapa.
- **Validation**: unit tests do mapper + rota real SP→Campinas offline.

### Task 3.2 — Alternativas e opcoes de rota
- **Localização**: `RoutePlanViewModel`, `RoutePlanScreen`
- **Descrição**: `alternativeRoutes` do planner → seletor de até 3 rotas;
  toggles evitar pedágio/terra mapeados; ETA e distância por alternativa.
- **Dependências**: 3.1
- **Acceptance**: UI de alternativas funcional igual à atual.
- **Validation**: comparar rotas TomTom vs Valhalla no mesmo par OD.

### Task 3.3 — Rota rápida / navegação no lugar
- **Localização**: `MapQuickRoute.kt`, `PendingDestinationStore`
- **Descrição**: fluxo "toque no resultado → rota → navegar" migrado para
  RoutePlanner + rota selecionada serializada no formato TomTom (ou geojson
  próprio — decidir na implementação).
- **Dependências**: 3.2
- **Acceptance**: fluxo ponta a ponta funciona.
- **Validation**: teste manual completo.

### Task 3.4 — Remoção Valhalla + tiles de roteamento
- **Localização**: `feature/routing/build.gradle.kts`,
  `tools/data-pipeline` (`brasil.valhalla.tar`, `valhalla_tiles.sh`),
  `libs.versions.toml`
- **Descrição**: remover dependências `valhalla-mobile`, tiles Valhalla do
  pacote offline e scripts associados.
- **Dependências**: 3.3
- **Acceptance**: build verde sem Valhalla.
- **Validation**: `./gradlew build`, verificar tamanho do pacote.

## Sprint 4 — Navegação turn-by-turn TomTom

**Goal**: `feature:navigation` usa o motor de guidance do SDK com **UI
custom** (telas/cards atuais), voz TomTom (pt-BR validado), minimap,
resume/save, notificação Android Auto.

**Demo/Validation**:
- Iniciar navegação com rota do Sprint 3; instruções visuais + voz;
  reroute automático ao desviar; minimizar/retomar.
- Mini-mapa do dashboard durante navegação.

### Task 4.1 — Guidance core e estados
- **Localização**: `feature/navigation/.../TomTomGuidanceController.kt`
  (novo) substituindo `NavigationController`/`ValhallaOsrmRouteProvider`
- **Descrição**: iniciar/pausar/parar guidance com a rota do RoutePlanner;
  expor `StateFlow` de instrução atual, distância até manobra, progresso,
  desvio/reroute; mapear para os modelos que a UI atual consome
  (`NavigationUiMapping` adaptado).
- **Dependências**: 3.4
- **Acceptance**: guidance ativo emitindo instruções corretas.
- **Validation**: simulação de rota (API de simulation location do SDK ou
  GPS emulator) + teste manual.

### Task 4.2 — Voz e instruções
- **Localização**: `feature/navigation` + `strings.xml`
- **Descrição**: configurar voice instructions TomTom pt-BR (ou fallback
  Android TTS conforme gate 0.7); callbacks de instrução → TTS/voz;
  respeitar áudio focus do carro.
- **Dependências**: 4.1
- **Acceptance**: voz anuncia manobras em pt-BR.
- **Validation**: teste em movimento no emulador/carro 🧑.

### Task 4.3 — NavigationScreen e overlays
- **Localização**: `NavigationScreen.kt`, `NavigationOverlay.kt`,
  `NavigationViewModel`, `MiniMapCard.kt`, `NavMediaStrip.kt`
- **Descrição**: adaptar UI custom ao novo controller: seta/indicador de
  manobra, próxima instrução, ETA, distancia, barra de progresso, botões
  (recalcular, mute, exit); manter visual dos cards.
- **Dependências**: 4.1
- **Acceptance**: tela de navegação funcional com visual atual.
- **Validation**: screenshots + fluxo completo.

### Task 4.4 — Resume/save e notificação
- **Localização**: `NavigationCacheStore`, `NavigationResume*`,
  `LauncherNotificationBuilder`, `NavigationAutoStart*`
- **Descrição**: persistir estado de navegação (SDK tem "Saving and
  resuming navigation" — usar ou adaptar store atual); notificação de
  navegação Android Auto; auto-start.
- **Dependências**: 4.3
- **Acceptance**: matar app durante nav → retomar funciona.
- **Validation**: teste de morte de processo + reboot (🧑 no carro).

### Task 4.5 — Remoção Ferrostar + MapLibre residual
- **Localização**: `feature/navigation`, `libs.versions.toml`
- **Descrição**: remover `ferrostar-core`, `maplibre` e código de rota
  OSRM/polyline6 quando sem uso.
- **Dependências**: 4.4
- **Acceptance**: build verde sem Ferrostar/MapLibre.
- **Validation**: `./gradlew build`, detekt, ktlint.

## Sprint 5 — Limpeza, licenças e validação

**Goal**: projeto limpo, licenças corretas, checklist do carro atualizado,
docs e ADR finais.

### Task 5.1 — Tela "Sobre" e licenças
- **Localização**: `feature:settings` (tela Sobre)
- **Descrição**: citar TomTom (termos de uso/atribuição exigidos), remover
  OSM/Protomaps/MapLibre/Valhalla/Ferrostar se sem uso; OSM pode continuar
  se dados TomTom derivarem de OSM (verificar atribuição exigida pela
  licença TomTom).
- **Dependências**: 4.5
- **Acceptance**: créditos corretos.
- **Validation**: revisão de licenças TomTom.

### Task 5.2 — Pipeline de dados
- **Localização**: `tools/data-pipeline`
- **Descrição**: remover/atualizar scripts de PMTiles/MBTiles/Valhalla/
  places.db; manter apenas o que ainda for necessário (ex.: fontes de
  glyphs se o estilo TomTom exigir — improvável).
- **Dependências**: 4.5
- **Acceptance**: pipeline coerente com o novo stack.
- **Validation**: `verify_pack.py`/manifest atualizado.

### Task 5.3 — Manifest/INTERNET e flavors
- **Localização**: `app/build.gradle.kts`, manifests
- **Descrição**: aplicar a decisão do gate 0.6 — se TomTom exige INTERNET,
  declarar `INTERNET` também na variante offline, ajustar `verifyNoInternet`
  para a nova regra e documentar no ADR a renúncia consciente ao RNF-01;
  garantir UX de "mapa indisponível" quando offline sem região instalada.
- **Dependências**: 4.5
- **Acceptance**: decisão implementada e build verde.
- **Validation**: `verifyNoInternet` passa ou regra revisada conscientemente.

### Task 5.4 — Checklist do carro e docs
- **Localização**: `docs/testes-no-carro.md`, `docs/adr/0009`, spec
- **Descrição**: adicionar itens 🧑 (mapa offline Brasil, busca, rota,
  navegação com voz pt-BR, reboot/retomada, AAOS); atualizar docs de
  arquitetura; marcar o que só foi validado em emulador.
- **Dependências**: 5.3
- **Acceptance**: checklist completo.
- **Validation**: revisão doc a doc.

### Task 5.5 — Comparativo final MapLibre vs TomTom
- **Localização**: `docs/adr/0009` (seção final) ou doc separado
- **Descrição**: tabela comparativa (funcionalidade, offline real, custo,
  manutenção, licença, performance, tamanho do pacote) para subsidiar a
  decisão do usuário sobre a versão final.
- **Dependências**: 5.4
- **Acceptance**: comparativo objetivo commitado.
- **Validation**: usuário revisa e decide.

## Testing Strategy

- **Unit tests**: mappers TomTom↔modelo interno (rota, busca, instrução),
  parsers — JVM puro onde possível (regra 6 do AGENTS).
- **Build gates**: `./gradlew build`, `ktlintCheck`, `detekt`,
  `verifyNoInternet` (RNF-01) a cada sprint.
- **Emulador**: AVD **API 36** com Vulkan obrigatória (requisito do SDK);
  testes offline com modo avião; GPS simulado para navegação.
- **Unidade/carro (🧑)**: tudo que exige hardware real vai para
  `docs/testes-no-carro.md` — offline real sem rede, voz no carro, AAOS,
  reboot/retomada, desempenho com regiões Brasil completas.
- **Regressão de UI**: comparar screenshots das telas migradas com as
  originais (mesmo design de cards — requisito do usuário).

## Potential Risks & Gotchas

1. **GATE CRÍTICO — INTERNET**: o SDK é online-first; mesmo com `RegionStore`,
   busca/rotas novas podem exigir os módulos offline + conectividade para
   instalar/atualizar regiões. Se o SDK não funcionar sem a permissão
   `INTERNET`, o RNF-01 é incompatível → decisão na Task 0.6/5.3 pode
   abortar ou redefinir flavors. **É o maior risco do plano.**
2. **Região Brasil no RegionStore**: confirmar que a TomTom oferece extrato
   NDS do Brasil (e tamanho — pode ser vários GB); download inicial exige
   rede e pode demorar.
3. **Voz pt-BR**: voice instructions do SDK podem não ter pt-BR → fallback
   Android TTS (reverte decisão do usuário; gate 0.7 resolve cedo).
4. **NDK/Vulkan/ABI**: NDK 26 obrigatório e Vulkan 1.0 — pode quebrar
   emuladores antigos e aumentar tamanho do APK/AAB; head unit TS18 precisa
   de Vulkan (verificar 🧑).
5. **API key no APK**: credencial extraível do binário — TomTom permite
   restrição por app/assinatura; documentar no ADR.
6. **Eval de 3 meses**: licença de avaliação expira → definir antes do
   fim do período se migração segue ou volta para MapLibre (branch preserva
   a alternativa).
7. **Memória/performance**: SDK nativo pesado; head unit com 2GB RAM pode
   precisar da "low-end configuration" documentada.
8. **Escopo subestimado**: `feature:navigation` atual tem muitas
   particularidades (Auto, notificação, resume, mídia) — cada item vira
   tarefa de adaptação, não só troca de API.
9. **Atribuição/licença TomTom**: termos podem exigir atribuição visível e
   proibir redistribuição de dados onboard — revisar antes de release.
10. **Coexistência temporária**: enquanto módulos migram, MapLibre e TomTom
    podem coexistir no build (aumento de tamanho) — remover assim que cada
    sprint fechar.

## Rollback Plan

- Todo o trabalho fica na branch `feat/tomtom-sdk`; a `main` mantém o stack
  MapLibre intacto.
- Se os gates 0.6/0.7 falharem ou a licença eval não for renovada, basta
  não mergear a branch — nenhuma alteração na `main`.
- Commits atômicos por tarefa (Conventional Commits) permitem reverter
  sprints individuais dentro da branch se necessário.
