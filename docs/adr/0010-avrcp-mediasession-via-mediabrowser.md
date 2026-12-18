# 0010 — Sessão AVRCP via MediaBrowser do media center

- Data: 2026-12-10
- Status: aceita

## Contexto

Na TS18, após reboot com o celular conectado via Bluetooth, o card de
mídia não reproduzia nem exibia metadados — era preciso abrir o player
Bluetooth de fábrica para a sessão aparecer. A causa: a sessão AVRCP só
era publicada em `MediaSessionManager.getActiveSessions` depois que o
player de fábrica criava/ativava a sessão.

O polling de 1 s adicionado como paliativo (`MediaRepository`) não
resolveu a causa raiz: a sessão simplesmente não existia para o
`getActiveSessions`.

Investigação via adb no modo engenharia da unidade mostrou que o media
center do sistema (`com.android.bluetooth`) expõe um
`MediaBrowserService` exportado e sem permissão:

```
com.android.bluetooth/.avrcpcontroller.BluetoothMediaBrowserService
```

## Decisão

`AvrcpMediaBrowser` conecta via `android.media.browse.MediaBrowser` a
esse componente, obtém o `MediaSession.Token` em `onConnected()` e
instancia um `MediaController` diretamente — sem passar por
`getActiveSessions` nem por notification access. O
`MediaSessionRegistry` mescla esse controller com os das sessões
normais (dedup por `packageName`, já que o mesmo pacote pode aparecer
nos dois caminhos) e registra callbacks próprios; `onSessionDestroyed`
chama `invalidate()` para reconectar e obter token fresco.

O loop de polling de `MediaRepository` foi removido — as mudanças de
metadata/estado chegam via `MediaController.Callback`.

## Consequências

- Card de mídia funciona para áudio BT/A2DP logo após o boot, sem
  abrir o player de fábrica (a validar 🧑 na TS18).
- Reconexão com retry de 10 s se o serviço cair ou a sessão for
  destruída; custo é um bind IPC ocasional, não polling.
- Se a ROM não tiver esse serviço (ou `onGetRoot` negar), o caminho
  AVRCP simplesmente não produz controller — comportamento igual ao
  anterior, sem crash.
- `openSourceApp()` para `com.android.bluetooth` é no-op (o pacote não
  tem launcher activity) — esperado.

## Emenda (2026-12-10, validação em campo na TS18)

O caminho funcionou: metadados e progresso aparecem assim que a sessão
AVRCP existe, sem abrir o player. Porém, quando o celular dá play logo
após o boot da unidade, o A2DP Sink do media center fica em modo
passivo — não sai som e os controles do volante (SWC) ficam
desvinculados até um comando de transporte chegar à sessão.

Solução: `AvrcpAudioWaker` envia um comando de transporte **uma vez
por ativação** ao detectar `STATE_PLAYING` (`play()`, no-op para o
celular) — flags rearmadas em STOPPED/NONE/ERROR ou troca de
controller. Para o celular é no-op (AVRCP idempotente); para a pilha
BT da TS18 funciona como o "despertar" que requisita AudioFocus e
ativa a saída MCU — mesmo efeito observado ao tocar play/pause no
card.

Terceira emenda (mesma data, 2ª rodada de campo): `pause()` como probe
não vinculou o SWC — só `play()` tem esse efeito, provavelmente porque
a TS18 só registra o AVRCP target quando há fluxo real de áudio
(A2DP). O probe de `PAUSED`/`STOPPED` passa a ser `play()` sempre;
com `btAutoPlay` desligado um `pause()` é enviado ~1,2 s depois
("blip" de áudio que vincula o SWC sem deixar a música tocando), e
com `btAutoPlay` ligado a música simplesmente continua. Em campo,
`btAutoPlay` também revelou uma pausa externa 1–2 s após o início —
cada estado observado agora vai para o `field-debug.log`
(`AvrcpMedia: state=...`) para diagnóstico.

Quarta emenda (mesma data, 3ª rodada de campo): probe `play()`→`pause()`
**validado** — blip de ~1,5 s e SWC funcionando sem interação. Restavam
dois problemas: (a) pausa fantasma ~3 s após `play()` com `btAutoPlay`
(externa — não emitida pelo launcher), e (b) o Android matava o processo
em background, refazendo o probe a cada troca de app. Adicionado
`KeepAliveService` (FGS `specialUse`, notificação IMPORTANCE_MIN) para
manter o processo vivo, e log de `a2dp=on/off` (`AudioManager.getDevices`)
em cada estado/comando para investigar a pausa fantasma — suspeita: a
TS18 desiste do roteamento A2DP e envia `pause` AVRCP por timeout.

Quinta emenda (mesma data, 4ª rodada): corrigido o "pause que volta
sozinho" — quando o controller anexava já com música tocando, o
`PLAYING` não consumia `probeSent`, então o primeiro `PAUSED` do usuário
disparava o probe `play()` e revertia a pausa. Nova flag `seenPlaying`:
o probe de `PAUSED`/`STOPPED` só vale se a sessão nunca tocou na
ativação. Adicional: `a2dp=` sempre `off` (TS18 não expõe
TYPE_BLUETOOTH_A2DP via AudioDeviceInfo) — agora loga-se a lista de
tipos de saída uma vez por ativação; crashes passam a ir também para o
`field-debug.log` via `FieldLog.logSync` (o `crash-log.txt` interno é
inacessível sem adb).

O `MediaSessionSnapshot` ganhou `hasMetadata` e o
`MediaSessionSelector` passou a exibir sessão PAUSADA com metadados
mesmo sem histórico — o card mostra a faixa pausada e o play já
funciona.

Sexta emenda (experimento, toggle `swcProxyEnabled`): `SwcProxySession`
cria uma `MediaSession` local ativa em `STATE_PAUSED` com máscara de
transporte — hipótese de que o MCU da TS18 consulta a pilha de sessões
do Android antes de encaminhar `KEYCODE_MEDIA_*` do volante. O callback
repassa as teclas ao `transportControls` do controller AVRCP (play real
abre o A2DP/MCU, dispensando o blip do probe), espelha metadata/estado
do remoto e faz um pedido de audio focus transitório + abandono ao
conectar o controller (possível handshake exigido pela firmware). A
sessão é filtrada por `packageName` no `MediaSessionRegistry` para não
virar fonte de mídia no card. Se o campo confirmar, o probe do waker
pode ser desligado; se não, o toggle volta ao estado desligado.

Sétima emenda (resultado de campo, TS18): **hipótese refutada**. Com o
toggle ligado, a sessão proxy ativou normalmente (`sessao criada`,
`controller AVRCP attach`, `focus handshake result=1` — a ROM concedeu
o foco transitório), mas **nenhum** `KEYCODE_MEDIA_*` chegou ao
callback durante o uso do volante — as teclas são entregues
-diretamente- à sessão AVRCP do `com.android.bluetooth`, que também é
uma MediaSession ativa e tem precedência. O SWC funciona porque o
probe do waker ativa o caminho de áudio, não por roteamento de sessão.
Conclusão: o toggle fica desligado por padrão e o `SwcProxySession`
permanece no código apenas como instrumento de diagnóstico; o mecanismo
real do SWC continua sendo o waker. Adicional: corrigido flash de
"permissão ausente" no card de mídia no boot — `hasNotificationAccess`
agora é tri-state (`null` = provider indisponível) e o card fica
otimista no estado "Desconhecido" até a leitura ser definitiva; só
mostra PermissionMissing quando a Settings.Secure responde de fato sem
o nosso listener. E bug de locale que quebrava o batch Open-Meteo em
aparelhos pt-BR (`%.6f` gerava vírgula decimal → HTTP 400).

Oitava emenda (resultado de campo, 14/12): clima **validado** na TS18
(campaign ok=132 failed=0, http=200). Variantes do probe
`PLAY_PAUSE_INSTANT` e `PLAY_THEN_PAUSE_ON_PLAYING` **nao acordaram**
o SWC nesta ROM — hipotese: o `pause()` chega antes da pilha BT
requisitar AudioFocus/vincular o MCU (INSTANT e no-op liquido;
ON_PLAYING pausa ~250 ms apos PLAYING, curto demais). O
`PLAY_THEN_PAUSE_FIXED` (~1,2 s) segue sendo o unico probe que funciona
e permanece o default de producao.

Novo bug de campo: **dessincronia do card de midia** — apos pause no
celular (ou pause do probe), o card seguia exibindo PLAYING com
progresso avancando por alguns segundos ate se recuperar. Duas
contramedidas: (a) `AvrcpMediaBrowser` passou a ter semantica de
substituicao — um novo `MediaController` substitui os anteriores no
registry, eliminando callbacks zumbis com estado congelado (o log de
campo mostrava ~4 eventos identicos por transicao, sugerindo
controllers duplicados); (b) `MediaRepository` ganhou releitura
periodica (2 s) do estado da sessao ativa — a sessao AVRCP e remota e
a ROM pode atrasar/perder callbacks de `PlaybackState`, entao o poll
limita a dessincronia e corrige a deriva da posicao estimada.
Diagnostico adicionado: `MediaRepository` loga a assinatura
`pkg:estado->selecionada` quando muda, e `PermissionMissing` agora
registra `hasAccess`/`sessions` no Timber para confirmar em campo se o
flash ainda ocorre com permissao concedida.

Nona emenda (limpeza pos-campo, 14/12): apos a 8a rodada confirmar que
somente `PLAY_THEN_PAUSE_FIXED` funciona na TS18, todas as variantes de
probe foram removidas — `WakerProbeVariant`, `WakerProbeAction`,
`AvrcpWakerPolicy.resolveProbeAction`, o seletor debug em Configuracoes
e as prefs `waker_probe_variant`/`swc_proxy_enabled`. O waker agora tem
um unico comportamento: `play()` + `pause()` fixo em PAUSED/STOPPED
(~1,2 s), ou `play()` puro com `btAutoPlay`. A feat experimental
`SwcProxySession` (refutada na 7a emenda) foi removida por completo —
classe, wiring no registry, toggle e strings. Sobre reduzir os 1,2 s:
o delay cobre play()->AVRCP->audio no celular->pedido de AudioFocus->
vinculo SWC no MCU, e o evento de vinculo nao e observavel pelo app
(a TS18 nao expoe A2DP via AudioDeviceInfo). As variantes curtas
(INSTANT, ON_PLAYING+250 ms) falharam exatamente por pausar antes do
vinculo completar. Novo log `probe: play->PLAYING em Xms` no
FieldLog mede a primeira perna do pipeline; com esse numero em campo
da para estimar a margem real e so entao tentar reduzir
`PROBE_PAUSE_MS` — a falha e silenciosa (SWC morre sem aviso), entao
cada reducao precisa de validacao no carro.

Decima emenda (analise + pacote de correcoes, 14/12): tres sintomas de
campo novos e as contramedidas implementadas:

1. **"Not provided" + SWC morto no mesmo episodio**: hipotese unificadora
   — callback `onSessionDestroyed` perdido (a ROM ja provou perder
   callbacks) deixa o `MediaController` preso num token morto: metadados
   vazios e transporte sem efeito. Contramedida: a borda `ACL_CONNECT`
   agora **invalida o browser** (`invalidate(freshAttach=true)`, rebind
   em ~2 s) — token fresco garantido na conexao, que e a premissa de
   sincronia imediata. Diagnostico: FieldLog registra a identidade do
   controller em cada attach e a presenca de titulo a cada metadata.
2. **PermissionMissing intermitente no boot**: o settings e re-escrito
   incrementalmente no boot e uma leitura azarada ve a lista sem o nosso
   listener — falso negativo "definitivo". Novo `NotificationAccessTrust`
   (core:common): so 3 negativas CONSECUTIVAS exibem o aviso; null nao
   zera a evidencia mas segue otimista. O poll de 2 s passa a rodar em
   qualquer estado (PermissionMissing nunca mais congela — se autocorrige)
   e o rebuild e protegido por try/catch: excecao de binder nao mata mais
   os coletores. Diagnostico: primeira negativa de cada sequencia loga a
   string crua do settings no FieldLog.
3. **Probe silencioso (experimento)**: durante o probe play/pause o
   volume do stream MUSIC vai a zero e volta ~400 ms apos o pause. Se o
   vinculo do SWC acontece a montante do mixer do Android (hipotese), o
   blip fica fisicamente inaudivel. Invariantes: o valor original so e
   salvo uma vez por janela (probes sobrepostos nao corrompem) e "sem
   pause pendente, sem mute pendente". Validar em campo: se o blip
   continuar, o audio BT da TS18 nao passa pelo mixer e o mute sai.
4. **Probe de NONE (hipotese H2)**: sessao viva sem faixa com ACL de pe
   indica player morto no celular; um unico probe por conexao (latch
   proprio, nao rearma no churn NONE/ERROR) — o play() AVRCP pode
   reavivar o player via media-button dispatch. Gate: so com borda ACL
   observada; ROM que nao emite ACL mantem comportamento anterior.
5. **Cache de capas + dedupe semantica**: `AlbumArtLoader` cacheia a
   capa por ART_URI/faixa (antes redecodificava a cada poll de 2 s) e o
   rebuild so emite quando conteudo muda ou a deriva de posicao excede
   1,5 s — a UI extrapola o progresso sozinha.

### Emenda 2025-12 (campo): experimento do mute REFUTADO — removido

O item 3 acima foi testado na TS18 (logs em `docs/specs/logs-test1/`):
com o volume do stream MUSIC a zero durante toda a janela do probe
(`probe mute: volume 14 -> 0` as 18:37:12.314, restore so as
18:37:14.031 — 800 ms+ de PLAYING com volume zero), o blip continuou
claramente audivel. Somado ao fato de a unidade nunca expor
`TYPE_BLUETOOTH_A2DP` em `getDevices()` (`a2dp=off` em todas as linhas
do log, mesmo com som saindo), a conclusao e definitiva: **o audio BT
da TS18 sai por caminho de hardware (modulo BT -> amplificador), a
montante do mixer do Android** — nenhum controle de volume de stream
do Android cala ou altera esse audio.

Decisao: **toda a maquinaria de mute foi removida** do
`AvrcpAudioWaker` — era custo certo (risco de volume preso em zero se
o processo morresse na janela) com beneficio zero. O blip curto do
probe (~400 ms) fica aceito como preco do vinculo do SWC. O probe
play/pause em si permanece: e ele que vincula os botoes do volante.

Diagnostico novo do episodio "skip backward sem som" (mesma rodada de
campo): a barra de progresso do card interpola localmente, entao ela
andar nao prova reproducao real. O `MediaRepository` passa a amostrar
o `PlaybackState` cru a cada 5 s enquanto toca (`pos: raw= updAge=
speed= buf=` no FieldLog): em reproducao saudavel o celular empurra
posicoes pelo AVRCP e `updAge` renova; se o stream morre no celular,
`updAge` cresce com o estado em PLAYING. Se `updAge` renovar e mesmo
assim nao sair som, a falha esta no caminho BT->MCU da head unit,
fora do alcance do launcher. Nota: o `state=ERROR` de 18:41:24 nos
logs foi o teste intencional de desconectar BT — a morte da sessao e
o re-attach com novo probe 30 s depois sao o comportamento esperado
da reconexao, nao um bug.


### Emenda 2026-12-15 (analise de `logs-test2`): retomada fantasma fora do boot

A rodada `logs-test2` mostrou que o problema nao era apenas o blip
esperado do probe de boot. Apos o probe terminar em PAUSED
(18:17:51), a sessao voltou a PLAYING exatamente no mesmo milissegundo
de um `home_ready` (18:18:17.283), sem nenhum `wake play()` novo do
launcher. Depois, churn `ERROR -> NONE -> PAUSED` voltou a disparar o
probe completo (18:22:18) porque os latches eram zerados nesses estados
transientes. Ou seja, havia dois mecanismos sobrepostos:

1. a propria head unit/firmware pode mandar PLAY AVRCP quando a HOME
   recupera foco/visibilidade ou quando o audio focus de navegacao e
   devolvido;
2. o waker podia rearmar probes em churn de IPC/ROM que nao representava
   uma conexao Bluetooth nova, ampliando o problema.

Decisoes:

- **NONE/ERROR nunca rearmam wake nem probes.** A transicao foi movida
  para `AvrcpWakeLatches` (core:common, testavel em JVM): somente fim
  genuino de sessao ou borda ACL tratada como conexao nova chama
  `reset()`. `STATE_STOPPED` continua rearmando apenas o wake de
  PLAYING, como antes.
- **Interrupcoes do launcher viram eventos sincronos process-wide.**
  `MediaInterruptionEvents` atravessa os modulos independentes: a
  `MainActivity` publica inicio/fim no `ON_PAUSE`/`ON_RESUME` da Activity
  HOME e `OmTurnSpeaker` publica inicio/fim em volta do focus de
  `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`. A entrega e sincrona porque
  uma fila reativa perderia a corrida para a devolucao do audio focus.
- **Pausa restauradora em cauda curta.** `MediaResumeGuardController`
  arma protecao somente se a midia estiver pausada no inicio da
  interrupcao. Ao fim, abre uma janela de 1,2 s se ela continuar pausada
  — ou se tiver virado PLAYING nos ultimos 300 ms, porque no log real a
  retomada fantasma disputa o mesmo milissegundo do retorno da HOME e
  tratar esse caso como play legitimo cancelaria a protecao exatamente
  na corrida-alvo. Uma transicao espontanea para PLAYING na janela recebe
  um unico `pause()` restaurador. Isso nao reintroduz autoplay nem probe:
  e apenas a reversao de uma retomada externa correlacionada ao evento.
- **Play legitimo continua preservado dentro do que e observavel.**
  Play observado ha mais de 300 ms ao fim da interrupcao cancela a
  protecao; play feito pela UI do launcher cancela qualquer protecao.
  Nao ha API que informe se um PLAY AVRCP externo veio do usuario ou da
  firmware, entao a cauda curta e o compromisso deliberado: cobre a
  retomada fantasma e limita a interferencia em um play manual feito
  fora do launcher imediatamente apos voltar a HOME ou no raro caso de
  o callback de midia so chegar colado nesse retorno.

Validacao pendente na TS18: musica pausada -> abrir gaveta/ajustes/app
externo -> voltar a HOME nao pode deixar a musica tocando; teste longo
de TTS com musica pausada idem. O FieldLog deve mostrar `MediaGuard`
com `pausa registrada`, `janela`, `resume externo` e `guard pause
enviado` quando a firmware tentar retomar.

### Emenda 2026-12-16 (analise de `logs-test3`): o gatilho e a Activity, nao a rota Compose

A rodada `logs-test3` separou melhor os mecanismos. Houve **um unico**
`wake play(): probe` no boot; os dois blips seguintes nao foram probes
repetidos, mas transicoes externas para PLAYING depois de bounces de
`onPause`/`onResume` da Activity (23:53:09/10 e 23:53:22/23), revertidas
pelo guarda. O mesmo padrao apareceu ao voltar pelo botao Home fisico:
`onPause`/`onResume` da Activity acontecem centenas de milissegundos antes
do PLAYING externo. Voltar pela navegacao interna nao gera esse bounce e,
na mesma rodada, nao gerou retomada.

A instrumentacao anterior usava `LifecycleResumeEffect` na rota Compose
`home`. Esse sinal era indireto e atrasado: em varios retornos a janela
do guarda so aparecia ~600 ms depois de `home_ready`; em outros nem
aparecia, enquanto o PLAYING externo chegava 30-400 ms apos o bounce da
Activity. Assim, a protecao podia funcionar na primeira tentativa e
perder a corrida nas seguintes — exatamente o comportamento observado.

Decisao: `HOME_RETURN` passa a ser produzido pela propria `MainActivity`
(`Started` em `ON_PAUSE`, `Ended` em `ON_RESUME`) e a instrumentacao da
rota Compose foi removida. Isso cobre tanto o botao Home fisico quanto
saida/retorno de app externo, sem armar protecao em simples navegacao
interna por botoes de voltar. `HomeLife` no FieldLog registra
`activity pause/resume` e `onNewIntent HOME` para distinguir, na proxima
rodada, bounce generico de ciclo de vida de intent HOME explicita.

Limite conhecido: quando a firmware envia PLAY AVRCP por conta propria,
o launcher nao consegue impedir que o audio comece; so consegue enviar
`pause()` assim que a transicao e observada. Portanto um blip curto pode
continuar existindo em cada tentativa externa de retomada, inclusive nos
bounces espurios do boot. A alternativa de nao pausar deixaria a musica
tocando, e mutar o stream Android ja foi refutado porque o audio BT da
TS18 segue caminho de hardware fora do mixer do Android.

### Emenda 2026-12-16 (pesquisa de ecossistema): a retomada depende do launcher — hipoteses e experimento decisivo

Dado novo do usuario: **ate apertar Home estando ja na HOME causa o play**,
e o problema **nao acontece com o widget de midia do launcher de fabrica**.
Como o gatilho persiste sem nenhuma mudanca de ciclo de vida da nossa
Activity, a causa nao pode ser o bounce — e algo que a firmware/system
faz no evento Home e que depende de qual launcher esta instalado.

Pesquisa de tres launchers feitos para essas unidades e do ecossistema
documentado pela comunidade:

1. **CleanDash** (github.com/donnyyu/CleanDash, TS10/TS18) e
   **FazzLauncher** (github.com/fazrilamin/fazzlauncher, Topway T9):
   ambos observam midia exclusivamente por `MediaSessionManager
   .getActiveSessions()` com notification listener — **nenhum dos dois
   faz bind no MediaBrowser do `com.android.bluetooth`**. CleanDash
   inclusive desregistra tudo no `onStop`.
2. **O launcher de fabrica da propria unidade faz o mesmo**: o settings
   de notification listeners da TS18 mostra
   `com.dofun.variety/cn.cardoor.basic.media.NotifyService` — o widget
   de midia de fabrica usa o caminho passivo, nao bind.
3. **StradaOS** (github.com/lordnordic-debug/stradaos) reverse-engineered
   as APIs vendor: em head units chinesas **a fonte de audio segue o
   ultimo "app de fonte" em foreground**; os players BT de fabrica
   **enviam `play` ao celular quando o modo de audio BT e ativado**
   (`setBTMusicMode()` na Clinkway — "se o celular esta pausado, a app
   ainda envia play"). Nas Topway: metadados via
   `com.unisound.intent.action.GET_ID3_INFO`/`SEND_ID3_INFO`, transporte
   pelo servico `com.tw.service.xt/.CommandService` (transacts 23/24/25),
   aviso de conexao `com.android.bt.connected`.
4. **AOSP Android 10** (`avrcpcontroller/BluetoothMediaBrowserService`)
   expoe metodos estaticos `play()`, `pause()` e `setActive()` —
   explicitamente desenhados para integracao vendor ("Set Media session
   active whenever we have Focus of any kind"). A cola MCU/vendor da
   TS18 certamente usa esses ganchos: **ativacao da fonte/foco de audio
   BT dispara PLAY AVRCP**. Isso e consistente com tudo que ja vimos no
   wake probe (so `play()` vincula o SWC — a pilha associa transporte a
   foco/fonte).
5. Existe ainda um canal AVRCP passivo por broadcast:
   `android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT`
   (documentado no AvrcpMeta do StradaOS) — se a ROM o emite, da para
   observar midia BT sem bind nenhum.

**Hipotese unificadora H1 (fonte/foco):** a firmware acopla PLAY a
ativacao da fonte de audio BT. Com o launcher de fabrica, o ecossistema
vendor gerencia a fonte e nao ha transicao espuria; com um home
third-party, o evento Home do MCU/SystemUI reativa a fonte BT ("voltar
ao som do carro") e a ativacao auto-toca. Variantes: o edge pode vir da
troca de foco de audio, do start de um componente vendor ou de logica
condicionada ao pacote home instalado.

**Hipotese H2 (bind como condicao habilitante):** a firmware/vendor so
dispara o auto-resume quando ha um cliente ligado ao
`BluetoothMediaBrowserService` (interpretado como "app de midia do carro
presente"). Se verdade, o modo passivo elimina a retomada por completo.

**Experimento decisivo implementado nesta emenda:**

- `SystemLogCapture` (core:ui): com `READ_LOGS` concedida uma vez via
  adb, grava linhas relevantes do logcat do sistema em
  `system-evidence.log` (rotacao 2 MB + `.prev`) — starts de Activity,
  foco de audio, pilha BT e componentes vendor no instante exato do
  play. Responde H1/H3 sem laptop no carro.
- `VendorCensus`: uma linha por pacote vendor candidato (versao ou
  ausencia) no FieldLog do boot — diz se `com.tw.bt`, `com.tw.service.xt`
  etc. existem nesta ROM antes de qualquer integracao vendor.
- `MediaBroadcastSniffer`: passa a rodar em release (antes so debug —
  nunca coletou nada em campo!), ganha as actions documentadas pelo
  StradaOS e passa a espelhar tudo no FieldLog.
- **Toggle "Modo passivo de midia"** em Configuracoes: desliga o bind
  do `AvrcpMediaBrowser` no processo inteiro (teste direto de H2).
  Efeito colateral aceito: card e SWC podem depender do player de
  fabrica abrir/first play manual.

Protocolo de campo: (1) conceder READ_LOGS via adb uma vez; (2) rodar
uma rodada normal e copiar `system-evidence.log` + `field-debug.log`;
(3) ligar o modo passivo, repetir os mesmos fluxos e comparar: se as
retomadas pararem, H2 confirmada e o caminho passivo vira candidato a
arquitetura definitiva; se continuarem, H1/H3 e a evidencia do logcat
dira exatamente qual componente vendor age — ai a contramedida passa a
ser especifica (ex.: manter a fonte BT ativa como o launcher de fabrica
faz, ou neutralizar o componente).

Evidencia da rodada logs-test4 (16/12, release 0.14.0 com guarda por
lifecycle da Activity):

1. **Home estando na Home tambem cicla a Activity.** Nos dois testes em
   que o usuario apertou Home ja estando na HOME, o log mostra
   `activity pause` -> `onNewIntent HOME` -> `activity resume` em 9-14 ms
   (01:12:32.421-.430 e 01:14:41.405-.419). O sistema re-entrega a
   intent HOME ao launcher mesmo quando ele ja esta na frente, e o ciclo
   de vida acompanha — nao existe "apertar Home sem bounce". A retomada
   fantasma veio ~500-970 ms depois em ambos. Portanto o gatilho pode
   continuar sendo o bounce/ciclo (visao da nossa Activity) OU a tecla
   Home em si (visao do sistema) — os dois sao inseparaveis olhando so
   de dentro do app, o que reforca a necessidade da captura de logcat.
2. **O guarda funciona como projetado, mas e single-shot:** cada
   retomada foi revertida 15-350 ms apos o PLAYING (blip residual
   esperado). Na sequencia 01:12:36+ houve oscilacoes PLAYING/PAUSED sem
   novos eventos Home — ambiguo entre teste manual do usuario e
   insistencia da firmware; a protecao consumida no primeiro disparo nao
   reverte repeticoes dentro da mesma janela. Se a rodada A/B mostrar
   retomadas repetitivas da firmware, a politica single-shot precisa ser
   revista.
3. **Caminho passivo confirmado nesta unidade:** a lista de notification
   listeners habilitados inclui
   `com.dofun.variety/cn.cardoor.basic.media.NotifyService` — o widget de
   midia de fabrica observa sessoes por notification listener, sem bind
   no `BluetoothMediaBrowserService`. E exatamente esse o caminho que o
   modo passivo do experimento reproduz.

### Emenda 2026-12-16 (logs-test5): mecanismo CONFIRMADO — injecao sintetica de PLAY no manuseio do botao Home

A rodada A/B em campo com captura de logcat (`system-evidence.log`)
fechou a investigacao:

**Mecanismo.** A cada pressionamento do botao Home — inclusive ja
estando na HOME — o sistema executa `startHomeActivity` e, 5-10 ms
depois, o `MediaSessionService` despacha um `KEYCODE_MEDIA_PLAY`
**sintetico** (`eventTime=0`, `deviceId=-1`, `source=0x0` — claramente
injetado por software, nao uma tecla real) para a sessao AVRCP do
`com.android.bluetooth`. O `AvrcpControllerStateMachine` converte em
passthrough 68 (PLAY) para o celular. Numeros da rodada: 22 injecoes
ACTION_DOWN contra 21 pressionamentos de Home (deduplicados); 17 dos 21
homes pareiam com injecao a +9-14 ms do `startHomeActivity` e 1-5 ms
antes do resume da Activity — o padrao dominante, inclusive no cenario
home-estando-na-home. Nenhuma injecao ocorreu sem um Home
correspondente. As excecoes concentram-se nos instantes caoticos de
boot/restart de processo: o primeiro `startHomeActivity` do boot nao
gera injecao (a sessao BT ainda nao existia), o Home que starta o nosso
processo injeta com ~1,4 s de atraso e dois homes da transicao para o
modo passivo injetaram com 51-280 ms. Ha ainda um disparo DUPLO no
mesmo milissegundo (02:36:12.299) — duas injecoes para um unico
pressionamento. As teclas reais do usuario (SWC) aparecem em contraste
como `KEYCODE_MEDIA_PLAY_PAUSE` com `eventTime`/source reais. A injecao
e parte do mesmo passeio do system_server que entrega a intent e retoma
a Activity.

**H2 refutada pelo experimento.** No modo passivo (sem bind no
MediaBrowser — confirmado pelo sumico dos metadados do card) as
injeccoes continuaram identicas, uma por pressionamento. O bind nao e
condicao habilitante: o comportamento e da firmware, incondicional e
inalcancavel por configuracao de app. H1/H3 confirmadas na forma mais
dura: a cola vendor injeta PLAY como parte do manuseio da tecla Home —
um "feature" de firmware ("retomar a musica do carro ao voltar para a
home"), nao um efeito colateral do nosso acesso a midia.

**Contexto vendor confirmado na unidade.** O censo mostrou que esta
"TS18" roda a pilha Topway/DoFun: `com.tw.bt` (master_Android10.20241023),
`com.tw.service`, `com.tw.service.xt`, `com.tw.radio`, `com.tw.music`,
`com.dofun.variety` V9.9.6, `com.dofun.carsetting`, `com.zjinnova.zlink`.
Um servico vendor persistente (uid 10085/pid 1231 — perfil de
`com.tw.service`) gerencia tasks agressivamente em torno do Home
(remove tasks em background) e starta componentes de fabrica; o boot
traz a HOME para `com.dofun.variety` explicitamente. O sniffer de
broadcasts nao captou NENHUMA das actions documentadas (Unisound ID3,
TRACK_EVENT avrcp-controller etc.) — este ROM nao emite canal passivo
de metadados AVRCP por broadcast.

**Por que o launcher de fabrica nao exibe o problema** permanece
indiretamente inferido, nao medido: na unica janela em que
`com.dofun.variety` esteve em foreground nesta rodada nao houve
pressionamentos de Home. Hipoteses consistentes com o mecanismo: (a) a
selecao de alvo do MediaSessionService desvia a tecla para a sessao do
proprio `com.tw.bt` quando o ecossistema de fabrica esta ativo — o PLAY
cai numa sessao local inerte em vez da sessao AVRCP do celular; (b) com
o launcher de fabrica a retomada e percebida como intencional (design)
e nao como defeito. Nao muda a mitigacao: para nos a injecao e
incondicional.

**Mitigacao implementada — pause preventivo na largada da cauda.** A
defesa reativa tinha piso de latencia estrutural: a transicao PLAYING so
volta do celular ~100 ms apos a injecao, e o pause so era enviado depois
disso — blip audivel de ~350 ms em todas as amostras. Como a injecao e
1-5 ms ANTERIOR ao resume, o `Ended` da interrupcao e o primeiro sinal
do app posterior ao PLAY: o guarda passa a enviar um pause imediato ao
ativar a cauda (somente quando a protecao armou — midia estava pausada,
logo um pause extra e no-op invisivel). O passthrough AVRCP e FIFO no
mesmo canal, entao o pause chega ao celular colado atras do PLAY e a
reproducao morre antes de renderizar audio. Restricoes de ordenacao
documentadas no codigo: o pause NAO pode ser antecipado para antes da
injecao (chegaria primeiro, seria absorvido e o play venceria), e a
protecao nao e consumida no preventivo — a cauda reativa segue como
backup para injecao tardia ou pause perdido. Validacao do tamanho do
blip residual fica para a proxima rodada de campo.

Limitacao remanescente conhecida: no boot nao ha interrupcao armada
(o processo nem existia), entao a injecao de boot — quando o celular
esta pausado — continua dependendo do probe do waker, preso a latencia
de bind de 1-3 s. E o unico cenario sem cobertura preventiva.

### Emenda 2026-12-16 (logs-test6): validacao do pause preventivo — funciona, mas e cara-ou-coroa; evolucao para rajada escalonada

Primeira rodada de campo com o pause preventivo. Resultados:

**Sem regressao.** Com musica tocando, nenhum pressionamento de Home
(vindo de outro app ou estando na home) interferiu na reproducao — a
protecao nunca arma com midia em PLAYING, confirmando o desenho.

**Blip residual intermitente, e mais curto.** Com musica pausada, parte
dos retornos ficou em silencio total e parte manteve blip audivel
(percebido como mais curto que os ~350 ms anteriores). A evidencia
cruzada app+BT explica a intermitencia:

- No fio AVRCP o FIFO e perfeito: em TODAS as amostras o PAUSE
  preventivo sai 2-8 ms atras do PLAY injetado — nunca antes, nunca
  fora de ordem. A hipotese de ordenacao esta confirmada.
- A corrida se transfere para dentro do telefone: o player leva dezenas
  de ms para inicializar a reproducao apos o PLAY, e um PAUSE que chega
  nessa janela e absorvido como no-op. Quando a inicializacao e rapida,
  o pause mata a reproducao antes de renderizar audio (silencio total —
  amostras sem nenhuma propagacao de PLAYING). Quando e lenta, o play
  vence e a reproducao so morre na defesa reativa — que depende da
  propagacao do estado PLAYING de volta, medida em 143-924 ms de jitter.
  Dai o blip residual curto e aleatorio.
- Amostra do kill perfeito: injecao 12:50:26.164, PLAY no fio +2 ms,
  PAUSE +4 ms e nenhuma transicao PLAYING jamais observada — a
  reproducao morreu antes mesmo de propagar estado.
- Caso limite conhecido: pressionamentos repetidos muito rapidos de
  Home podem vencer o guarda, porque o rearme exige midia pausada e o
  estado observado ainda reflete o play fantasma anterior em transito.
  Artificial no protocolo de teste (3x seguidas), raro no uso real.

**Evolucao implementada — rajada escalonada.** Em vez de um unico pause
imediato, a largada da cauda dispara pauses em 0/150/350 ms
(`PREEMPTIVE_PAUSE_DELAYS_MS`). O imediato continua ganhando as corridas
de inicializacao rapida; os companheiros chegam ao telefone apos a
janela de inicializacao do player, quando o pause registra de fato —
sem esperar a propagacao jittery do PLAYING. O blip residual esperado
cai para o piso de renderizacao de audio (~100-175 ms de reproducao
interna, grande parte antes de sair som no A2DP). Cada disparo tardio
confere se a MESMA instancia de protecao segue ativa: consumida pela
defesa reativa (que ja enviou seu proprio pause), cancelada por play do
usuario ou substituida por rearme, a rajada morre — nunca lutamos
contra o usuario. A rajada tambem cobre o cenario TTS/foco, onde o play
de restauracao NAO esta necessariamente em voo no momento do fim da
interrupcao (na rodada, eventos de foco mostraram PLAY no fio ate +18
ms apos o pause preventivo — ordenacao perdida por natureza, que so o
atraso deterministico resolve).

## 2026-12-16 — experimento ao vivo via adb e a sessao-escudo

**Rodada de validacao da logs-test7 (campo).** Com a rajada 0/150/350 ms
o cenario Home fechou em 100% de kill (a musica nunca continua tocando)
mas com blip curto audivel em 100% dos casos — o piso estrutural da
arquitetura de pause: o PLAY chega ao telefone ~30 ms apos a injecao e
qualquer pause, mesmo perfeitamente ordenado atras dele, so vira efeito
depois que o player ja inicializou e renderizou algum audio. O boot
mostrou-se uma briga distinta: PLAYs/PAUSEs diretos de `transportControls`
por atores vendor (com.tw.bt, o media center do launcher de fabrica
`com.dofun.variety` — que tem `cn.cardoor.libs.media.RemoteMediaService`
e `MediaSourceService`), mais injecoes de tecla de boot em +5,7 s/+19 s
apos o connect — sem nenhum Home associado. O guarda nao cobre boot
porque so arma em interrupcoes do launcher.

**Privilegios investigados e descartados.** A unidade e build de
producao: `ro.build.type=user`, `ro.debuggable=0`, `release-keys` com
chave privada do vendor (ODM identificado como "Tianyuan" pelo log do
proprio adbd; fingerprint SPRD/s9863a1h10, Android 10/API 29). Sem
`adb root`, sem assinatura de plataforma — caminho C estrutural morto.
`com.tw.bt` e intocavel por outro motivo: detem `RECORD_AUDIO`,
`MODIFY_AUDIO_ROUTING`, `MODIFY_PHONE_STATE`, discador e integracao
Unisound — e a aplicacao de telefonia completa da unidade (chamadas e
microfone dependem dele).

**Mecanismo de prioridade confirmado no fonte AOSP (android-10.0.0_r47).**
`MediaSessionService.dispatchMediaKeyEventLocked` roteia qualquer tecla
injetada para a "media button session" corrente — e o formato de log
`Sending KeyEvent ... to` presente em todas as injecoes fantasma so
existe nessa rota generica, provando que o injetor nao mira a sessao BT
explicitamente. A titularidade (`MediaSessionStack` +
`AudioPlayerStateMonitor`) pertence a sessao do uid que iniciou
reproducao de audio mais recentemente; quando o uid no topo esta
inativo mas outro uid toca ativamente, o uid ativo e promovido (regra
de bonus). O stream A2DP e renderizado localmente pelo processo
bluetooth (uid 1002) — por isso a sessao BT e quase sempre a dona.

**Experimentos ao vivo (2026-12-16, adb wireless — 2,4 GHz; 5 GHz se
mostrou inutilizavel com o carro fora de casa: handshake TCP passa,
fluxo de dados colapsa):**

1. Celular conectado e musica pausada pelo usuario — minutos depois o
   baseline mostrava `state=3 PLAYING` sem input algum: o fantasma do
   connect pego em flagrante mais uma vez. Controllers na sessao BT
   saltam de 1 para 4 com o celular conectado.
2. `input keyevent KEYCODE_MEDIA_PLAY` via shell e despachado a sessao
   BT com **timestamps reais** (`eventTime=2034272`), `deviceId=-1`,
   `displayId=-1` — distinguivel do fantasma (`eventTime=0` exato,
   `displayId=0`) e vira passthrough normalmente.
3. **`input keyevent KEYCODE_HOME` reproduz o fantasma com fingerprint
   identico ao botao fisico**: `startHomeActivity` 20:45:35.880,
   injecao `KEYCODE_MEDIA_PLAY eventTime=0` em .890 (+10 ms),
   passthrough key_code 68 em .893. A injecao nao depende do botao
   fisico — depende do caminho generico do home + celular BT conectado
   (sem celular, nao dispara). Ganho operacional enorme: iteracao de
   campo passa a poder ser disparada remotamente.
4. Teclas do volante funcionaram (musica respondeu) mas nao deixaram
   NENHUM rastro em MediaSessionService, JNI de passthrough ou
   callbacks AVRCP na janela capturada — ou trafegam por caminho
   vendor nativo invisivel ao logcat, ou entraram fora da janela de
   captura. Pergunta em aberto que a propria escudo responde: toda
   tecla que cair nela e logada com fingerprint completo.

**Sessao-escudo implementada (toggle de diagnostico).** Se as injecoes
sao roteadas por prioridade, basta sermos a media button session para
intercepta-las. `MediaShieldController` cria a `MediaSession`
"CarLauncherShield" e mantem reproducao continua de zeros digitais
(`SilentAudioPlayer` — inaudivel por construcao, mas atividade real
para o `AudioPlayerStateMonitor`): BT tocando → BT e dono (cenario sem
ameaca); BT pausado → somos o unico uid ativo, promovidos pela regra
de bonus, e as injecoes caem na escudo. A politica
(`ShieldKeyPolicy`, JVM puro): `eventTime == 0 && downTime == 0` →
DISCARD (o play fantasma morre antes de virar passthrough — unico
caminho de blip zero); qualquer tecla real → proxy verbatim (DOWN e
UP) via `MediaController.dispatchMediaButtonEvent` na sessao AVRCP.
O guarda reativo continua armado como rede de seguranca. Hipoteses a
validar em campo: (a) a titularidade e vencivel sem privilegio —
observavel em `dumpsys media_session` ("Media button session is") e
pelas linhas `tecla recebida` do field log; (b) as teclas do volante
chegam a escudo e voltam a funcionar via proxy — ou ja trafegam por
fora e nao sao afetadas; (c) a reproducao silenciosa nao produz
artefatos audiveis nem efeitos colaterais de foco.

## Emenda 2026-12-16b — validacao de campo da escudo (logs-test8)

Primeira rodada com a escudo ativa (APK instalado, boot observado
desde o inicio). Resultado central: **a titularidade e vencivel sem
privilegio e o blip zero no Home e real** — silencio total em todos
os cenarios de retorno ao Home (botao na home, gaveta, apps de
terceiros), com 28 pares DOWN/UP do fantasma descartados na escudo.
As tres hipoteses da emenda anterior responderam-se:

(a) **Titularidade vencida.** Toda injecao de Home caiu na escudo —
nenhuma alcancou o celular. O mecanismo de prioridade do AOSP comporta
-se exatamente como previsto nesta firmware.
(b) **Teclas do volante chegam pela sessao** — misterio da rodada adb
resolvido: fingerprint real `eventTime==downTime` (ms reais),
`deviceId=-1`, `source=0x101`, keycodes PLAY_PAUSE/NEXT. O proxy
verbatim entregou todas ao AVRCP e o controle ficou pleno. O
descarte por `eventTime==0` nao risca tecla legitima nenhuma nesta
firmware.
(c) **Silencio realmente inaudivel** — nenhum artefato em nenhum
cenario, e o card de midia permaneceu integro (a escudo nao vaza
como fonte — filtro de pacote proprio do registry).

### Tres descobertas novas, todas com evidencia em log

**1. O blip do boot restante e auto-infligido pelo wake probe.** No
boot, a escudo ativou ANTES do connect BT (16.016 vs 16.530) e a
injecao tardia de boot (~+16 s pos-connect) foi descartada. O unico
blip play->pause do boot corresponde ao PLAYING de ~600 ms com
`probeSent=true` — o probe de wake do AvrcpAudioWaker, nao o vendor.
O boot caotico das rodadas anteriores (multiplos blips + playback
sustentado) nao se repetiu.

**2. A injecao vendor reage a QUALQUER pause/resume da home
activity — e a firmware pisca a home no boot.** Durante a janela de
boot (~16 s pos-connect) a home activity sofreu pause+resume de 8 ms
sem acao do usuario (efeito colateral vendor, provavelmente a UI de
BT), e a injecao veio ~15 ms depois — mesmo padrao do botao Home.
A escudo descartou. Mas a piscada armou a janela HOME_RETURN do
guarda exatamente quando o usuario deu play legitimo pelo volante
(600 ms antes): a rajada preventiva + a defesa reativa pausaram o
play legitimo. **O guarda completou o trabalho que a escudo tinha
impedido.** A convivencia guarda+escudo no caminho HOME_RETURN e
prejudicial: a ameaca daquele caminho (injecao de tecla) ja morre
na escudo — a rajada e a defesa reativa viraram fonte pura de falsos
positivos.

**3. Canal de controller direto flagrado ao vivo.** Apos o primeiro
TTS de navegacao, um PLAY espurio atingiu o celular sem NENHUMA
tecla registrada na escudo — impossivel por roteamento de teclas;
so resta chamada direta de controller (a familia da briga de boot:
com.tw.bt e/ou servicos de midia do launcher de fabrica reagindo a
mudanca de foco/duck do TTS). A defesa reativa do guarda, armada por
NAVIGATION_GUIDANCE, pausou em ~10 ms — blip de ~300 ms, que e o piso
estrutural dessa familia. Nao repetiu nos dois TTS seguintes (a briga
vendor parece se aquietar apos o primeiro evento).

### Consequencias para o design

- **Rajada preventiva e defesa reativa HOME_RETURN perdem a razao de
  existir com a escudo ativa** — a injecao nunca chega. O guarda deve
  ser re-planejado: ou desarma HOME_RETURN quando a escudo esta ativa,
  ou ganha sinal de legitimidade (play com proxy recente pela escudo
  nao e alvo de pause) para cobrir plays do volante/card.
- **A defesa reativa segue indispensavel para o canal direto** — o
  caso TTS provou que ela e a unica protecao possivel contra
  controllers vendor, com blip residual de ~300 ms como piso.
- **Reavaliar o wake probe**: o blip de boot agora e nosso. Com a
  escudo+proxy, investigar se o probe ainda e necessario na mesma
  forma (ou se pode ser menos audivel) e trabalho futuro — depende de
  saber se o passthrough acorda o player do telefone por conta propria.
- O caso TTS nao e regressao: e a primeira evidencia ao vivo isolada
  do canal direto, e quantifica o que a futura protecao de janela de
  boot/connect precisa cobrir.

### Convivencia guarda+escudo implementada (2026-12-16c)

O re-planejamento escolheu o **sinal de legitimidade** em vez do
desarme — estritamente superior porque preserva a protecao contra os
dois canais restantes (controller direto e eventual injecao que
vaze por uma janela de perda de titularidade):

1. **Timestamp de intencao na escudo.** Todo ACTION_DOWN de tecla
   capaz de iniciar reproducao (PLAY, PLAY_PAUSE, NEXT, PREVIOUS)
   proxied ao AVRCP grava `lastEffectfulProxyAtElapsedMs`. PAUSE/STOP
   ficam de fora — nao produzem PLAYING e abririam janela cega sem
   beneficio.
2. **Graca de legitimidade no guarda**
   (`MediaResumeGuardPolicy.LEGITIMATE_KEY_GRACE_MS = 3 s`): transicao
   para PLAYING dentro de 3 s de uma tecla real e a resposta ao
   usuario — a defesa reativa nao pausa e a protecao se encerra
   ("play legitimado por tecla real recente"). O replay do incidente
   da logs-test8 com a logica nova: tecla em t=0, piscada vendor arma
   a janela em t+600 ms, PLAYING propaga em t+980 ms — dentro da
   graca, play sobrevive. Os 3 s cobrem o jitter AVRCP observado
   (~1 s) com folga; o custo (um PLAY de controller direto colado numa
   tecla do usuario ser tolerado) e raro contra raro.
3. **Rajada preventiva suprimida com a escudo ativa**
   (`preemptiveBurstEnabled`): o alvo dela (injecao de tecla) morre
   na escudo; contra controller direto ela nada pode — sobrava so o
   custo, pause cego contra play legitimo em transito. Com a escudo
   desligada, todo o comportamento anterior se preserva (a graca de
   legitimidade e inerte porque nenhum proxy acontece).

A defesa reativa permanece armada em todos os caminhos — inclusive
HOME_RETURN — porque o sinal de legitimidade a torna precisa: ela so
dispara contra PLAYING sem intencao do usuario, que e exatamente a
assinatura do canal de controller direto. A validacao em campo desta
convivencia e o proximo passo (protocolo em testes-no-carro.md).

## Emenda 2026-12-18 — o fim do probe: binding sob demanda, defesa de boot e o gatilho de foco do TTS

Investigacao conclusiva dos logs-test9/test10 cruzando field-debug com
o logcat do sistema (keycodes AVRCP mapeados ao vivo: 68=PLAY,
70=PAUSE, 75=NEXT via multi-click vendor). Tres mecanismos independentes
explicam todo o caos de boot observado em campo.

### 1. O probe era a fonte primaria do blip de boot — e a latencia do telefone e ilimitada

O probe disparava `play()` no attach e `pause()` fixo em +1,2 s. A
latencia de resposta do telefone no boot medida em campo vai de
**400 ms (player quente) a 42 segundos (player frio)**. Quando excede
1,2 s, o pause cai na corrida de inicializacao do player como no-op e
a reproducao disparada pelo proprio probe continua indefinidamente —
o "play continuo" do boot. E pior: cada PLAYING tardio re-disparava
`wake play()` e cada STOPPED rearmava o ciclo, realimentando o caos
(no test9: 4,5 minutos de PLAYING fantasma num loop play→STOPPED→play
com o telefone processando uma fila contraditoria de comandos).

**Decisao: com a escudo ativa, probe e wake-play ficam totalmente
suprimidos** (`AvrcpAudioWaker`, parametro `shieldActive`). A premissa
original do probe/wake — "o A2DP/SWC so vincula quando um comando de
transporte chega a sessao" — continua verdadeira, mas a escudo a torna
gratuita: **a primeira tecla real do volante proxied e ela mesma o
comando AVRCP que vincula**. O binding passa a ser sob demanda, na
primeira intencao real do usuario, sem blip algum. Os latches continuam
atualizando para que o comportamento legado volte coerente se a escudo
for desligada (testes de legado preservados). Fechado tambem o gap do
double-probe: `shouldProbeOnNone` agora recebe `probeAlreadySent` —
um churn NONE apos probe de PAUSED/STOPPED nao dispara segundo probe
no mesmo boot.

### 2. O auto-resume do telefone existe e nao era nosso — nasce a defesa de boot

No boot 3 do test10 o stream A2DP abriu (`BTA_AV_START_EVT`) **sem
nenhum PLAY jamais enviado pela unidade** — o proprio telefone retoma
ao conectar BT. O stack vendor (com.tw.bt) chegou a disparar 5 PAUSEs
em 300 ms tentando conter, todos absorvidos na corrida de init do
player. Musica tocou ~21 s ate pausa manual. As janelas do guarda eram
orientadas a eventos (Home, guidance) e nada cobria o boot.

**Decisao: defesa de boot single-shot no `MediaResumeGuardController`.**
Armada no constructo, vigente por `BOOT_DEFENSE_WINDOW_MS` (120 s de
elapsedRealtime — o boot efetivo da unidade, nao do attach): o primeiro
PLAYING sem tecla legitima na graca de 3 s e pausado uma unica vez, com
a defesa desarmando em seguida. Desarma tambem na primeira acao
deliberada do usuario (tecla real proxied ou play/next/previous no
card — `MediaTransport` agora grava legitimidade em next/previous
tambem), porque a propagacao AVRCP no boot frio pode levar dezenas de
segundos, muito alem da graca — insistir seria brigar com o play que o
proprio usuario pediu. Condicoes cumulativas: escudo ativa (sem ela,
teclas do volante nao deixam sinal de legitimidade e a defesa seria
cega), `btAutoPlay` desligada (ligada, o PLAYING e exatamente o
comportamento pedido), dentro da janela, sem legitimidade na graca.

### 3. O blip do primeiro TTS e o ciclo de foco — eliminado estruturalmente

Evidencia completa: o TTS pedia foco (duck despachado ao
A2dpSinkStreamHandler), e ao devolver foco o `btif_a2dp_sink` do stack
BT da ROM (SPRD, processo com.android.bluetooth) respondia ao
AUDIOFOCUS_GAIN com um PLAY AVRCP incondicional ao telefone — passthrough
68 disparado **2 ms** apos o gain, sem nenhuma tecla em log nenhum.
E o "resume apos duck" vendor, cego ao estado anterior da musica. So
o primeiro TTS disparava porque o duck so e despachado ao sink uma vez
por estado fresco de streaming.

**Decisao: foco condicional no `OmTurnSpeaker`.** O foco so e pedido
quando ha musica tocando — o unico caso em que o duck e de fato
necessario e em que o PLAY vendor resultante e no-op inofensivo. Com a
musica pausada o TTS toca sem pedir foco algum (foco no Android e
cooperativo; o AudioTrack sai normalmente) e o gatilho vendor
simplesmente nao existe. O estado de reproducao chega ao speaker via
`MediaPlaybackMirror` (espelho process-wide JVM-puro atualizado pelo
`MediaRepository` a cada sessao) — `core:common` nao depende de nada
do feature:media. Blip esperado: zero, estruturalmente, em vez do piso
de ~300 ms da defesa reativa.

### 4. Morte do volante: dois incidentes, nenhuma regressao da escudo

- **test9 (morte verdadeira):** zero teclas chegaram ao
  MediaSessionService na sessao inteira — e a rodada rodou com a escudo
  DESLIGADA (o reinstall anterior apagou o toggle). Afogamento na
  camada vendor/nativa, independente do app; so reboot resolve.
- **test10 (morte aparente):** as teclas chegaram, foram proxied e
  geraram passthroughs corretos (5 presses, plays em ~300 ms cada) —
o telefone frio de boot e que levou ~20 s para responder. Player
  quente pos-reboot: ~600 ms.
- Artefato vendor catalogado: presses rapidos demais de PLAY_PAUSE
  podem ser mistraduzidos como NEXT pelo multi-click do stack (visto
  `onSkipToNext` numa rajada a 279 ms) — comportamento pre-existente,
  nao causado pela escudo.

### Consequencias

- Com a escudo ativa o sistema inteiro fica **passivo por padrao**:
  nenhum comando de transporte sai da unidade sem intencao real do
  usuario, em nenhum momento do boot. As unicas excecoes ofensivas sao
  pauses (defesa reativa de janelas + defesa de boot single-shot) —
  nunca plays.
- A validacao do binding sob demanda e o teste central da proxima
  rodada: apos boot, a PRIMEIRA tecla do volante deve funcionar (e
  vincular SWC/A2DP) sem que nada tenha tocado antes. Se o SWC nao
  responder nem na primeira tecla, a premissa do binding sob demanda
  cai e o probe precisa voltar em alguma forma — protocolo em
  testes-no-carro.md.
- `btAutoPlay` ligada continua suportada no caminho legado (escudo
  desligada); com escudo ativa + btAutoPlay, o auto-resume do telefone
  passa a ser o mecanismo de retomada — o que e ate mais fiel ao nome
  da preferencia.

## Emenda 2026-12-18b — promocao da escudo a comportamento permanente e aposentadoria do modo passivo

Duas preferencias deixam de existir e o codigo correspondente e removido:

### 1. Modo passivo — experimento concluido, hipotese refutada, caminho removido

O experimento A/B (observar a sessao AVRCP apenas por `getActiveSessions`,
sem bind no MediaBrowser) foi decidido na rodada de 15/12: as retomadas
fantasma continuaram identicas no modo passivo — a causa e independente
do nosso acesso a midia — e o efeito colateral era real (metadados do
card so apareciam apos abrir o player de fabrica uma vez). A toggle
permaneceu no codigo como peso morto documentado ("manter desligado").
Agora o experimento sai de vez: preferencia, leitura no registry, gates
`if (!passiveMode)` no bind/invalidate, linha da UI, strings e entradas
de backup. O caminho com bind — unico usado na pratica — e o unico que
resta. Backups antigos que tragam `passiveMediaMode` tem a chave
ignorada no restore.

### 2. Sessao-escudo — de experimento a comportamento permanente, sem toggle

A escudo nasceu como hipotese a validar e foi confirmada em tres rodadas
de campo (logs-test8/10/11): titularidade da media button session
vencida sem privilegio, blip zero no Home, injecoes de boot descartadas,
teclas reais do volante proxied verbatim. Mais que isso: **todas** as
defesas atuais existem atraves dela — supressao de probe/wake, descarte
do play fantasma, defesa de boot single-shot, sinal de legitimidade do
guarda reativo, proxy SWC e a reescrita do zumbi de fim de faixa no
volante (ADR 0017). Manter uma toggle que desliga tudo isso de uma vez
e um convite a auto-sabotagem silenciosa — o proprio incidente do
logs-test9 (rodada inteira invalidada porque um reinstall apagou o
toggle) demonstrou o custo.

Decisao: `MediaShieldController.start()` passa a ser chamado
incondicionalmente no init do `MediaRepository`; a preferencia
`mediaShieldEnabled`, a linha da UI e as entradas de backup sao
removidas. O valor dinamico `mediaShield.isActive` continua alimentando
as politicas internas (ha uma janela de boot em que a sessao ainda nao
subiu) — o que some e a escolha do usuario, nao a observacao do estado.

Beneficio hipotetico avaliado e rejeitado para justificar a toggle:
escape hatch de diagnostico (desligar a escudo sem reflash se uma
regressao aparecer). Rejeitado porque (a) qualquer regressao na escudo
derruba junto todas as defesas validadas — o cenario "escudo ligada e
problematica" exige correcao de codigo de qualquer forma; (b) o custo
do falso negativo (usuario desliga sem perceber e perde tudo) e muito
maior que o do falso positivo. Se um escape for necessario no futuro,
ele deve ser interno (build/flag de desenvolvimento), nunca uma
preferencia de usuario.

Secao Midia das configuracoes fica reduzida ao toggle `btAutoPlay`,
que e preferencia legitima de comportamento (retomar musica ao
conectar), nao experimento.
