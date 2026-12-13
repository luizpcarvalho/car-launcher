# Plan: Bugs de campo — resume de música e picker de papel de parede

**Generated**: 2026-12-13 (rev. 3 — revisão crítica do plano)
**Fonte**: relato do usuário + `field-debug.log` capturado na TS18
**Complexity**: Média/Alta (hardware real + experimento de campo)
**Branch**: `feat/organic-maps` — um commit por task (regra 2)

## Dispositivo confirmado (header do field-debug.log)

`sprd s9863a1h10_Natv` — **Android 10, SDK 29**, build
`QP1A.190711.020`, release-keys. APK de campo: `assembleOnlineDebug`
(instalação manual na unidade — sem adb).

## Bug 1 — música pausada retoma / probe play()+pause() audível

### O que o log prova

- `a2dp=off` em 100% das linhas (a TS18 nunca expõe
  `TYPE_BLUETOOTH_A2DP`); outputs = `1,2,4`.
- **Probe no boot/conexão** (23:05:11 e 23:27:04):
  `onConnected` → `state=STOPPED/PAUSED` → `wake play(): probe` →
  `state=PLAYING` ~1,3–1,5 s depois → `wake pause(): probe pause()`
  aos 1200 ms fixos → `PAUSED`. O pause sai **antes** do PLAYING
  chegar — blip audível ~0,3–0,9 s.
- **Reconexão dispara probe em sessão pausada**: 23:27:04
  `onConnected` → `state=ERROR→NONE→PAUSED` → `probe (PAUSED)` →
  `play()` → música retoma ~1 s → `pause()`. O `reset()` do waker a
  cada `MediaController` novo zera `probeSent`/`seenPlaying`.
- **Nos toggles PAUSED↔PLAYING durante o uso não há linha `wake`** —
  o app não envia transporte na navegação. O resume percebido como
  "ao mudar de página" é o probe pós-reconexão da sessão AVRCP.
- `btAutoPlay` está **desligado** na unidade. Escopo desejado:
  auto-resume só no boot/conexão BT genuína — nunca em re-attach.

### Regra de produto confirmada

- Música pausada (usuário ou probe) **só volta por ação do usuário**.
- O probe play()+pause() existe para acordar a saída MCU e vincular
  o SWC (ADR 0010). **Prioridade: alternativa sem áudio; fallback:
  menor janela play→pause possível.**

## Bug 2 — picker de papel de parede vazio

### O que o log prova

```
wallpaper: scan: 0 imagens (raw=0)
wallpaper: store=0 files=0 sdk=29 perm=true topDirs=-1
```

- `perm=true`; `store=0` (ROM não roda media scanner).
- `files=0` + `topDirs=-1`: `File.listFiles()` no root retorna
  **null** — scoped storage no Android 10 bloqueia até listagem de
  diretório para apps targetSdk≥30.
- **`MANAGE_EXTERNAL_STORAGE` exige API 30+ — indisponível na TS18**;
  `requestLegacyExternalStorage` ignorado com targetSdk 36.

## Sprint 1: Alternativas ao probe play()+pause() (prioridade)

**Goal**: acordar MCU/SWC sem blip de áudio (ou blip ≤ ~200 ms) e
nunca retomar música pausada; probes só em conexão BT genuína.

**Demo/Validation**: TS18, BT conectado, Play Music pausado → SWC
funciona sem áudio; PLAYING→PAUSED → navegar páginas → nada;
reconnect AVRCP → zero `wake` no FieldLog; sessão nova pós-boot →
wake acontece.

### Task 1.0: Seletor de variante de probe (infra de experimento)

- **Location**: `feature/media/.../data/AvrcpAudioWaker.kt`,
  `core/data/.../prefs/MediaPreferences.kt`,
  `feature/settings` (seção debug visível só em `BuildConfig.DEBUG`)
- **Description**: hoje cada variante exigiria rebuild+reinstall por
  teste de campo — caro. Criar enum `WakerProbeVariant`
  (`PLAY_PAUSE_FIXED` = comportamento atual, `SEEK_ONLY`,
  `PLAY_PAUSE_INSTANT`, `PLAY_THEN_PAUSE_ON_PLAYING`,
  `PLAY_ONCE_PER_BOOT`) persistido em `MediaPreferences` e exposto
  numa seção de debug das Configurações (só debug build) — uma
  instalação testa todas as variantes. O waker lê a variante ao
  disparar o probe e loga `variant=` no FieldLog.
- **Dependencies**: nenhuma.
- **Acceptance Criteria**: trocar a variante nas Configurações muda
  o comportamento sem reinstall; build release não mostra a seção.
- **Validation**: troca de variante refletida em nova linha `wake`
  no FieldLog; `:feature:settings:testDebugUnitTest`.

### Task 1.1: Matriz de experimentos na TS18

- **Location**: `AvrcpAudioWaker.kt` (implementação das variantes)
- **Description**: para cada variante, disparar o probe (forçar
  nova sessão AVRCP: desconectar/reconectar BT ou restart do app)
  e verificar na TS18: (a) SWC/botão de mídia do volante funciona;
  (b) nenhum áudio audível (ou medir o blip). Detalhes:
  1. `SEEK_ONLY`: `transportControls.seekTo(posição atual do
     playbackState)` — só se `actions` tiver `ACTION_SEEK_TO`;
     posição = `playbackState.position` (seek no-op de faixa).
  2. `PLAY_PAUSE_INSTANT`: `play()` seguido de `pause()` ~0–100 ms
     (sem handler delay — chamadas binder consecutivas).
  3. `PLAY_THEN_PAUSE_ON_PLAYING`: `play()`; o `pause()` sai no
     primeiro callback `STATE_PLAYING` + 150–300 ms (flag
     `probePausePending`), com fallback de timer de ~2 s se PLAYING
     nunca chegar; cancelar se NONE/ERROR.
  4. `PLAY_ONCE_PER_BOOT` (controle): probe atual mas com latch —
     uma vez acordada, nunca mais probe nesta conexão BT.
- **Dependencies**: Task 1.0.
- **Acceptance Criteria**: ≥1 variante acorda SWC sem áudio audível
  (ou blip ≤ ~200 ms); resultado de cada uma anotado em
  `docs/testes-no-carro.md` com timestamp do FieldLog.
- **Validation**: FieldLog `wake ... variant=X` + teste manual do
  volante; se nenhuma variante sem áudio funcionar, documentar o
  menor blip obtido e aprovar com o usuário.

### Task 1.2: Gate de "conexão BT genuína" para probes e btAutoPlay

- **Location**: `AvrcpAudioWaker.kt`, `MediaSessionRegistry.kt`,
  `AvrcpMediaBrowser.kt`, `core/common/.../media/MediaAccessPolicy.kt`
- **Description**: o resume indevido vem de `reset()`+probe a cada
  `MediaController` novo. Implementar:
  - **Latch por conexão BT**: flag persistida (reusar
    `WakerStateStore` + `BootSessionPolicy`) — uma vez acordada
    (PLAYING observado), probes ficam suprimidos até ACL disconnect
    ou novo boot.
  - **Sinal de conexão real**: receiver de
    `BluetoothDevice.ACTION_ACL_CONNECTED/DISCONNECTED` no registry
    (manifest não precisa — receiver dinâmico; verificar permissão
    na API 29 em campo; fallback: `BluetoothAdapter
    .getProfileProxy(A2DP)` ou tratar session-gone→attach como
    conexão nova somente se > N s desde o último attach).
  - `btAutoPlay` (ligado) segue a mesma regra: play automático só em
    conexão BT nova/boot — re-attach nunca retoma música pausada.
- **Dependencies**: Task 1.1 (variante vencedora define o comando).
- **Acceptance Criteria**:
  - Novas regras de decisão em função pura testável
    (`AvrcpWakerPolicy`/novo `BtConnectionPolicy`).
  - Reconnect AVRCP com música pausada → zero `wake`.
  - Conexão BT nova / primeiro boot → wake acontece.
- **Validation**: `:core:common:test`, `:feature:media:testDebugUnitTest`,
  ktlint/detekt; reprodução na TS18 com FieldLog.

### Task 1.3: Regressão do wake de boot (ADR 0010)

- **Location**: `docs/testes-no-carro.md`
- **Description**: cenário original — celular conecta após boot,
  A2DP passivo, SWC inerte → nosso wake destrava MCU/SWC. Confirmar
  com a variante final.
- **Dependencies**: Tasks 1.1–1.2.
- **Acceptance Criteria**: checklist executado na TS18.
- **Validation**: `docs/testes-no-carro.md`.

## Sprint 2: Picker de papel de parede (API 29)

**Goal**: grade populada com as imagens de Download/DCIM/Pictures —
**sem** `MANAGE_EXTERNAL_STORAGE` (indisponível na API 29).

**Demo/Validation**: TS18 → Configurações → Papel de parede →
Escolher imagem → thumbnails das fotos.

### Task 2.1: Diagnóstico round 2

- **Location**: `WallpaperPickerDialog.kt`
- **Description**: enriquecer `FieldLog` com:
  `Environment.getExternalStorageState()`, path real de
  `getExternalStorageDirectory()`, `listFiles()`/`isDirectory` por
  raiz candidata (`/sdcard`, `/storage/emulated/0`, `/mnt/sdcard`,
  `/mnt/media_rw/sdcard`, `/storage/sdcard1`, `/mnt/usb*`,
  `/mnt/sd*`), exceções, e contagens `MediaStore.Files`
  (`MEDIA_TYPE=IMAGE`) vs `MediaStore.Images` por volume.
- **Dependencies**: nenhuma (paralela à Sprint 1).
- **Acceptance Criteria**: log diz se existe path legível ou se só
  resta MediaStore/provider/scanFile.
- **Validation**: nova captura de `field-debug.log`.

### Task 2.2: `MediaScannerConnection.scanFile` → MediaStore

- **Location**: `WallpaperPickerDialog.kt`
- **Description**: hipótese principal. Fluxo assíncrono em 2 fases:
  1. Ao abrir o picker (ou ao detectar grade vazia), chamar
     `MediaScannerConnection.scanFile(context, paths, null,
     callback)` com as raízes conhecidas (DCIM, Pictures, Download,
     `/sdcard` root). O MediaProvider (system) indexa o que não
     podemos listar; o callback devolve `content://` URIs — logar
     contagem no FieldLog.
  2. Reconsultar `queryMediaStore` periodicamente (ex.: a cada 500 ms
     por até ~15 s) até popular; mostrar "Indexando imagens…" no
     diálogo durante a espera.
  - Risco a validar em campo: se `scanFile` não for recursivo nesta
    ROM, enumerar subdiretórios fixos conhecidos (DCIM/Camera,
    DCIM/Screenshots, Pictures/*) — não dá para listar subdirs, então
    a lista é curada.
- **Dependencies**: Task 2.1.
- **Acceptance Criteria**: grade lista as imagens reais após o scan.
- **Validation**: FieldLog + teste visual na TS18.

### Task 2.3: Fallbacks se o scan não resolver

- **Location**: `WallpaperPickerDialog.kt`
- **Description**, em ordem:
  a) `ActivityResultContracts.GetContent` (`image/*`) →
     `ACTION_GET_CONTENT` — contrato antigo, pode resolver para a
     galeria da ROM sem DocumentsUI; retorna `content://` direto para
     `WallpaperStore.import` (já suportado). Botão "Escolher na
     galeria" quando a grade vier vazia.
  b) Providers de galeria da ROM via `PackageManager`
     (`CATEGORY_APP_GALLERY` / authorities conhecidas) — só se (a)
     falhar.
  c) Raízes alternativas de storage conforme Task 2.1.
- **Dependencies**: Task 2.1; paralela a 2.2 conforme resultado.
- **Acceptance Criteria**: ≥1 caminho lista ou importa imagens.
- **Validation**: teste manual; `testes-no-carro.md`.

### Task 2.4: Ajustes finos do picker

- **Location**: `WallpaperPickerDialog.kt`, `strings.xml`
- **Description**: `.avif`/`.jfif` em `IMAGE_EXTENSIONS`; logar
  exceções de `listFiles`; strings novas em pt-BR
  ("Indexando imagens…", "Escolher na galeria", estados de permissão).
- **Dependencies**: Tasks 2.2–2.3.
- **Acceptance Criteria**: sem regressão no emulador; pt-BR.
- **Validation**: ktlint/detekt; smoke no emulador.

## Testing Strategy

- **Unit (JVM)**: regras novas do waker em `AvrcpWakerPolicyTest`/
  `MediaAccessPolicyTest`/`BtConnectionPolicyTest`.
- **Estático**: `ktlintCheck`, `detekt`, `:core:common:test`,
  `:feature:media:testDebugUnitTest`,
  `:feature:settings:testDebugUnitTest`.
- **Emulador**: `assembleOnlineDebug` + smoke (estados de mídia
  intactos; picker popula — emulador tem scanner).
- **Carro (regra 9 — obrigatório)**: bugs só se validam na TS18.
  Itens em `docs/testes-no-carro.md`: (a) SWC acorda sem/sem-ruído;
  (b) pause→navegação não retoma; (c) reconnect não dispara probe;
  (d) picker lista imagens; (e) regressão do wake de boot.

## Potential Risks & Gotchas

- **O wake pode exigir stream A2DP real**: se a SPRD só ativa o MCU
  com áudio fluindo, variantes "sem som" falham — fallback é o pause
  reativo (menor janela) e aceitação de blip ~200–400 ms. A matriz
  existe para descobrir; não assumir resultado.
- **`seekTo` pode trocar de faixa** em players que interpretam SEEK
  mal — usar posição atual exata e validar faixa não pulou.
- **`scanFile` pode não recursar** nesta ROM — fallback de subdirs
  curados; o callback por arquivo permite medir progresso real.
- **`ACTION_GET_CONTENT`** pode abrir galeria com UX estranha —
  fallback, não fluxo principal.
- **ACL broadcasts**: verificar recebimento na API 29 em campo
  (ROM SPRD pode não emitir); fallbacks documentados na Task 1.2.
- **Variantes de experimento não podem vazar para release**: seção
  debug gated por `BuildConfig.DEBUG`; enum default = comportamento
  atual até a decisão.
- **FieldLog trunca em 256 KB**: reproduzir após restart do app.
- **Se após a correção o resume persistir**: causa externa (pilha
  BT/head unit) — reabrir investigação; o log prova que nosso app
  não envia transporte na navegação.

## Rollback Plan

- Bug 1: mudanças confinadas a `AvrcpAudioWaker`/`AvrcpWakerPolicy`/
  registry/`MediaPreferences` — `git revert` por commit; variante
  default preserva comportamento atual.
- Bug 2: mudanças confinadas a `WallpaperPickerDialog`/strings —
  reverter volta ao picker atual.
