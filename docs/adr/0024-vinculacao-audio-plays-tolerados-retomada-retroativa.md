# ADR 0024: Vinculação de áudio para plays tolerados e retomada retroativa de legitimidade

- **Contexto (rodada logs-test13, 25/12/2026):** relato do usuário — ao
  escolher uma música diferente no Spotify do celular, o card atualiza
  tudo (metadados, progresso, play/pause) mas **nenhum som sai** até
  intervenção manual (play/pause no volante). A evidência fechou três
  fatos:

  1. **O silêncio é o sink passivo da TS18**, mecanismo já documentado
     no `AvrcpAudioWaker` desde a era ADR 0010: o áudio BT segue por
     caminho de hardware (módulo BT → amplificador), a montante do
     Android — a unidade nunca expõe `TYPE_BLUETOOTH_A2DP` no
     AudioManager (saídas sempre `1,2,4` em toda a rodada, mesmo com
     som saindo). O caminho abre quando um comando de transporte
     atravessa o canal AVRCP — `play()` vincula mesmo sendo no-op
     phone-side; `pause()` não vincula. Play que nasce no telefone não
     atravessa o canal: metadados/progresso fluem, som não.
  2. **Detecção de silêncio é estruturalmente impossível** neste
     hardware: os estados com-som e sem-som são bit a bit idênticos em
     tudo que o Android observa. Por isso não existe solução reativa —
     ou se vincula proativamente com critério, ou nunca.
  3. **A legitimidade phone-side (ADR 0020) é estruturalmente inerte
     neste ambiente** — zero disparos na rodada. Ordenação state-first:
     os metadados da faixa nova chegam 9–12 ms DEPOIS do PLAYING, fora
     da janela backward por construção. O que salvou os plays do
     usuário foi o orçamento de disparo único da defesa, já gasto no
     fantasma — não a legitimidade.

  A era da escudo (emenda 18/12) suprimiu todos os wake/probe assumindo
  que "a primeira interação real do usuário vincula sob demanda". O
  relato é a rejeição desse custo: o usuário não quer interação nenhuma
  quando ele mesmo iniciou a música no telefone.

- **Decisão:** dois mecanismos com gating, implementados em
  `AudioBindingPolicy` (pura, core:common, testada em JVM) e
  `MediaResumeGuardController`:

  **A. Binding de plays tolerados.** Todo PLAYING que a defesa de boot
  NÃO pausou recebe um `play()` de vinculação — um por episódio
  contínuo de reprodução, ancorado no `playingSince`. A linha de
  decisão espelha a da própria defesa: fora da janela de boot os plays
  já são presumidos intencionais (a defesa nem existe lá), e dentro
  dela o que a defesa poupa passou pelo crivo. Episódios pausados por
  QUALQUER defesa — boot ou proteções de cauda TTS/HOME — ficam
  suprimidos: sem isso o play() de binding chegaria junto do pause e
  os dois se anulariam na propagação, mantendo viva a retomada que a
  defesa acabou de matar.

  **B. Retomada retroativa de legitimidade.** Episódio pausado pela
  defesa que revela troca confiante de identidade de faixa dentro de
  4 s do seu início era o usuário escolhendo música — retomado com um
  `play()` (que também vincula). A vigília independe do estado
  corrente: a propagação do pause leva ~3,3 s (medido nos dois ciclos
  da rodada) e a evidência pode ser observada depois do STOPPED. Cobre
  a ordenação state-first que a janela backward do ADR 0020 não alcança
  estruturalmente. Custo quase zero neste ambiente: pause+play com
  centenas de ms de diferença se anulam na propagação lenta, e o play
  estava silencioso de qualquer forma — nem blip audível existe para
  interromper.

- **⚠️ REVERSÃO — leia antes de testar em campo:**
  - **Kill-switch em Config:** "Ativar som do Bluetooth automaticamente"
    (seção Mídia, default ligado, incluído no backup de configurações).
    Desligar zera os dois mecanismos — a política recebe `enabled=false`
    e fica completamente inerte: o comportamento volta a ser
    **exatamente** o da era anterior, sem rebuild nem reinstalação.
  - **Reversão total de código:** toda a decisão vive em
    `AudioBindingPolicy` (core:common) e em dois pontos do
    `MediaResumeGuardController` (`onDefensePause` +
    `evaluateAudioBinding`). Remover a chamada de avaliação no
    `enforce` apaga o comportamento sem tocar em mais nada — as
    defesas não dependem dela.
  - **Evidência de campo para julgar:** marcas `audio binding: play()
    de binding enviado` e `... de retomada retroativa enviado` no
    field-debug. Cada marca deve corresponder a um play que o usuário
    iniciou. Marca colada em fantasma (PLAYING sem nenhum gesto) é o
    sinal de falha a reportar.

- **Limites documentados:**
  - **Play phone-side na mesma faixa dentro da janela de boot:** a
    defesa pausa uma vez (falso positivo já documentado no ADR 0020 —
    indistinguível do fantasma) e a retomada retroativa NÃO resgata:
    não há troca de faixa. O segundo toque sobrevive e esse já vincula.
    Limite fundamental, inalterado.
  - **Baseline de ruído:** quando nenhum metadado útil antecede a faixa
    escolhida (boot 2 da rodada: tudo `"Not Provided"` antes de "One"),
    a primeira identidade útil estabelece baseline em vez de testemunhar
    transição — sem evidência, sem retomada retroativa. O binding de
    plays tolerados cobre o caso comum (defesa pré-gasta pelo fantasma);
    o restante degrada para pausa-única + segundo toque com som —
    estritamente melhor que hoje.
  - **Corrida pause×binding:** pause do usuário dentro de ~1-2 s do
    início do play pode ser desfeito por um binding em voo (o espelho
    atrasa). Autolimitado — o segundo pause já não sofre binding novo
    (latch do episódio).
  - **Reconnect com auto-resume fora de boot:** se o vendor disparar
    fantasma num reconnect de meio de sessão, ele agora fica audível
    (antes era silencioso). Nunca observado em log — os fantasmas são
    fenômeno de connect-de-boot — e o custo é a própria música do
    usuário retomando, corrigível com um pause. Aceito conscientemente.
  - **Buraco do avanço de fim de faixa** (ADR 0020) agora também afeta
    a retomada: faixa pausada no segundo exato do fim + auto-resume
    avançando a fila produz troca que se auto-legitima. Raro; degrada
    para o mundo sem defesa.
