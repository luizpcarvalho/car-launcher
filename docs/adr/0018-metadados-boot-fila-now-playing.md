# ADR 0018: Metadados de boot pela fila now-playing e ressurfacing de STOPPED com metadados

- **Contexto (rodada logs-test12, 22/12/2026):** relato do usuário — no
  boot, mesmo com o celular já conectado ao Bluetooth da unidade, o card
  de mídia às vezes não mostra nada; ao apertar play no volante a música
  retoma e os metadados aparecem. A evidência da rodada fechou o
  mecanismo em camadas:

  1. **O que o espelho reporta no connect:** estado STOPPED (não PAUSED)
     e título literal `"Not Provided"` — nos dois episódios da rodada
     (connect de boot 13:42:44 e reconnect pós-estacionamento 14:08:03).
     O player no telefone tinha faixa carregada — prova: o play retomou
     "Lithium" na posição exata 229112 — mas a sessão estava **inativa**
     (player frio ou sessão desativada na pausa longa enquanto o carro
     esteve desligado).
  2. **Por que o placeholder nunca se corrige sozinho:** no AOSP
     (verificado no fonte android10-release de
     `AvrcpControllerStateMachine`/`BluetoothMediaBrowserService`, base
     da ROM) o `MediaMetadata` chega montado **dentro** do callback
     `btavrcp_track_changed` — não existe fetch posterior nem retry.
     Sessão inativa no telefone → atributos vazios na notificação →
     placeholder definitivo até o próximo evento de faixa. O próximo
     evento só nasce quando a sessão reativa — ou seja, quando toca.
  3. **O canal que resta — browse NOW_PLAYING:** o telefone notifica
     `now_playing_content_changed` no connect e a própria ROM navega e
     sincroniza o escopo (evidência nos dois episódios: fetch com
     **count 1** — um item de mídia existia). Pelo AOSP, os itens
     sincronizados viram a `queue` da sessão espelhada
     (`updateNowPlayingQueue` → `mSession.setQueue`), legível pelo
     `MediaController` que já temos — canal independente, somente
     leitura, sem nenhum efeito colateral.
  4. **Por que o card ficava vazio mesmo com a fila:** o seletor nunca
     exibe sessão STOPPED — decisão deliberada original, mas tomada
     antes de se saber que o STOPPED do espelho AVRCP é uma sessão
     inativa e **comprovadamente retomável** (play retomou faixa e
     posição exatas nos dois episódios).

- **Decisão:**
  - **Fallback de metadados pela fila now-playing**
    (`NowPlayingQueueFallback`, feature:media): quando o título direto
    não é útil, ler `controller.queue` (binder, em IO) e escolher o
    item de `activeQueueItemId` ou, sem ele (o espelho reporta -1 antes
    do primeiro play), o primeiro item com título útil — no escopo
    now-playing a faixa corrente é a primeira. O resultado alimenta
    tanto o `hasMetadata` do snapshot quanto o título/artista do card.
  - **`"Not Provided"` tratado como ausência** (`isUsefulMediaTitle`,
    pura em core:common, testada) — antes ele passava pelo teste de
    não-vazio e podia ser exibido como título literal.
  - **Regra 3 do seletor estendida:** sessão PARADA com metadados úteis
    passa a emergir no card, como a PAUSADA já emergia. A regra 2
    (grude da última ativa) continua excluindo STOPPED — quem resgata é
    só a regra 3, exigindo metadados na própria sessão: parado de
    verdade (sem nada carregado) segue invisível.
  - **Instrumentação decide o resto:** enquanto o título direto não for
    útil, o repositório despeja a fila no field-debug
    (`fila np: ctrl=#… n=… activeId=… titulos=[…]`, throttle por
    assinatura). É a leitura que confirma em campo se o canal browse
    carrega títulos reais nesta ROM+telefone — e, se a fila vier vazia
    ou com placeholders, fundamenta o próximo passo (browse ativo por
    `subscribe`, ou aceitação do limite).

- **Alternativas avaliadas e rejeitadas:**
  - *Probe play→pause para forçar publicação:* é exatamente o blip que
    a escudo existe para eliminar — proibido pela filosofia validada
    em campo.
  - *`transportControls.prepare()` como nudge silencioso:* verificado
    no fonte AOSP — `onPrepare` do espelho **somente pede audio focus**
    ao A2dpSinkService, e na ROM SPRD o gain de foco dispara PLAY AVRCP
    incondicional ao telefone (mecanismo do blip de TTS documentado na
    emenda 2026-12-18 do ADR 0010). Seria o oposto de silencioso.
  - *Cache próprio dos últimos metadados entre sessões:* exibiria
    estado inventado quando o usuário trocasse de música no telefone
    com o carro desligado — viola o princípio verifique-não-invente. A
    fila now-playing é dado genuíno publicado pelo telefone **naquele
    connect**, não memória nossa.
  - *Browse ativo por `MediaBrowser.subscribe` desde já:* complexidade
    sem evidência de necessidade — o sync passivo foi confirmado nos
    dois episódios da rodada. Se a instrumentação mostrar fila vazia em
    cenários reais, a assinatura ativa é o degrau seguinte.

- **Limites conhecidos (aceitos):**
  - O fallback carrega **título** (e artista se o item trouxer
    subtitle — o AOSP não traz). Sem capa, sem duração, sem posição: o
    card aparece sem barra de progresso até o primeiro play — ainda
    assim infinitamente melhor que card ausente.
  - Se o telefone expuser fila vazia/placeholder para sessão inativa,
    o canal não tem dados e nada muda em relação a hoje — o fallback é
    inerte, sem risco de regressão.

- **Consequências:**
  - O comportamento pretendido passa a ser: BT conectou, card mostra a
    faixa carregada no telefone (quando o canal browse a publica) e o
    primeiro play — volante ou card — simplesmente retoma.
  - A rodada logs-test13 valida: presença do card no boot sem nenhum
    play prévio, conteúdo das linhas `fila np:` e ausência de falsos
    positivos (card com faixa errada — nunca observado por design, já
    que o dado é do próprio telefone).
