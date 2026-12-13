# Plan: Revisão do layout do card de clima

**Generated**: 2026-12-13
**Fonte**: `docs/specs/task-weather-layout-revised.txt` + `docs/specs/exemplo-card-clima.png`
**Complexity**: Baixa (somente UI Compose, um arquivo principal)
**Status**: implementado e verificado no emulador

## Overview

Reorganizar o conteúdo do card de clima (`WeatherContent`) conforme a
estrutura aprovada: cabeçalho em duas colunas (localidade+pin à esquerda,
data/hora à direita), bloco de condição atual (ícone + temperatura +
rótulo) na área central/esquerda, rodapé de atribuição discreto à
esquerda, e realce de legibilidade sobre o fundo ilustrado.

Decisões confirmadas com o usuário:
- Data e hora em **duas linhas** à direita (`dom, 13 dez` / `15:37`).
- Localidade com **ícone de pin** + nome; indisponível → texto de
  fallback sem pin.
- Atribuição alinhada à **esquerda**, opacidade ~65%.
- Legibilidade via **sombra sutil nos textos** (segunda sugestão do
  spec), não gradiente.

## Layout final implementado

```
+--------------------------------------+
| Patrocínio               dom, 13 dez |
|                                15:37 |
|  [Ícone]  29°                        |
|           Garoa                      |
|                                      |
| Dados: Open-Meteo · OpenStreetMap    |
+--------------------------------------+
```

- **Topo esquerdo**: `Icon(Icons.Filled.LocationOn, 16dp)` + nome da
  localidade (`bodyMedium`, branco, `maxLines=1`+ellipsis); sem pin
  quando `locationName == null` (fallback `weather_location_unavailable`).
- **Topo direito**: data (`bodyMedium`) e hora corrente (`titleLarge`)
  empilhadas, alinhadas à direita. A hora usa `nowMs` do ticker de 1s
  do dashboard — atualiza sem esperar a virada de hora da previsão.
  Cache legado mantém a linha extra "Atualizado às HH:mm".
- **Centro**: `Row` com glifo (`headlineMedium`, `contentDescription`
  = rótulo da condição para a11y) + `Spacer(12dp)` + `Column` com
  temperatura `displayLarge` e rótulo da condição (`labelLarge`) logo
  abaixo — bloco coeso, alinhado à esquerda (`CenterStart`).
- **Rodapé**: `Dados: Open-Meteo · OpenStreetMap` em texto simples
  (`labelSmall`, branco alpha 0.65, sombra), alinhado à esquerda,
  margem inferior igual à do topo (~15px).

## Desvios do plano original (e por quê)

1. **Gradiente substituído por sombra.** O scrim
   `Brush.verticalGradient` (alpha 0.35→0.30) foi implementado e
   depois **removido a pedido do usuário** ("ficou ruim"). No lugar,
   `WeatherTextShadow` (`Shadow` preto alpha 0.6, offset 1px,
   blurRadius 3px) aplicado via `TextStyle.copy(shadow=...)` em todos
   os textos: localidade, data, hora, condição, temperatura, glifo e
   atribuição — segunda sugestão de legibilidade do spec.

2. **Atribuição sem links.** Os links clicáveis (Open-Meteo,
   OpenStreetMap, alvos de 48dp) foram removidos — "o card de clima
   não deve ter nenhum elemento clicável". Virou um único `Text`.
   URLs `OPEN_METEO_URL`/`OSM_URL` removidas do arquivo.

3. **Rodapé em overlay.** O `Box(weight(1f))` central tinha ~78px
   úteis; `displayLarge` + rótulo (~96px) era **clipado** na borda do
   peso (bug descoberto via uiautomator: nó de texto sumia e pixels
   não renderizavam). Solução: `WeatherAttribution` saiu do fluxo e
   virou overlay `align(BottomStart)` dentro de um `Box` raiz, com
   `padding(bottom = 16.dp)` no bloco central reservando a faixa do
   rodapé. `offset(y = 2.dp)` calibra a margem inferior.

4. **Padding uniforme de 12dp.** `DashboardCard` ganhou parâmetro
   `contentPadding`; o card de clima usa `PaddingValues(12.dp)` (vs
   16dp padrão) — mesmo padding nos 4 lados, como o spec pede, e
   devolve ~15px verticais necessários ao layout.

5. **Tentativa intermediária revertida.** Data/hora em linha única
   (`dom, 13 dez • 15:37`, `titleMedium`) foi testada para ganhar
   espaço, mas o usuário rejeitou ("nem consigo ver a hora") —
   voltou ao empilhado com hora `titleLarge`.

## Mudanças correlatas (mesma rodada)

- **Card de hora removido de vez**: `DashboardCardId.CLOCK` saiu do
  enum (prefs antigas com "CLOCK" são descartadas pelo
  `valueOf`+`runCatching`), junto com `AppsCard`, `ClockContent`,
  `formatClock`/`formatDate`, strings `card_clock`/`card_apps` e o
  filtro temporário em `DashboardHomeSection`. O clima ocupa a
  coluna sozinho. `CLOCK_TICK_MS` → `NOW_TICK_MS`.
- **Gaveta de apps na barra inferior**: `StatusBar` trocou o ícone
  de mapa por `Icons.Apps` (`onOpenApps`); mapa segue acessível pelo
  mini-mapa. `status_open_map` removida; descrição usa
  `open_apps` existente.

## Commits

- `c59a880` — arranjo inicial do card (glifo+condição topo-esq,
  hora/data/localidade topo-dir, temp central).
- `7efa455` — layout revisado: pin+localidade, data/hora única,
  bloco coeso, atribuição à esquerda, scrim.
- `3605c9d` — data/hora empilhados de volta (`titleLarge`), condição
  ao lado da temperatura, padding 12dp, rodapé alinhado.
- `9f4a892` — condição abaixo da temperatura (atribuição vira
  overlay), scrim → sombra.
- `0d0cbf3` — sombra também em temperatura/glifo; rodapé 8dp acima.
- `d1c73db` — margem inferior do rodapé igual à do topo (offset 16dp).
- `143fa82` — remoção do card CLOCK + apps na barra inferior.
- `6f42d94` — atribuição sem links, texto simples.

## Verificação

- `./gradlew :app:assembleOnlineDebug ktlintCheck detekt` verde.
- `:feature:dashboard:testDebugUnitTest`, `:feature:launcher:
  testDebugUnitTest`, `:core:model:test` verdes.
- Emulador (`emulator-5554`): uiautomator confirma todos os textos
  nas posições esperadas; nenhuma sobreposição; card sem elementos
  clicáveis.
- Pendência de carro (regra 9 do AGENTS): legibilidade com sol/
  reflexo no painel real → `docs/testes-no-carro.md`.

## Gotchas registrados

- **Espaço vertical é o recurso escasso**: header (~55px) + rodapé
  (~20px) + bloco central (~96px) ≈ 171px dentro de ~193px úteis do
  card — qualquer aumento de padding/tipografia volta a clipar.
  Ao mexer no layout, medir bounds via `uiautomator dump` antes de
  assumir que renderizou.
- **`weight(1f)` clipa conteúdo excedente**: filhos maiores que a
  faixa ponderada perdem a parte inferior sem erro de compilação —
  sintoma: texto some da árvore de semântica e da tela.
- **`Text` com `heightIn` desenha no topo da caixa**: para centralizar
  rótulo em alvo de toque alto, usar `Box(contentAlignment = Center)`.
- **Baseline profiles** (`app/src/*/generated/`) ainda referenciam
  `AppsCard`/`ClockContent` — regenerar com
  `./gradlew :app:generate<Variante>ReleaseBaselineProfile` (regra 14).
