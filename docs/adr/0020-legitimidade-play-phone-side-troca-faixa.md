# ADR 0020: Legitimidade de play phone-side por troca de faixa no boot

- **Contexto:** a defesa de boot single-shot (ADR 0010, emenda
  2026-12-18) pausa uma vez qualquer PLAYING sem legitimidade nos
  primeiros 120 s de boot. O falso positivo documentado era o play
  deliberado **no telefone** dentro da janela — o usuário liga o carro,
  pega o celular e aperta numa música: pausado uma vez, só o segundo
  toque sobrevive. A nota de design
  (`docs/specs/design-legitimidade-por-metadados-boot.md`, 18/12)
  analisou a viabilidade do primeiro canal de legitimidade phone-side e
  deixou em aberto implementar direto (backward-only, ~5 s) ou medir
  antes a ordenação metadata-first/state-first em campo. Em 24/12 o
  usuário decidiu implementar — o pior caso da ordenação state-first é
  a feature inerte, sem custo, e a mesma rodada de campo que valida o
  comportamento mede a ordenação de quebra.

- **Fundação teórica:** o auto-resume vendor/telefone só pode
  **retomar a faixa já carregada** — não tem como selecionar faixa
  nova. Só o usuário (ou a fila avançando sozinha) produz transição de
  identidade de faixa. PLAYING precedido de troca de faixa é forte
  evidência de ação deliberada.

- **Decisão** (`TrackChangeLegitimacyPolicy`, pura em core:common,
  testada; alimentada pelo `observePlayback` do
  `MediaResumeGuardController` a cada rebuild):

  1. **Correlação temporal, não comparação de estados.** A pergunta é
     "houve transição confiante de identidade numa janela backward de
     5 s antes da transição para PLAYING" — nunca "os metadados atuais
     diferem da faixa pausada", que quebra nas duas ordenações
     possíveis (metadata-first contamina o baseline com a própria ação
     do usuário; state-first ainda não publicou os metadados novos).
  2. **Janela backward-only.** Troca que chega depois do PLAYING não
     legitima: estender para frente alongaria o blip audível dos
     fantasmas de verdade. Na ordenação state-first a feature simplesmente
     não dispara — degrada para o comportamento anterior, sem custo.
  3. **Baseline não-vazio obrigatório.** A primeira observação útil só
     estabelece baseline — vazio→preenchido é ruído de propagação de
     boot, e contar como troca auto-legitimaria todo fantasma.
     Observações sem título útil são ignoradas (nem transição nem
     re-baseline): a comparação é sempre entre identidades úteis
     consecutivas.
  4. **Diferença confiante por componente** — a correção estrutural em
     relação ao compósito ingênuo do design: transição existe quando o
     **título** muda, ou quando o artista difere com **ambos** os lados
     conhecidos, ou quando a duração difere com **ambas** positivas.
     Sem isso o fantasma se auto-legitimaria estruturalmente neste
     ambiente: no boot com sessão inativa o fallback de fila (ADR 0018)
     preenche título/artista mas a duração vem zerada (só existe no
     metadado direto); quando o play fantasma reativa a sessão, o
     metadado completo chega — MESMA faixa, compósito diferente.
     Componente desconhecido de um lado nunca testemunha transição, e
     o refinamento não produz sinal.
  5. **Play legitimado desarma a defesa de boot** — mesma lógica das
     desarmadas por tecla real e por play no card: a partir dali o
     usuário está no comando da sessão. Marca no field-debug:
     `boot: play legitimado por troca de faixa no telefone; defesa
     desarmada` com faixa/instantes para a forense medir a ordenação
     real dos eventos.
  6. Troca de pacote da sessão zera o baseline — identidades de sessões
     diferentes não são comparáveis.

- **Limites e buracos documentados (todos aceitos no design):**
  - *Play na MESMA faixa pausada* é e sempre será indistinguível do
    auto-resume — o sinal cobre "escolheu música diferente", nunca
    "resume da mesma". Segue pausado uma vez; o segundo toque sobrevive.
  - *Buraco do avanço de fim de faixa:* pausa no segundo exato do fim +
    auto-resume → a fila avança sozinha e o fantasma produz a própria
    troca que o legitima. Raro; degrada para o comportamento pré-defesa.
  - *Baseline misto de fontes:* antes da sessão ativar, a identidade
    usa o título do fallback de fila; depois, o metadado direto. Se um
    player formatar o título da fila diferente do título do metadado
    para a mesma faixa, o refinamento vira falsa troca. Mitigação:
    nenhuma estrutural — o campo decide (as linhas `fila np:` e os
    títulos nas marcas de legitimidade são comparáveis na forense);
    reverter é trivial se a hipótese se confirmar.
  - *Cauda reativa (HOME_RETURN/NAVIGATION_GUIDANCE) fora do escopo:*
    o canal não consome proteções ativas — a janela de 1,2 s torna o
    cenário (tocar música nova no telefone colado no fim de uma
    interrupção do launcher) praticamente impossível para um humano.

- **Alternativas rejeitadas:**
  - *Medir a ordenação antes de implementar:* descartado pelo usuário —
    backward-only é inerte no pior caso e a validação de campo mede a
    ordenação de quebra.
  - *Identidade só-título:* mais simples, mas perde a discriminação
    mesmo-título (versões ao vivo/remix/álbums distintos) — o compósito
    confiante a preserva sem reabrir o buraco do refinamento.
  - *Janela forward:* custo real de blip nos fantasmas de verdade;
    backward-first conforme o design.
