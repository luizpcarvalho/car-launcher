# Review — fixes de campo rodada 2 (lease de GPS, locale pt-BR, máquina de modos, FieldLog)

- **Plano de referência:** `docs/specs/task-car-launcher.md` (spec mestre; estes commits são correções de campo fora de uma etapa formal)
- **Commits revisados:** `58f33f2..HEAD` (4 commits: FieldLog + reversão do backoff de mídia + instrumentação, lease de localização acquire/release, locale pt-BR nos anúncios via reflexão, máquina de modos orientada a eventos)
- **Data:** revisão das alterações recentes na branch `feat/organic-maps`

## Hints for a reviewer

Rodada de correções validada em emulador após teste de campo na TS18: o GPS morria no meio da navegação (dispose do mini-mapa chamava `locationHelper.stop()`), os anúncios saíam em inglês (locale de notificações do core OM nunca era definido) e a máquina de modos de posição oscilava FOLLOW <-> FOLLOW_AND_ROTATE inundando a main thread. A solução introduz contagem de referências para o GPS compartilhado, reflexão no nativo privado do SDK para fixar pt-BR e uma máquina de estados guiada por eventos em vez de loop síncrono.

## General

Trabalho sólido — as três causas raiz foram identificadas com evidência (FieldLog no emulador e na TS18) e não por chute, e os comentários no código explicam bem o porquê de cada decisão não óbvia. A máquina de modos orientada a eventos é a abordagem certa para um `nativeSwitchToNextMode` assíncrono.

Pontos transversais:

1. **Regressão na interação de pan — CONFIRMADA em emulador** — ver comentário na linha 440 do `OrganicMapsRuntime.kt`. Reproduzido: ao arrastar o mapa ele volta ao puck 3-4 vezes até o orçamento de `modeSteps` estourar (`desiredMode=null`), e o botão de centralizar rearma `desiredMode` repetindo o ciclo. O código anterior só corrigia `FOLLOW -> FOLLOW_AND_ROTATE`, o que respeitava o pan manual. Corrigir antes do próximo APK de campo.

2. **Reflexão em método privado do SDK** (`OmTurnSpeaker.applyNotificationLocale`): funciona hoje e o AAR mantém todos os métodos via `-keep`, mas é acoplamento frágil a uma versão específica do `organicmaps-sdk`. A leitura de volta via `nativeGetTurnNotificationsLocale` logada no FieldLog é uma boa mitigação — se um upgrade do SDK renomear o método, o log mostra `locale anuncios=...` divergente do pedido. Aceitável, só registrar quebrou silenciosamente seria pior; hoje já está coberto.

3. **Validação pendente na TS18** — os três fixes foram verificados no emulador; o comportamento real (GPS durante rota, anúncios em pt-BR, pan manual) precisa do teste de campo. O `field-debug.log` cobre os três pontos.

## Comments

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:440**

CONFIRMADO em emulador: `requestModeStep()` em TODO evento de modo faz o app corrigir `NOT_FOLLOW` (pan manual do usuário). Repro: arrastar o mapa -> volta ao puck 3-4x até `modeSteps` estourar e `desiredMode` zerar; `recenterOnVehicle` rearma e repete. O código anterior só corrigia `newMode == FOLLOW && alvo == FOLLOW_AND_ROTATE`. Sugestão: auto-avançar só durante transição deliberada (flag `modeAdvancing` ligada ao atribuir `desiredMode`, desligada ao alcançar o alvo/desistir) ou manter o gatilho restrito a `FOLLOW -> FOLLOW_AND_ROTATE`; pan para `NOT_FOLLOW` não deve ser corrigido, igual ao app oficial. WDYT?

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:106**

Em `acquireLocation`, o `locationHolds++` acontece antes da checagem de permissão. Se a permissão for negada (ou ainda não concedida), o hold é contado mas `start()` nunca é chamado — e acquires seguintes retornam cedo em `locationHolds++ > 0` sem nunca retentar o start. Ou seja: permissão concedida depois, com consumidores ativos, deixa o GPS desligado até todos liberarem e readquirirem. Como os callers sempre pareiam acquire/release, o count precisa continuar, mas dá para retentar o start: manter um `locationStarted` e, em vez de retornar cedo, chamar `start()` quando `!locationStarted && hasLocationPermission(ctx)`.

**core/ui/src/main/kotlin/app/carlauncher/core/ui/debug/FieldLog.kt:57**

`file.appendText(...)` é I/O de disco síncrono na thread do caller — e vários call sites rodam na main (`navInfoLoop` a cada ~10 s, `announceTurnNotifications` por tick de navegação, picker de wallpaper). O cache do `File` eliminou o stat, mas a escrita continua. No debug o StrictMode já estava logando violações de disk-read neste caminho; na TS18 é jank pequeno mas desnecessário. Sugestão: dentro de `FieldLog.log`, despachar a escrita para um dispatcher de fundo (ou documentar que o custo é aceito por ser raro). O lock atual já serializa, então mover o corpo para `scope.launch(Dispatchers.IO)` é trivial.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt:434**

`navLocationHeld` só é adquirido quando o `navigationListener` recebe `active=true`. Se a navegação já estiver ativa quando `attach()` rodar (ex.: processo reiniciado com estado de rota restaurado pelo core), o listener pode não reenviar o evento e o lease de navegação nunca é adquirido — o GPS fica dependendo só dos hosts de UI. Edge case improvável, mas vale um comentário ou um check de `RoutingController.get().isNavigating()` no attach para cobrir.

**feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:396**

No caminho de desistência (`inalcancavel`), `desiredMode` vai a `null` mas `desiredHeadingFollow` continua `true` — a rotação fica morta silenciosamente até o usuário togglear a preferência, dar recentralizar ou reabrir a tela que chama `syncHeadingFollow`. Como o alvo é alcançável na TS18 isso é teórico, mas se acontecer em campo (ex.: modo rejeitado pelo core sem heading válido) não há retry. Sugestão: rearmar `desiredMode` na próxima chamada de `syncHeadingFollow`/`recenterOnVehicle` já cobre os casos manuais; se quiser auto-recuperação, um retry espaçado aqui resolveria.

## Issue Summary

1. High / P1 / Regressão de comportamento (confirmada em emulador)
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:440`
   `requestModeStep()` incondicional em todo evento de modo corrige `NOT_FOLLOW` (pan manual do usuário): o mapa volta ao puck 3-4x até o orçamento estourar, e `recenterOnVehicle` rearma o ciclo. Regressão em relação ao gatilho anterior restrito a `FOLLOW -> FOLLOW_AND_ROTATE`.

2. Medium / P2 / Edge case
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:106`
   `acquireLocation` conta o hold antes de checar permissão; permissão concedida depois nunca retenta `start()` enquanto houver holds — GPS fica desligado silenciosamente.

3. Medium / P3 / I/O na main thread
   Location: `core/ui/src/main/kotlin/app/carlauncher/core/ui/debug/FieldLog.kt:57`
   `appendText` síncrono em disco chamado de contextos na main thread; StrictMode já flagra o caminho no debug.

4. Low / P3 / Edge case
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRoute.kt:434`
   Lease de navegação depende de evento `active=true`; se a rota já estiver ativa no attach, o GPS fica sem a retenção dedicada.

5. Low / P3 / Comportamento degradado silencioso
   Location: `feature/map/src/main/kotlin/app/carlauncher/feature/map/organicmaps/OrganicMapsRuntime.kt:396`
   Após desistir do alvo, `desiredMode=null` com `desiredHeadingFollow=true` — rotação morta até intervenção manual, sem retry.
