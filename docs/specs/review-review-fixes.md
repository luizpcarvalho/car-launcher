# Review — correções do review anterior (commit 5832b59)

- **Plano de referência:** `docs/specs/task-car-launcher.md` (plano mestre; mudanças são refactor de correções de review, sem etapa própria)
- **Escopo:** commit `5832b59` — aplicação das sugestões de `docs/specs/review-organic-maps-session.md` (working tree limpo; revisão anterior cobriu `83573ac~1..101ce87`)
- **Data:** 2025-12-08

## Hints for a reviewer

Commit de refactor pós-review: wallpaper com escrita atômica + Toast de erro, dedupe de favoritos centralizado em `FavoritePlace.isSameSpot`, codec JSON movido para `core:common` (`FavoritePlacesJson`), `DayNight` extraído, ícone da gaveta decodificado no tamanho exibido, `assets/` versionado e 9 testes unitários novos.

## General

As correções foram aplicadas direito e nos lugares certos: a lógica pura migrou para `core:model`/`core:common` (testável em JVM, alinhado à regra 6 do AGENTS.md), a persistência continuou em `core:data`, e os testes novos cobrem exatamente os pontos extraídos. Build, ktlint, detekt e os 9 testes passam.

Dois pontos leves, nenhum bloqueante:

- `assets/` agora versionado é bom (fonte de verdade dos originais), mas `metal.jpg` e `speed-lights.jpg` ficaram órfãos — o card de velocidade não usa mais imagem. Vale remover ou comentar para não confundir o próximo ajuste visual.
- `FavoritePlacesJson` usa `org.json` via `compileOnly` + `testImplementation`. Funciona porque o framework Android provê `org.json` em runtime, mas qualquer consumidor JVM fora do Android (ex.: um teste em outro módulo que não herde a dep, ou ferramenta de PC) tomaria `NoClassDefFoundError`. Hoje só o app Android consome — ok, mas vale um comentário no KDoc (já existe parcial) ou `api` se surgir consumidor JVM.

## Comments

`core/common/src/main/kotlin/app/carlauncher/core/common/favorites/FavoritePlacesJson.kt:33` —
`decode` é tudo-ou-nada: uma entrada corrompida no array zera a lista inteira de favoritos na UI (o JSON gravado não é reescrito, então não há perda de dados, mas o usuário veria "Nenhum favorito" até corrigir). Um `mapNotNull` com `runCatching` por item preservaria os válidos:

```kotlin
(0 until array.length()).mapNotNull { i ->
    runCatching { /* parse do item i */ }.getOrNull()
}
```

`assets/` —
`metal.jpg` e `speed-lights.jpg` estão versionados mas não são usados por nenhum `drawable-nodpi` (o card de velocidade ficou sem imagem). Remover evita dúvida sobre qual imagem está ativa.

## Issue Summary

1. Low / P3 / Robustez
   Location: `core/common/.../favorites/FavoritePlacesJson.kt:33`
   Decode tudo-ou-nada: um item corrompido esvazia a lista inteira na UI; `mapNotNull` + `runCatching` por item preserva os válidos.

2. Low / P3 / Higiene do repo
   Location: `assets/metal.jpg`, `assets/speed-lights.jpg`
   Imagens versionadas mas sem uso em `res/`; remover ou documentar.

3. Low / P3 / Contrato de módulo
   Location: `core/common/build.gradle.kts:13`
   `org.json` é `compileOnly`: seguro hoje (só consumidores Android), mas um consumidor JVM futuro quebraria em runtime sem a dep.
