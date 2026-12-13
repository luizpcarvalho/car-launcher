# Review — otimização de startup + tema por faixa do dia

- **Plano de referência:** `docs/specs/task-startup-optimization-plan.md` (Sprints 1–4); o commit `165de12` (fundo do relógio e tema do mapa por horário) é pedido direto do usuário, fora do plano
- **Escopo:** `dcbf472~1..HEAD` — 10 commits: StartupTimer + marcos, fixes de perf (OM init, TTS, AppearanceCache, binder de mídia), módulo `:baselineprofile` + perfis gerados, docs e a feature `TimeOfDay`
- **Data:** 2025-12-08

## Hints for a reviewer

Dois blocos: (1) plano de otimização de startup — instrumentação (`StartupTimer`), quick wins de threading/I-O, e Baseline Profile gerado num módulo novo; (2) refactor visual por horário — `TimeOfDay` com 4 faixas alimentando o fundo do card de hora e um novo toggle de tema do mapa. O plano pedia explicitamente "nada em detrimento de features/estabilidade", então o foco é regressão silenciosa e custo no caminho crítico.

## General

Escopo grande mas bem fatiado; os commits seguem a disciplina do plano (um por task, rollback por `git revert`). Pontos transversais:

- O `StartupTimer` mede o startup mas ele mesmo faz I/O de arquivo síncrono na thread que chama `mark` — várias marcas (`first_frame`, `home_ready`, `nav_*`) disparam na main. O custo é pequeno, mas é exatamente o tipo de coisa que o plano quer eliminar; vale mover a escrita para `Dispatchers.IO` (detalhe no comentário).
- `ThemeViewModel` ficou com três coletores permanentes (`launchIn` no `viewModelScope`) sobre os `stateIn(WhileSubscribed)`. Na prática isso mantém o DataStore e o ticker de 60 s do suncalc coletando enquanto a Activity viver — antes a coleta parava 5 s após a UI desistir. Custo pequeno, mas anula o `WhileSubscribed`; se a intenção era só "persistir o último valor", um `distinctUntilChanged` + coleta também funciona, ou aceitar e documentar.
- `BaselineProfileGenerator` tem `PACKAGE_NAME` fixo em `"app.carlauncher"` — correto para `nonMinifiedRelease`, mas o KDoc e o `docs/testes-no-carro.md` sugerem `:baselineprofile:connectedDebugAndroidTest`, que roda contra `app.carlauncher.debug` (suffix `.debug`) e falharia no `getLaunchIntentForPackage`. Detalhe no comentário.
- Os `.txt` de perfil commitados somam ~4 MB em `app/src/` — decisão consciente e documentada em `docs/baseline-profile.md`; ok, só registrando que o repo cresce a cada regeneração.
- `docs/testes-no-carro.md` (versionado) referencia `docs/specs/startup-baseline.md`, que está em `docs/specs/` — gitignored. Quem clonar o repo não terá o arquivo de baseline; considerar mover o baseline para `docs/` ou ajustar a referência.

O restante está sólido: `TimeOfDay`/`FavoritePlacesJson` com testes, backup retrocompatível (chaves novas opcionais, import tolerante), convenções do projeto seguidas (extension actions para o detekt, strings em `strings.xml`, KDoc explicando o porquê).

## Comments

`core/data/src/main/kotlin/app/carlauncher/core/data/perf/StartupTimer.kt:56` —
`appendText` roda síncrono na thread do `mark`. `first_frame`/`home_ready`/`nav_*` disparam na main, então o timer introduz I/O de disco no caminho que ele mede. Sugiro enfileirar a escrita:

```kotlin
private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
// ...
appContext?.let { ctx ->
    val line = json.toString() + "\n"
    ioScope.launch {
        runCatching { File(ctx.filesDir, FILE_NAME).appendText(line) }
            .onFailure { Timber.w(it, "StartupTimer: falha ao gravar metrica") }
    }
}
```

(`core:data` já depende de coroutines.)

`baselineprofile/src/main/java/app/carlauncher/baselineprofile/BaselineProfileGenerator.kt:13` —
`PACKAGE_NAME` fixo quebra `connectedDebugAndroidTest`: a variante debug tem `applicationIdSuffix = ".debug"`. Como o teste roda dentro do app alvo, dá para derivar do target context:

```kotlin
private val packageName get() =
    InstrumentationRegistry.getInstrumentation().targetContext.packageName
```

Aí serve tanto para `generate*BaselineProfile` (nonMinifiedRelease → `app.carlauncher`) quanto para o androidTest de debug. Se a intenção for só o primeiro, vale ajustar o KDoc e o item do `testes-no-carro.md` que sugere o segundo.

`baselineprofile/src/main/java/app/carlauncher/baselineprofile/BaselineProfileGenerator.kt:60` —
`By.pkg(PACKAGE_NAME).depth(0)` casa qualquer nó do app — o wait retorna quase imediatamente e não garante que o mapa/gaveta abriu de fato; o `pressBack` seguinte pode sair do app se o tap falhou. Um seletor mais específico (ex.: a search bar do mapa, ou `Until.gone(By.desc(DESC_MAP))` para a gaveta) tornaria a jornada determinística — perfil gerado de um caminho errado vira AOT no código errado, silenciosamente.

`app/src/main/java/app/carlauncher/ThemeViewModel.kt:89` —
Os três `launchIn(viewModelScope)` subscrevem os `stateIn(WhileSubscribed(5_000))` para sempre, então o upstream (DataStore + ticker de 60 s do suncalc) nunca mais descarta. Como o VM é da Activity, o custo é limitado, mas vale um comentário ou usar `onStart`/`SharingStarted.Eagerly` explícito se a intenção é manter vivo de propósito.

`feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OmTurnSpeaker.kt:89` —
O executor `initDispatcher` nunca é encerrado. É daemon e o objeto vive pelo processo, então na prática ok — mas se um dia houver `detach`/`release`, lembrar de `shutdown()` aqui para não vazar a thread.

`docs/testes-no-carro.md:341` —
A referência a `docs/specs/startup-baseline.md` aponta para arquivo gitignored (`docs/specs/` não é versionado). O checklist versionado fica quebrado para outros clones; mover o baseline para `docs/` ou referenciar o procedimento inline.

## Issue Summary

1. Medium / P2 / Edge case
   Location: `baselineprofile/src/main/java/app/carlauncher/baselineprofile/BaselineProfileGenerator.kt:13`
   `PACKAGE_NAME` fixo ignora o sufixo `.debug`; `connectedDebugAndroidTest` falha no `getLaunchIntentForPackage`. Usar `targetContext.packageName` ou documentar a limitação.

2. Medium / P3 / Performance (auto-referente)
   Location: `core/data/src/main/kotlin/app/carlauncher/core/data/perf/StartupTimer.kt:56`
   Escrita síncrona de arquivo na thread do `mark`, incluindo main thread — mover para `Dispatchers.IO`.

3. Low / P3 / Test/journey robustness
   Location: `baselineprofile/src/main/java/app/carlauncher/baselineprofile/BaselineProfileGenerator.kt:60`
   Waits por `By.pkg().depth(0)` retornam na hora e `pressBack` assume sucesso do tap; jornada pode gravar caminho errado.

4. Low / P3 / Resource lifecycle
   Location: `app/src/main/java/app/carlauncher/ThemeViewModel.kt:85`
   Coletores permanentes anulam o `WhileSubscribed` dos `stateIn`; upstream (DataStore + ticker) fica ativo enquanto a Activity viver.

5. Low / P3 / Documentation
   Location: `docs/testes-no-carro.md:341`
   Referência a `docs/specs/startup-baseline.md`, que é gitignored — link quebrado no repositório.
