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
