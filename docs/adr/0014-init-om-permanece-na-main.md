# ADR 0014: Init do Organic Maps permanece na main — tentativa off-main refutada

- **Contexto:** A medicao de campo exigida pelo ADR 0013 chegou
  (`docs/specs/logs-test1/startup_metrics.jsonl`, TS18): o bloco
  loadLibrary+`init()` do OM na main custou ~2,7 s contiguos logo apos
  o primeiro frame (loadlib 844 ms + init nativo 1.895 ms) e o
  `home_ready` so aconteceu depois do bloco — o init na main e o
  gargalo dominante do boot interativo. A unica exigencia de main
  thread documentada no codigo do SDK era o
  `ProcessLifecycleOwner.addObserver` no FINAL do `init`, o que
  sugeria a viabilidade de rodar o init numa thread dedicada.

- **Experimento (implementado e validado em emulador, x86_64 API 29):**
  init completo (clinit/loadLibrary + espera de storage + `om.init()`)
  numa thread dedicada `om-init` viva pelo processo, com tolerancia ao
  `IllegalStateException` do enforcement de lifecycle (registrando o
  observer manualmente na main — ele so chama `nativeOnTransit`) e com
  todas as chamadas de `MapManager` roteadas para a mesma thread
  (o storage nativo tem thread-checker fatal capturado na thread do
  init — `g_framework.thread_check()` no MapManager.cpp).

- **Resultado: REFUTADO.** O init completa, mas a primeira task de GUI
  postada pelo core para a main morre com
  `JNI DETECTED ERROR: thread main using JNIEnv* from thread om-init`
  (fatal; em `UiThread.nativeProcessTask`). A ponte JNI do SDK captura
  estado thread-affine no init alem do storage — o desenho inteiro
  assume init na main (como o app oficial faz). O misuse de `JNIEnv*`
  e UB real, nao artefato de CheckJNI: em release nao ha abort mas o
  comportamento e indefinido — inaceitavel numa unidade de carro.
  Nao ha workaround externo: o comportamento esta compilado no `.so`.

- **Decisao: o init permanece integralmente na main thread.** O freeze
  de ~2,7 s no boot frio e um custo estrutural do SDK 0.3.1. Reordenar
  o init para depois do primeiro frame nao ganha nada: a composicao da
  HOME ja completa no primeiro frame — o freeze seguinte bloquearia
  interacao do mesmo jeito, e o engine ficaria pronto mais tarde pelo
  mesmo total (trabalho serial na main e constante). A alavanca de
  boot que resta e o outro lado da equacao: o custo de startup do
  proprio app (composicao, baseline profile) — nao o OM.

- **Conhecimento registrado (custo de uma investigacao, nao repetir):**
  - O unico requisito de main no `init()` do SDK e o `addObserver` do
    lifecycle no fim — mas isso NAO basta para tirar o init da main,
    porque a ponte JNI inteira e thread-affine no init (ver Resultado).
  - A thread "Gui" do core nativo e sempre o main looper
    (`GuiThread.cpp`/`PlatformGuiThread.cpp`: postam via
    `UiThread.forwardToMainThread` de qualquer thread).
  - `OrganicMaps.<clinit>` e a unica classe que faz
    `System.loadLibrary("organicmaps")` — controlar a thread do clinit
    controla a thread do carregamento, mas nao adianta sozinho.
  - `Start/EndBatchingCallbacks` do MapManager envelopam TODA mutacao
    de download e tem thread-checker proprio capturado no carregamento
    da lib — chamadas de downloader precisam da thread do clinit/init.
  - `arePlatformAndCoreInitialized` so e consumido pelo proprio SDK.
  - Se um dia o upstream tornar o init thread-agnostic (ou o SDK for
    atualizado com correcao), a estrutura pronta estava: thread unica
    dedicada + roteamento do MapManager + observer manual idempotente.
