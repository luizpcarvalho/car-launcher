# ADR 0019: Remediação autônoma do zumbi de fim de faixa — NEXT sem toque

- **Contexto:** o ADR 0017 rejeitou a remediação autônoma do zumbi por
  ela ser "o primeiro comando de transporte não provocado do sistema",
  mas deixou registrado: *"se a rodada logs-test12 mostrar o detector
  estável (zero falsos positivos), reabrir esta decisão é um passo
  pequeno"*. A rodada logs-test12 (22/12/2026) mostrou exatamente isso:
  nenhuma marca `DETECTADO`/`reescrito` indevida em ~37 minutos,
  incluindo ~8 min de reprodução contínua e duas transições saudáveis
  de fim de faixa completando sozinhas em ~1 s. A mesma rodada fechou o
  mecanismo da fábrica de zumbis: toda perda transitória de foco vira
  um par PAUSE/PLAY automático do `AvrcpControllerStateMachine` da ROM
  — comportamento vendor, não desligável — e é esse par caindo sobre a
  transição de fim de faixa que fabrica o zumbi. O zumbi positivo
  seguia sem encenação em campo (rolava da test12 para a test13), e o
  usuário decidiu implementar a autonomia com histerese.

- **Decisão:** detectado o zumbi com **veredito sustentado
  continuamente por 4 s** além do discriminante (posição crua congelada
  ≥6 s + PLAYING + ≤3 s do fim — total ~10-12 s de música morta), o
  sistema dispara **um único NEXT autônomo** no controller ativo, sem
  toque do usuário. Regras obrigatórias:

  1. **Histerese** (`ZombieAutoRemedyPolicy`, pura em core:common,
     testada): o veredito instantâneo nunca dispara direto. Transições
     saudáveis-porém-lentas abrem o veredito e se autocorrigem — a
     exigência de sustentação contínua é o que separa o zumbi de
     verdade (que nunca se autocorrige: é a essência da mentira) da
     virada de fila demorada.
  2. **Disparo único por episódio.** Veredito persistente após o
     disparo (zumbi da última faixa da fila, em que NEXT é no-op) nunca
     vira loop. O veredito fechando rearma: episódio genuinamente novo
     dispara de novo.
  3. **Re-verificação estrutural no instante do disparo:** a decisão só
     sai de uma observação em que o veredito está presente AGORA, sobre
     a posição crua mais recente — qualquer avanço, mudança de estado
     ou conclusão da transição fecha o veredito e zera o relógio.
  4. **Supressão por gesto manual** (`suppressEpisode`): qualquer
     remediação com as mãos do usuário — toggle reescrito para NEXT no
     volante/card, ou NEXT/PREVIOUS diretos — cala a autonomia naquele
     episódio. Sem isso, o NEXT manual em propagação (1-2 s até a faixa
     virar) seria seguido do NEXT autônomo no poll seguinte: pulo
     duplo. Um episódio recebe no máximo UM comando não provocado, e na
     presença do usuário nenhum — se o NEXT manual falhar, o usuário
     está ali e pressiona de novo.
  5. **Guarda de retomada cancelado antes do disparo**
     (`resumeGuard.cancel(reason = "NEXT autonomo do zumbi")`): o
     PLAYING que o NEXT produz é intencional — sem o cancelamento, uma
     cauda de proteção ativa ou a defesa de boot poderiam pausar a
     retomada que o próprio remédio produziu. O caso é quase sempre
     hipotético (para o zumbi existir, a música já estava tocando — a
     defesa de boot ou já desarmou ou é inerte), mas a inconsistência
     custava nada.
  6. **Instrumentação completa:** marcas `zumbi: histerese completa,
     NEXT autonomo autorizado` (com posição/duração/relógio), `NEXT
     autonomo entregue para <pkg>` e `NEXT autonomo falhou` no
     field-debug — cada disparo é reconstruível na análise forense.

- **Por que a filosofia "nunca comandar sem intenção" cede aqui:** no
  zumbi a faixa atual já acabou — não existe música para proteger e a
  única direção possível do NEXT é restaurar o que o usuário estava
  ouvindo quando a interrupção matou a faixa. A intenção é inferida do
  estado pré-interrupção, não inventada. E o contexto é um carro: exigir
  o gesto é exigir que o motorista desvie atenção para destravar uma
  máquina de estados que o vendor quebrou.

- **Análise de falsos positivos (custo delimitado):**
  - *Transição saudável lenta:* coberta pela histerese — na evidência de
    campo as viradas completam em ~1 s, ordem de grandeza abaixo dos
    ~10-12 s do disparo.
  - *Engasgo de buffering nos últimos ≤3 s de uma faixa* durando mais
    que detecção+histerese: custo é perder os segundos finais de uma
    faixa que já estava acabando — o mesmo teto de custo já aceito no
    ADR 0017 para a remediação no gesto.
  - *Fim de fila de verdade:* NEXT é no-op, benigno por construção.
  - *Corrida residual usuário × autonomia* (press colado no disparo):
    irredutível, limitada a uma faixa extra pulada.

- **Limites registrados:** o zumbi positivo nunca foi exercitado em
  campo — o primeiro disparo ao vivo será também o primeiro teste real
  da detecção (protocolo logs-test13 cobre); zumbi na última faixa
  segue sem remédio (NEXT no-op, igual ao comportamento anterior);
  player que não reporta duração via AVRCP permanece fora da cobertura.
