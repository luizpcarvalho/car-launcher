# Review — Ajustes de overlays do mapa Organic Maps (nav strip, puck, viewport)

- **Plano de referência:** `docs/specs/task-car-launcher.md` (RF-08/RF-11: mapa offline e navegação turn-by-turn)
- **Escopo revisado:** commits `3d3a063..af5effe` em `feat/organic-maps` (10 commits): máquina de modos do LocationState, proteção do place panel durante navegação, nav strip empilhada/estreita com wrap, offset do puck, seed de viewport e desligar highlight de regiões baixadas.
- **Data:** revisão das alterações mais recentes da sessão.

## Hints for a reviewer

Os painéis inferiores da tela cheia cobriam o puck de navegação e a nav strip única era larga demais. A solução empilha a nav strip (manobra em cima, voz/encerrar embaixo), limita-a a 1/4 da largura, move a busca para a linha do botão voltar, semeia o viewport inicial com a última posição do OM e desliga o highlight azul de regiões baixadas. Em paralelo, a máquina de modos de posição ganhou watchdog e retry com cooldown, e o dismiss do place panel passou a ser ignorado durante navegação.

## General

Trabalho consistente e bem instrumentado — os breadcrumbs no FieldLog (`om-place`, `om-route`, `om-nav`) são exatamente a ferramenta certa para validar as hipóteses no carro. A máquina de modos ficou visivelmente mais robusta (watchdog + cooldown + retry condicionado a FOLLOW) sem complicar demais.

Dois pontos transversais:

1. **Cobertura de testes:** toda a mudança é UI/integração nativa — não há testes unitários novos, o que é consistente com o resto do módulo, mas a máquina de modos (`advanceModeIfNeeded`/`giveUpMode`/`scheduleModeRetry`) é lógica de estado que poderia ser extraída para algo testável em JVM se voltar a dar problema na TS18.
2. **Validação pendente:** tudo foi testado só no emulador. Os pontos sensíveis (puck com painéis em alturas variadas, overlap da busca com os botões do canto, dismiss do place panel pós-navegação) dependem do checklist de `docs/testes-no-carro.md`.

## Comments

`feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsMapScreen.kt:148` — A search bar agora ocupa todo o espaço restante da linha até a borda direita, mas os botões do canto superior direito (recentralizar + regiões, `MapCornerActions`) são desenhados depois no Box e ficam por cima. Quando a busca expande, `ExpandedSearchField` e `SearchResultsDropdown` são `fillMaxWidth` e a ponta direita do campo e dos resultados fica escondida/inalcançável atrás dos ícones. O mini-mapa já resolve isso reservando `end = 56.dp` no `MiniMapTopOverlay` — sugiro o mesmo aqui, ex.: `Modifier.align(Alignment.TopStart).padding(12.dp).padding(end = 56.dp)` na Column ou no Row.

`feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:270` — `setNavPuckBottomOffset` chama o JNI `updateMyPositionRoutingOffset` a cada `onSizeChanged`, mesmo quando o valor não mudou (rotação, recomposição, animações de layout). Um early return resolve: `if (navPuckOffsetPx == px) return` antes de atribuir — o reapply no `ensureSharedView` continua cobrindo o caso do controller recriado.

`feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsMapScreen.kt:338` — `NAV_STRIP_WIDTH_FRACTION = 0.25f` está duplicada aqui e em `OrganicMapsMiniMapCard.kt:60`. Como `feature:navigation` já depende de `feature:map`, dá para expor uma `const val` pública no `OrganicMapsNavStrip.kt` (ex.: `NAV_STRIP_QUARTER_WIDTH`) e usar nos dois hosts — evita os dois valores divergirem no futuro.

`feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsPlaceTap.kt:95` — O `if (navigating) { /* comentário */ } else { ... }` fica mais limpo invertido: `if (!navigating) runCatching { Framework.nativeDeactivatePopup() }` com o comentário acima. Aproveitando: vale confirmar na TS18 se, ao terminar a navegação depois de dispensar o painel, o lugar tocado não permanece "selecionado" no mapa (o core deveria desativar ao voltar a FollowAndRotate — o FieldLog `om-place` vai mostrar).

`feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:617` — `seedViewportFromSavedLocation` roda uma única vez no init. Se o `savedLocation` estiver longe da posição atual (ex.: boot em outra cidade), o mapa abre lá e o FOLLOW faz um pan/zoom longo até o puck. Aceitável, mas se incomodar na prática dá para re-semear uma vez quando o primeiro fix real chegar e divergir muito do seed.

## Issue Summary

1. Medium / P2 / Edge case (UI overlap)
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsMapScreen.kt:148`
   Search bar expande até a borda direita e fica por baixo dos botões do TopEnd; reservar `end = 56.dp` como no mini-mapa.

2. Low / P3 / Performance
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:270`
   `setNavPuckBottomOffset` chama JNI a cada `onSizeChanged` sem deduplicar; early return quando o px não muda.

3. Low / P3 / Duplicação
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/ui/OrganicMapsMapScreen.kt:338` e `feature/navigation/src/main/kotlin/app/carlauncher/feature/navigation/ui/OrganicMapsMiniMapCard.kt:60`
   `NAV_STRIP_WIDTH_FRACTION` duplicada entre módulos; mover para constante compartilhada no `OrganicMapsNavStrip.kt`.

4. Low / P3 / Readability
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsPlaceTap.kt:95`
   Branch `if (navigating)` vazia só com comentário; inverter a condição.

5. Low / P3 / Edge case
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:617`
   Seed de viewport usa `savedLocation` potencialmente defasada; considerar re-semeadura no primeiro fix se divergir muito.
