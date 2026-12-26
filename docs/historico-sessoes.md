# Histórico de sessões de desenvolvimento

> Registro compacto por sessão, mais recente primeiro. Objetivo: recuperação
> rápida de contexto no início da sessão seguinte — o que foi feito, o que
> se descobriu, o que ficou aberto. Detalhes completos vivem nos documentos
> referenciados (ADRs, `testes-no-carro.md`, CHANGELOG, design docs); aqui
> fica a narrativa e os ponteiros.
>
> **Ao final de cada sessão:** acrescentar a entrada no topo e commitar.
> **No início de cada sessão:** ler este arquivo antes de mergulhar nos
> documentos detalhados.

## 2026-12-25 — Forense logs-test13: cache por dispositivo BT, controles por canPlay, vinculação de áudio

**Commits:** `9ca2a33` fix(media) · `44f2e7f` docs(media) · `c4500a1` chore baseline.

### O que foi feito

O usuário rodou a logs-test13 em campo e reportou três achados. A
forense dos logs (evidência em `docs/specs/logs-test13/`) confirmou
dois e **corrigiu** o terceiro — e todas as correções foram
implementadas, verificadas e commitadas nesta sessão:

- **ADR 0022 — emersão por ação de play.** Achado confirmado: o card
  nascia `Empty` com botões inertes esmaecidos apesar de o volante
  funcionar — o seletor exigia metadados úteis para sessão
  PAUSED/STOPPED, mas a sessão AVRCP da TS18 é plenamente controlável
  sem título (a escudo faz proxy das teclas independente do card).
  `MediaSessionSnapshot` ganhou `canPlay`; a regra 3 passa a emerger
  sessão com ação de play mesmo sem metadados.
- **ADR 0023 — cache da última faixa por dispositivo BT.** Achado
  confirmado e agravado: o fallback de fila do ADR 0018 é
  estruturalmente morto nesta ROM — todas as 6 leituras `fila np:` dos
  dois ciclos de boot mostram `n=0` ou o placeholder `"Not Provided"`
  dentro dos próprios itens. Título real nunca passa pelo canal de
  browse vendor. Solução (sugerida pelo usuário): `LastTrackStore`
  (SharedPreferences+JSON, recência, máx 8 dispositivos) +
  `BtDeviceIdentity` (endereço do dispositivo pareado, permissão
  legada `BLUETOOTH` adicionada — necessária em API 29). Cadeia de
  display: direto → fila → persistido. **Invariante crítica**: o cache
  NUNCA alimenta legitimidade/zumbi/decisão de transporte — canais
  separados (`observeTrackIdentity` no guarda, alimentado só com dados
  genuínos; zumbi com duração crua). Permissão de teste: sem
  Robolectric no projeto, o store não tem teste de unidade.
- **ADR 0024 — vinculação automática do áudio BT.** O achado 3 foi
  **corrigido pela forense antes da implementação**: a legitimidade
  phone-side NUNCA disparou no campo (zero marcas `boot: play
  legitimado`) — os metadados da faixa nova chegam 9-12 ms DEPOIS do
  PLAYING (ordenação state-first), fora da janela backward de 5 s. O
  que salvou as músicas do usuário foi o disparo único da defesa já
  gasto pelo fantasma. E o silêncio é o sink passivo documentado da
  TS18: só comando de transporte AVRCP vincula o caminho do MCU —
  impossível detectar silêncio (estados bit-idênticos: `a2dp=off`
  sempre, saídas sempre `1,2,4`). Desenho aprovado pelo usuário com
  exigência de reversão fácil documentada: todo PLAYING tolerado pela
  defesa recebe `play()` de binding (no-op phone-side, abre o MCU);
  episódio pausado pela defesa que revela troca confiante de faixa em
  4 s é retomado retroativamente (janela forward-only — troca velha de
  episódio anterior não revoga nada). Supressão unificada: defesa de
  boot E proteções de cauda (TTS/HOME) registram — sem isso o binding
  anularia o pause da proteção. Kill-switch `audioBindingEnabled` em
  Config → Mídia, default ligado, no backup de configurações. O ADR
  documenta a reversão passo a passo.

### Descobertas além do escopo

- **Bug de adoção na política de binding** — pego pelos testes JVM, não
  em campo: o reset por troca de pacote disparava também na adoção
  inicial (null → primeiro pacote), apagando supressão registrada antes
  da primeira avaliação — exatamente o caso do fantasma de boot, pausado
  no mesmo enforce que a primeira avaliação. Fix: reset só em troca de
  pacote já estabelecido.
- Propagação pause→STOPPED medida: ~3,3 s nos dois ciclos — comandos
  próximos (pause+play da retomada) não chegam como rajada ao telefone.

### Aberto para as próximas sessões

- **🧑 logs-test14** (protocolo em `docs/testes-no-carro.md`): validar
  as três correções — card com metadados do cache no connect; controles
  nunca esmaecidos com play disponível; música phone-side audível sem
  intervenção nos cenários do protocolo (faixa diferente com defesa
  gasta/não gasta, meio de sessão); retomada retroativa; regressão do
  fantasma inalterada; **teste do kill-switch** (desligar, repetir o
  cenário de faixa diferente — silêncio esperado — religar). O usuário
  decide depois do campo se a vinculação fica ou é revertida (ADR 0024
  §reversão).
- Pendente de sempre: mesma faixa pausada phone-side segue
  indistinguível do fantasma — limite fundamental, documentado.

## 2026-12-24 — Zumbi autônomo com histerese; legitimidade phone-side por troca de faixa

**Commits:** `57d3652` feat(media) · `b8196a9` docs(media) · `3fd12f7` chore baseline · `2b75ca7` feat(mapa) · `075e8c1` docs(mapa) · `6c4a331` chore baseline.

### O que foi feito

- O usuário escolheu implementar os dois itens em aberto da sessão
  anterior: remediação autônoma do zumbi (com histerese) e legitimidade
  phone-side (implementar direto, backward-only).
- **ADR 0019 — remediação autônoma do zumbi.** Reabertura pre-autorizada
  pelo ADR 0017 (logs-test12 confirmou zero falsos positivos).
  `ZombieAutoRemedyPolicy` pura em core:common: veredito sustentado
  continuamente por 4 s além do discriminante (total ~10-12 s de música
  morta) autoriza UM NEXT autônomo por episódio — consumido no rebuild
  do MediaRepository com `resumeGuard.cancel(reason)` antes do disparo.
  Supressão por gesto manual (`suppressEpisode`): toggle reescrito e
  NEXT/PREVIOUS diretos calam a autonomia do episódio — sem isso o NEXT
  autônomo sairia colado no manual em propagação (pulo duplo). Race
  encontrada na auto-revisão, não em campo.
- **ADR 0020 — legitimidade phone-side por troca de faixa.**
  `TrackChangeLegitimacyPolicy` pura em core:common, alimentada pelo
  `observePlayback` a cada rebuild: transição confiante de identidade
  na janela backward de 5 s antes do PLAYING desarma a defesa de boot.
- **Refinamento estrutural sobre o design de 18/12** (documentado no
  próprio design doc): o compósito ingênuo título+artista+duração se
  auto-legitimaria neste ambiente — o fallback de fila preenche título/
  artista no boot mas a duração vem zerada até a sessão ativar, e o
  metadado completo chegando com o fantasma seria "compósito diferente
  da mesma faixa". Solução: diferença confiante por componente —
  componente desconhecido de um lado nunca testemunha transição.
- **Segundo furo fechado na auto-revisão:** baseline resetado na morte
  da sessão (`onSessionLost`). Comparação é intra-sessão por design —
  sem o reset, processo quente em deep sleep herdaria baseline do ciclo
  de ignição anterior e a simples propagação de metadados do connect
  (usuário ouviu outra coisa fora do carro) viraria falsa troca,
  auto-legitimando o fantasma. O reset cobre também o `playingSince`
  herdado de horas atrás.
- Verificação: `./gradlew build` completo verde **duas vezes** (a
  segunda já com o fix de sessão), incluindo os 2 testes instrumentados
  do baselineprofile no Tablet_9. Baseline profiles regenerados (regra
  14 — MediaRepository é caminho quente). 33 testes JVM novos, todos
  verdes. detekt exigiu extrair o disparo para função própria
  (`rebuildUnsafe` estourou 80 linhas) e suprimir TooManyFunctions no
  repositório — precedente do guard controller.

- **ADR 0021 — auto-recentralizar o mapa por inatividade.** Pedido do
  usuário na mesma sessão: o core OM derruba o modo para NOT_FOLLOW no
  primeiro pan e nada o traz de volta (nem o app oficial corrige).
  Viabilidade verificada antes de implementar: o veredito de
  descentramento chega pronto do engine (`LocationState`), o atuador
  (`requestMode`) já existia e o funil de toques é único — faltava só
  a política e o relógio de interação. `AutoRecenterPolicy` pura em
  core:common: countdown de 10 s ancorado na ÚLTIMA INTERAÇÃO (não no
  descentramento — recenter no meio de gesto ativo lutaria contra a
  mão), disparo único por episódio, supressão durante revisão de rota
  (Building/Ready) sem consumir o token, alvo = preferência de rotação
  lida direto do DataStore. Toggle em Config, default ligado, no backup
  de configurações. Refinamento da auto-revisão: o alvo usa o
  DataStore, não o `desiredHeadingFollow` — este só é alimentado na
  composição de um host e poderia estar velho/ausente.
- Verificação da feature de mapa: `./gradlew build` completo verde com
  os 2 instrumentados no Tablet_9; 7 testes JVM novos da política;
  baseline profiles regenerados de novo (OrganicMapsRuntime é caminho
  quente). detekt exigiu mover a seção nova de Config para
  `MapPreferenceSections.kt` (limite de funções por arquivo).

### Descobertas além do escopo

- Nenhuma — sessão sem campo, só implementação. As hipóteses de campo
  seguem para a logs-test13.

### Aberto para as próximas sessões

- **🧑 logs-test13** (protocolo em `docs/testes-no-carro.md`,
  redesenhado nesta sessão): além do teste central do card no boot sem
  tocar em nada, agora inclui — zumbi voltando SOZINHO em ~10-12 s;
  gesto no zumbi sem disparo autônomo colado; música DIFERENTE no
  telefone sobrevivendo de primeira na janela de boot; MESMA música
  pausada uma vez (limite documentado); regressão do fantasma de boot.
  Forense: marcas `zumbi: histerese completa` / `NEXT autonomo
  entregue` e `boot: play legitimado por troca de faixa` — os instantes
  `trocadaEm`/`playingDesde` medem a ordenação metadata-first vs
  state-first do player real, fechando a hipótese pendente do design.
- **Observação de campo a vigiar** (registrada no ADR 0020): se algum
  player formatar o título da fila diferente do título do metadado para
  a mesma faixa, o refinamento vira falsa troca — as linhas `fila np:`
  e as marcas de legitimidade são comparáveis na forense.
- **🧑 logs-test13 — mapa** (protocolo novo em `docs/testes-no-carro.md`,
  ADR 0021): pan simples voltando em ~10-11 s; exploração longa SEM
  interrupção; revisão de rota protegida; navegação ativa; mini-mapa;
  toggle de Config. Observação pendente de design: pinch-zoom sozinho
  dispara ou não o countdown (decide se zoom exploratório conta como
  descentramento).
- Branch `feat/organic-maps` com ~100 commits à frente do origin, não
  publicada.

## 2026-12-22 — Metadados de boot pela fila now-playing; resultados logs-test12

**Commits:** `637943d` fix(media) · `8b80681` docs(testes) · `0fbcd9a` chore baseline.

### O que foi feito

- Investigação do relato do usuário: no boot, com o celular já conectado por
  Bluetooth, o card de mídia às vezes ficava vazio — mas o play do volante
  retomava a música e os metadados apareciam.
- Análise forense da rodada logs-test12 (coletada no mesmo dia): dois
  episódios de connect (boot 13:42:44, reconnect pós-estacionamento
  14:08:03), ambos com o mesmo padrão — estado STOPPED + título literal
  `"Not Provided"` no espelho AVRCP, sem nunca se corrigir até o primeiro
  play (~33 s depois, quando o usuário apertava).
- **Causa raiz verificada no fonte AOSP android10-release** (base da ROM):
  os atributos da faixa chegam montados dentro do callback
  `btavrcp_track_changed` — não existe fetch posterior nem retry. Sessão
  inativa no telefone → atributos vazios na notificação → placeholder
  definitivo. Nudge por `transportControls.prepare()` avaliado e
  **descartado**: no AOSP só pede audio focus, e na ROM SPRD foco ganho
  dispara PLAY fantasma ao telefone (mesmo mecanismo do blip de TTS do
  ADR 0010).
- **Correção (ADR 0018):**
  1. Fallback de metadados pela fila now-playing
     (`NowPlayingQueueFallback`): o telefone notifica
     `now_playing_content_changed` no connect, a ROM sincroniza o escopo
     (fetch com **count 1** nos dois episódios) e os itens viram a `queue`
     da sessão espelhada — canal somente-leitura alimentando título/artista
     do card e o `hasMetadata` do seletor.
  2. `"Not Provided"` tratado como ausência (`isUsefulMediaTitle` em
     core:common, pura e testada), aplicado a título, artista e álbum.
  3. Regra 3 do seletor estendida: STOPPED com metadados úteis emerge no
     card — o STOPPED do espelho é sessão inativa comprovadamente
     retomável (play retomou "Lithium" na posição exata 229112), não
     parada de verdade. Regra 2 (grude da última ativa) segue excluindo
     STOPPED.
  4. Instrumentação decisória `fila np:` no field-debug (throttle por
     assinatura e pacote) — confirma em campo se o canal browse traz
     títulos reais nesta ROM+telefone.
- Verificação: `./gradlew build` completo verde **incluindo os 2 testes
  instrumentados do baselineprofile** no emulador Tablet_9 (API 29) —
  sem dispositivo conectado o build falha em
  `:baselineprofile:connectedOnlineNonMinifiedReleaseAndroidTest`.
  Baseline profiles regenerados (regra 14: `MediaRepository` é caminho
  quente listado em `docs/baseline-profile.md`).

### Descobertas além do escopo

- **A fábrica de zumbis tem nome:** às 14:12:01, sem nenhuma chamada em
  curso, o cliente HFP pediu foco transitório
  (`AudioFocus_For_Phone_Ring_And_Calls`); o A2DP sink recebeu
  `AUDIOFOCUS_LOSS_TRANSIENT` e o `AvrcpControllerStateMachine` da ROM
  disparou PAUSE AVRCP espontâneo ao telefone, seguido de PLAY ao
  recuperar o foco. Toda perda transitória de foco vira um par PAUSE/PLAY
  automático — é essa interrupção caindo sobre uma transição de fim de
  faixa que fabrica o zumbi da logs-test11. Comportamento do stack vendor,
  não desligável por nós.
- **Absorção phone-side:** os presses de 14:12:19 e 14:12:30 foram
  transmitidos corretamente como PAUSE mas absorvidos pelo player do
  telefone; só o terceiro (14:12:33) surtiu efeito. Fora do nosso alcance
  — vale observação de campo sobre a percepção.
- Zumbi de fim de faixa **não exercitado** na rodada (nenhuma chamada) —
  regressões aprovadas: zero falsos positivos, transições de fim de faixa
  saudáveis, toggle correto em todos os presses.

### Aberto para as próximas sessões

- **🧑 logs-test13** (protocolo em `docs/testes-no-carro.md`): teste
  central — ligar o carro com música pausada e observar o card **sem
  apertar nada**; esperado o card aparecer com o título em alguns segundos
  (sem capa/progresso — limitação aceita). Leitura decisiva das linhas
  `fila np:` no field-debug: `titulos=[…]` com títulos reais = fallback
  confirmado; placeholders/vazio = próximo degrau é browse ativo por
  `MediaBrowser.subscribe`; `n=0` persistente = telefone não expõe fila
  com sessão inativa.
- **🧑 Zumbi:** segue pendente de encenação (faixa terminando durante
  chamada) — rola da logs-test12 para a logs-test13.
- **Decisão do usuário em aberto** (anterior a esta sessão):
  `docs/specs/design-legitimidade-por-metadados-boot.md` — implementar
  direto a legitimidade de play phone-side por troca de metadados no boot
  (janela backward ~5 s) ou primeiro medir a ordenação metadata-first vs
  state-first em campo. Nota: a instrumentação `fila np:` desta sessão é
  orthogonal a essa decisão, que segue pendente.
- Branch `feat/organic-maps` com 97 commits à frente do origin, não
  publicada.

## Como este arquivo nasceu

Criado em 22/12/2026 a pedido do usuário para registrar sessões de forma
durável no repo — os resumos automáticos da ferramenta são lossy e o
histórico git + docs detalhados sozinhos exigiam redescoberta a cada
sessão. Sessões anteriores não foram retroativadas.
