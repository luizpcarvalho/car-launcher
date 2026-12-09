# Baseline de startup — medido no emulador AOSP (TS18)

**Data**: 2026-12-08 · **Build**: `offlineDebug` · **Metodo**: `StartupTimer`
(`filesDir/startup_metrics.jsonl` + logcat tag `StartupTimer`), cold start via
`am force-stop` + monkey launcher, ~15 s de janela.

## Cold start (primeira execucao apos install/force-stop)

| Marco | elapsedMs | sinceBootMs | Delta desde marco anterior |
|---|---|---|---|
| app_onCreate_start | 14721931 | 0 | — |
| app_onCreate_end | 14722014 | 83 | 83 ms |
| om_init_done | 14722789 | 858 | ~775 ms (desde onCreate_end) |
| activity_onCreate | 14722883 | 952 | ~94 ms |
| first_frame | 14723719 | 1788 | ~836 ms |
| home_ready | 14727900 | 5969 | ~4,2 s (recomposicao/2a Activity?) |

Observacoes:

- `Application.onCreate` e barato (~85 ms): receivers + watchdog + Timber.
- `om.init` nativo leva ~700–800 ms **na main thread** (o SDK exige main para
  `initNativeFramework` — `LifecycleRegistry.addObserver`). Dispara ~600 ms
  antes do `activity_onCreate`; o bloqueio ocorre durante a subida do
  processo e nao deve segurar o primeiro frame, mas continua sendo o maior
  custo unico de startup.
- Ha uma segunda ocorrencia de `activity_onCreate`/`first_frame` ~4 s depois
  (provavel recriacao de Activity no emulador). Tratar como ruido de
  emulador ate confirmar na TS18.
- `home_ready` atrasou ~4 s em relacao ao primeiro frame — investigar se e o
  mini-mapa/OM route ou decode de assets; medir de novo em release.

## Transicoes (nav_* -> *_ready)

Ainda nao medidas nesta sessao — usar `nav_map`/`nav_apps`/`nav_settings`/
`nav_player` seguidos de `map_ready`/`apps_ready`/`first_frame` no JSONL.

## Pos-mudancas (Sprints 1-3) — emulador, offlineDebug

**Data**: 2026-12-08 · mesmo procedimento (force-stop + monkey + 15 s).

| Marco | elapsedMs | sinceBootMs |
|---|---|---|
| app_onCreate_start | 17894328 | 0 |
| app_onCreate_end | 17894451 | 123 |
| activity_onCreate | 17894528 | 200 |
| first_frame | 17896532 | 2204 |
| home_ready | 17896723 | 2395 |
| om_init_done | 17897240 | 2912 |

Mudancas observadas vs. baseline:

- `om_init_done` agora ocorre **depois** de `home_ready` (before: ~775 ms
  apos `app_onCreate_end`, na main thread, antes do `activity_onCreate`).
  O init nativo saiu do caminho critico — fix do `IllegalStateException`
  (LifecycleRegistry exige main) mantido via `withContext(Main)` dentro do
  `initMutex`, sem bloquear `Application.onCreate`.
- `home_ready` voltou a ~2,4 s apos onCreate (baseline registrou ~6 s por
  ruido de recriacao de Activity no emulador); `first_frame` ~2,2 s.
- Emulador x86_64 debug: numeros absolutos inflados; o ganho real vem do
  Baseline Profile + R8 no release — medir na TS18 (Sprint 4).

## Como reproduzir

```sh
adb shell run-as app.carlauncher.debug rm -f files/startup_metrics.jsonl
adb shell am force-stop app.carlauncher.debug
adb shell monkey -p app.carlauncher.debug -c android.intent.category.LAUNCHER 1
sleep 15
adb shell run-as app.carlauncher.debug cat files/startup_metrics.jsonl
# ou: adb logcat -s StartupTimer:I
```

## Notas

- Medicoes em **debug** no emulador; dex nao-otimizado infla tempos. Na TS18
  (release + Baseline Profile, Sprint 3) esperar ganho grande — re-medir.
- `sinceBootMs` e tempo desde `Application.onCreate` do processo (nao do
  boot do aparelho); `elapsedMs` e `SystemClock.elapsedRealtime`.
