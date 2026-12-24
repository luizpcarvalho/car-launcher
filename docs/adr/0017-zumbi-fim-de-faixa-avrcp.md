# ADR 0017: Zumbi de fim de faixa AVRCP — toggle play/pause reescrito para NEXT

- **Contexto (rodada logs-test11, 18/12/2026):** após uma chamada
  telefônica, o play/pause do volante não retornava a música; o NEXT
  funcionava e ressuscitava tudo. A evidência de sistema fechou o
  mecanismo em três camadas: (1) a faixa terminou durante a chamada —
  posição congelada exatamente na duração (264200/264200) enquanto a
  sessao AVRCP seguia reportando PLAYING; (2) os dois presses do
  usuário foram transmitidos como `msgPassThru 70` = PAUSE — o
  dispatcher resolve o toggle pelo estado reportado, e PLAYING vira
  pausa, um no-op num player já parado; (3) NEXT (passthrough 75)
  carrega a faixa seguinte e destrava a máquina de estados remota. O
  zumbi não é falha de transmissão nossa nem da escudo: e o player
  phone-side que não conclui a transição de fim de faixa sob a
  interrupção e passa a mentir o estado.

- **Decisao:** detectar o zumbi na head unit e remediar no gesto do
  usuário — não autonomamente.
  - **Discriminante triplo** (`EndOfTrackZombiePolicy`, pura em
    core:common, testada): estado PLAYING + posição CRUA congelada por
    ≥6 s + posição a ≤3 s da duração conhecida. Duração desconhecida
    desliga o detector: sem o critério de fim de faixa, um engasgo de
    buffering no meio da música seria indistinguível e a remediação
    perderia a faixa — custo inaceitável. Com o critério, o pior falso
    positivo custa os ≤3 s finais de uma faixa que já estava acabando.
  - **Alimentação com a posição crua** do PlaybackState, nunca a
    extrapolada da UI (que avança sozinha e esconderia o congelamento).
    Reset quando não há sessão selecionada — um veredito velho não pode
    contaminar a sessão futura.
  - **Remediação sob gesto do usuário apenas:** os dois caminhos de
    play/pause — volante (escudo, reescrevendo o KeyEvent para
    KEYCODE_MEDIA_NEXT verbatim, mesmo canal de passthrough que
    ressuscitou no campo) e card (`transportControls.skipToNext`) —
    reescrevem o toggle para NEXT quando o zumbi está presente. No
    zumbi a faixa atual já acabou: reescrever nunca perde música, e a
    intenção do usuário ao apertar play/pause com música morta só pode
    ser "quero música".

- **Alternativas rejeitadas:**
  - *Remediação autônoma (NEXT sem toque):* restaura a música sem
    nenhuma interação, mas seria o primeiro comando de transporte não
    provocado do sistema — a filosofia duramente validada nas rodadas
    de campo é de nunca comandar sem intenção do usuário. Se a rodada
    logs-test12 mostrar o detector estável (zero falsos positivos),
    reabrir esta decisão é um passo pequeno.
    **REABERTA em 24/12/2026 — ver ADR 0019: a logs-test12 confirmou
    zero falsos positivos e a remediação autônoma foi implementada com
    histerese, disparo único por episódio e supressão por gesto
    manual.**
  - *Reescrever para PLAY em vez de NEXT:* sem evidência de campo — no
    zumbi o toggle nunca chegou a ser PLAY. E mesmo funcionando, PLAY
    tende a reiniciar a faixa terminada; NEXT corresponde melhor à
    intenção e é o caminho provado.

- **Limites registrados:** zumbi na ÚLTIMA faixa da fila — o NEXT é
  no-op e o zumbi persiste (igual ao comportamento anterior à
  correção, sem regressão); player que não reporta duração via AVRCP
  fica sem detecção (log de campo discrimina a cobertura); a janela de
  6 s mais o poll de 2 s implicam detecção entre 6 e 8 s após a morte
  da música — suficiente porque a remediação é no gesto do usuário,
  que naturalmente vem depois disso.
