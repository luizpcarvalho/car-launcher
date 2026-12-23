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
