# Plan: Revisão do layout do card de clima

**Generated**: 2026-12-13
**Fonte**: `docs/specs/task-weather-layout-revised.txt` + `docs/specs/exemplo-card-clima.png`
**Complexity**: Baixa (somente UI Compose, um arquivo principal)

## Overview

Reorganizar o conteúdo do card de clima (`WeatherContent`) conforme a
estrutura aprovada: cabeçalho em duas colunas (localidade+pin à esquerda,
data/hora à direita), bloco de condição atual (ícone + temperatura +
rótulo) na área central/esquerda, rodapé de atribuição discreto à
esquerda, e gradiente escuro sutil atrás dos textos para legibilidade
sobre o fundo ilustrado.

Decisões confirmadas com o usuário:
- Data e hora em **duas linhas** à direita (`dom, 13 dez` / `15:37`).
- Localidade com **ícone de pin** + nome; indisponível → texto de
  fallback sem pin.
- **Gradiente/scrim** sutil aplicado.
- Atribuição alinhada à **esquerda**, opacidade 60–70%.

## Prerequisites

- Card de clima já implementado (`WeatherCard.kt`, commit `c59a880`).
- Strings existentes: `weather_location_unavailable`,
  `weather_attribution_prefix`, `weather_updated_at`.
- `Icons.Filled.LocationOn` está no conjunto core do
  `material-icons-core` (verificar no compile; fallback: glifo "📍").

## Sprint 1: Novo arranjo do card

**Goal**: card de clima com hierarquia visual aprovada, legível sobre
qualquer fundo temático.

**Demo/Validation**:
- `./gradlew :app:assembleOnlineDebug` + install no emulador.
- Dashboard mostra: `📍 Patrocínio` topo-esq; `dom, 13 dez` / `15:37`
  topo-dir; `🌦 29°` + `Garoa` bloco central-esq; atribuição pequena à
  esquerda no rodapé.
- Trocar condição/dia-noite (cache ou debug) não quebra o layout.

### Task 1.1: Reestruturar `WeatherContent`

- **Location**: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/WeatherCard.kt`
- **Description**: reorganizar o `Column(fillMaxSize)` em três faixas:
  1. `Row` topo (`SpaceBetween`, `Alignment.Top`):
     - Esquerda: `Row` com `Icon(Icons.Filled.LocationOn, ~16dp)` +
       `Text(locationName ?: weather_location_unavailable)` em
       `labelMedium`/`bodyMedium` branco.
     - Direita: reutilizar `WeatherSideInfo` **sem** a linha de
       localidade (ela sobe para o topo esquerdo); manter hora
       (`titleLarge`) e data (`bodyMedium`) — remover a coluna de
       localidade de `WeatherSideInfo` ou parametrizar.
  2. Área central (`weight(1f)`): `Row`/`Box` com glifo grande
     (`titleLarge`→`headlineMedium`), temperatura (`displayLarge`)
     e rótulo da condição (`labelLarge`) formando bloco único
     coeso — ex.: `Row(baseline)` com glifo+temp e condição abaixo,
     ou coluna `[glifo temp]` + `Garoa` embaixo.
  3. Rodapé: `WeatherAttribution` alinhado à esquerda.
- **Dependencies**: nenhuma.
- **Acceptance Criteria**:
  - Nenhum elemento centralizado verticalmente na coluna inteira;
    condição+temperatura formam bloco único.
  - Sem pin quando `locationName == null` (só fallback textual).
  - `contentDescription` do glifo preservado (a11y).
- **Validation**: `ktlintCheck`, `detekt`, compilação; inspeção visual
  no emulador via `uiautomator dump` (bounds dos textos).

### Task 1.2: Gradiente de legibilidade

- **Location**: `WeatherCard.kt` (mesmo composable)
- **Description**: aplicar scrim sutil sobre o conteúdo do card —
  `Modifier.background(Brush.verticalGradient(...))` na `Column`
  raiz de `WeatherContent`, mais escuro no topo e no rodapé
  (ex.: `Black.copy(alpha=0.35f)` → `Transparent` → `Black.copy(alpha=0.30f)`),
  mantendo o meio mais aberto. Não interferir no painter de fundo do
  `CarCard`. Ajustar opacidade para não "sujar" a ilustração.
- **Dependencies**: Task 1.1.
- **Acceptance Criteria**:
  - Textos brancos legíveis sobre todas as 16 imagens
    `weather_*_day/night` (amostra visual).
  - Gradiente não cobre/clipe o conteúdo (draw: scrim atrás do
    texto, dentro do padding do card).
- **Validation**: comparação visual em emulador com fundos claro/
  escuro/chuvoso; screenshot.

### Task 1.3: Rodapé de atribuição discreto

- **Location**: `WeatherCard.kt` (`WeatherAttribution`)
- **Description**: alinhar à esquerda (`Arrangement.Start`), reduzir
  opacidade do texto para ~0.65f (dentro da faixa 60–70% pedida) e
  manter links clicáveis com alvo de toque ≥ 56dp de altura
  (`padding(vertical = 8.dp)` já garante ~32dp+texto; avaliar
  `heightIn(min = 48.dp)` se necessário — regra 12 do AGENTS).
- **Dependencies**: Task 1.1.
- **Acceptance Criteria**:
  - `Dados: Open-Meteo · OpenStreetMap` à esquerda, translúcido.
  - Links continuam abrindo as URLs (`OPEN_METEO_URL`, `OSM_URL`).
- **Validation**: teste manual de toque no emulador; `uiautomator dump`
  para bounds.

### Task 1.4: Verificação e commit

- **Location**: repo
- **Description**: rodar `./gradlew :feature:dashboard:testDebugUnitTest
  ktlintCheck detekt` e `:app:assembleOnlineDebug`; instalar no
  emulador e validar os 3 cenários: com previsão horária, só cache
  legado e sem dados (`--°`/`·`).
- **Dependencies**: Tasks 1.1–1.3.
- **Acceptance Criteria**: build verde; card íntegro nos 3 estados.
- **Validation**: relatório de verificação no commit.

## Sprint 2: Ajustes finos (se necessário)

**Goal**: calibrar espaçamento/tamanhos após feedback visual.

### Task 2.1: Calibração visual
- **Location**: `WeatherCard.kt`
- **Description**: ajustar `spacedBy`, `padding`, tamanhos de
  tipografia (`titleLarge` do relógio vs `headlineMedium` da condição)
  conforme print/screenshot do usuário. Iterar sem mudar a estrutura.
- **Dependencies**: Sprint 1 completo + APK no emulador.
- **Acceptance Criteria**: usuário aprova o visual.
- **Validation**: nova instalação no emulador + confirmação.

## Testing Strategy

- Sem testes unitários novos (mudança puramente visual); validação por
  `ktlintCheck`/`detekt`/build e inspeção no emulador.
- Estados a cobrir manualmente: previsão horária, legado, sem dados,
  dia/noite (16 fundos).
- Registrar item em `docs/testes-no-carro.md` se houver verificação
  pendente no carro (regra 9 do AGENTS — ex.: legibilidade com
  reflejos/sol).

## Potential Risks & Gotchas

- **`Icons.Filled.LocationOn` pode não existir** no artifacts core —
  fallback para glifo "📍" (consistente com os demais glifos do card).
- **Gradiente forte demais** pode "embacar" a ilustração — manter
  alpha ≤ 0.35 e validar nas 16 imagens; alternativa: scrim só atrás
  das faixas de texto (topo/rodapé) em vez de gradiente full-height.
- **Card sem dados** (`--°`, `·`, fallback de localidade): o novo
  layout não deve ficar desequilibrado — bloco central continua
  reservando espaço.
- **Cache legado**: `WeatherSideInfo` hoje mostra "Atualizado às" —
  decidir se permanece no novo cabeçalho (abaixo da data) ou sai;
  spec não menciona — manter por ora (não inventar dados).
- **Texto longo de localidade**: `maxLines = 1` + `ellipsis` para não
  empurrar a coluna direita.

## Rollback Plan

- Revert do commit da Sprint 1 (`git revert`); o layout anterior está
  em `c59a880`. Nenhum dado/contrato afetado — mudança só em
  `WeatherCard.kt`.
