# Review — sessão feat/organic-maps (favoritos, overlays, gaveta de apps, wallpaper, cards)

- **Plano de referência:** `docs/specs/task-car-launcher.md` (plano mestre; as mudanças revisadas são polish de UI pedido pelo usuário, fora das etapas numeradas)
- **Escopo:** commits `83573ac~1..HEAD` (~24 commits: sistema de favoritos OM, tema dos overlays, gaveta de apps própria, fallback de wallpaper, fundos dos cards)
- **Data:** 2025-12-08

## Hints for a reviewer

Sessão de polish de UI no launcher: favoritos de lugares no mapa OM (DataStore JSON + painéis), overlays do mapa passando a seguir o tema efetivo do mapa via `CompositionLocal`, gaveta de apps própria substituindo o intent HOME do sistema, fallback `ImageDecoder` no wallpaper e imagens de fundo com opacidade variável nos cards do dashboard.

## General

Trabalho coeso e bem fatiado em commits pequenos; os padrões existentes foram seguidos (DataStore JSON como `MapThemeStore`, `CarCard` estendido de forma retrocompatível, strings em `strings.xml`). Dois pontos transversais:

1. **Falha silenciosa de wallpaper (já observada em campo):** o usuário relatou "escolhi a imagem e nada mudou". O fallback `ImageDecoder` provavelmente resolveu o caso dele, mas `import()` ainda retorna `false` em silêncio para o usuário - só vai para o logcat. Vale pensar em feedback visível na UI de Configurações.
2. **Cobertura de testes:** o plano (`task-car-launcher.md` §5.2) pede testes; `PlaceFavoritesStore` (encode/decode/dedupe) e `isDaytime` são lógica testável que ficou sem nenhum teste.

Fuera isso, nada estrutural: a arquitetura em camadas foi respeitada (`core:data` para persistência, `feature:*` para UI).

## Comments

`core/data/src/main/kotlin/app/carlauncher/core/data/wallpaper/WallpaperStore.kt:42` —
`file.outputStream()` escreve direto no destino final. Se `compress` falhar no meio (OOM em imagem grande), fica um `wallpaper.jpg` truncado e `bitmap()` passa a retornar null silenciosamente. Sugiro escrever em `wallpaper.jpg.tmp` e fazer `renameTo(file)` no sucesso - atomicidade custa 3 linhas.

`feature/settings/src/main/kotlin/app/carlauncher/feature/settings/SettingsPersonalizationActions.kt:46` —
Quando `import` retorna `false` o usuário não recebe nenhum feedback (foi exatamente o sintoma reportado). Um `Timber` ajuda quem tem logcat, mas na head unit o picker "não faz nada" de novo. Sugiro propagar o resultado para um estado de erro na tela (snackbar/toast "não foi possível importar a imagem").

`feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsPlaceTap.kt:107` —
O match por coordenada (~1 m) está duplicado aqui e em `PlaceFavoritesStore.sameSpot` (o comentário admite). Se a precisão mudar, o toggle pode dessincronizar do dedupe. Que tal expor algo como `PlaceFavoritesStore.savedIdAt(context, lat, lon): String?` ou tornar `sameSpot` uma extensão interna compartilhada?

`feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsPlaceTap.kt:156` —
`id = System.currentTimeMillis().toString()` pode colidir se dois favoritos forem salvos no mesmo milissegundo (re-add com dedupe torna isso plausível em testes rápidos). `UUID.randomUUID().toString()` é igualmente barato e elimina a classe de bug.

`feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/AppsScreen.kt:199` —
`drawable.toBitmap(w, h)` usa o tamanho intrínseco do drawable; adaptive icons podem ter intrínseco grande e cada `AppCell` visível aloca um bitmap full-res antes de o `Image` reduzir para `iconSize`. Um `toBitmap` já redimensionado para `iconSize` (ou cache por tamanho) poupa memória na unidade.

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/DashboardCards.kt:330` —
`isDaytime` com corte fixo 6h-18h é razoável, mas vale um comentário/doc de que é aproximação solar (ou extrair para `core:common` se um segundo consumidor surgir - hoje só o card de hora usa).

`.gitignore` (`assets/`) —
Ignorar `assets/` significa que os originais das imagens (`sound-wave.jpg`, `sky-day.jpg` etc.) não são versionados; só as cópias em `res/drawable-nodpi` estão no git. Se a pasta `assets/` for a fonte de verdade, vale versioná-la ou documentar que os drawables são a fonte.

## Issue Summary

1. Medium / P2 / Robustez
   Location: `core/data/.../wallpaper/WallpaperStore.kt:42`
   Escrita não atômica do wallpaper: falha no meio do compress deixa arquivo truncado e papel de parede some sem erro visível. Escrever em tmp + rename.

2. Medium / P2 / UX
   Location: `feature/settings/.../SettingsPersonalizationActions.kt:46`
   Falha de importação de wallpaper é silenciosa para o usuário (só logcat). Propagar erro para a UI.

3. Medium / P3 / Duplicação
   Location: `feature/map/.../OrganicMapsPlaceTap.kt:107`
   Critério de match (~1 m) duplicado do `PlaceFavoritesStore.sameSpot`; extrair helper compartilhado.

4. Low / P3 / Edge case
   Location: `feature/map/.../OrganicMapsPlaceTap.kt:156`
   `id` por `currentTimeMillis` pode colidir; usar UUID.

5. Low / P3 / Memória
   Location: `feature/launcher/.../AppsScreen.kt:199`
   Ícone decodificado no tamanho intrínseco; redimensionar para `iconSize` antes do `toBitmap`.

6. Low / P3 / Testes
   Location: `core/data/.../PlaceFavoritesStore.kt`, `DashboardCards.kt:isDaytime`
   Lógica pura (encode/decode/dedupe, janela dia/noite) sem cobertura; plano §5.2 pede testes.

7. Low / P3 / Versionamento
   Location: `.gitignore`
   `assets/` ignorado deixa originais das imagens fora do git; confirmar se drawables são a fonte de verdade.
