# Baseline Profile — ciclo de vida

O app usa Baseline Profile (plugin `androidx.baselineprofile` 1.5.0,
benchmark-macro 1.5.0) para AOT dos caminhos quentes: cold start da HOME,
transição para mapa fullscreen e gaveta de apps. O perfil é gerado pelo
módulo `:baselineprofile` (jornadas em
`BaselineProfileGenerator.kt`) e empacotado como
`assets/dexopt/baseline.prof` no APK
`onlineRelease`.

## Regra de ouro

**O perfil é um snapshot do código.** Toda refatoração que toque os
caminhos quentes torna as regras `L...;->` obsoletas e o AOT perde
eficiência **silenciosamente** — nada quebra, só fica mais lento.

Regenerar quando:

- Renomear/mover classes ou métodos dos caminhos de startup e das
  jornadas do gerador (`CarLauncherApp`, `MainActivity`, `AppNavHost`,
  `LauncherScreen`, `AppsScreen`, `OrganicMapsMapScreen`,
  `ThemeViewModel`, `DashboardViewModel`, `MediaRepository`,
  `OrganicMapsRuntime`, `OmTurnSpeaker` e afins).
- Trocar bibliotecas que participam do startup (Compose, Navigation,
  Hilt, Organic Maps SDK, sherpa-onnx).
- Mudar o grafo de telas ou as âncoras das jornadas (contentDescriptions
  "Mapa"/"Apps" na status bar/card).
- Antes de qualquer release.

## Como regenerar

```sh
# Emulador/dispositivo conectado (root ou API 33+):
./gradlew :app:generateOnlineReleaseBaselineProfile
```

(O app hoje tem uma unica flavor, `online` — nao existe task
`generateOfflineReleaseBaselineProfile`.)

Saída: `app/src/<flavor>Release/generated/baselineProfiles/{baseline,startup}-prof.txt`.
O build release seguinte já embute o perfil novo — não é preciso commitar
nada além dos `.txt` gerados (eles ficam em `app/src/`, versionados).

Verificação rápida: `unzip -l app-<flavor>-release-unsigned.apk | grep dexopt`
dever listar `baseline.prof` e `baseline.profm`.

## Notas

- Geração usa a variante `nonMinifiedRelease` (sem R8); o R8 reescreve as
  regras para os nomes ofuscados do APK final.
- O módulo `:baselineprofile` espelha a flavor `online` do `:app`
  para o plugin resolver a variante alvo.
- Workaround no `app/build.gradle.kts`: o plugin registra um srcDir
  inválido (`provider(?)`) no Kotlin source set `nonMinifiedRelease` que
  quebrava o KSP; o `afterEvaluate` ao final do arquivo o remove.
  Remover esse bloco se o plugin for atualizado e o bug não existir mais.
- Jornada e medições de startup: ver `docs/startup-baseline.md`.
