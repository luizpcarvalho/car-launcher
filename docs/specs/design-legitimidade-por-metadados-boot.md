# Design pendente: legitimidade de play phone-side por troca de metadados na janela de boot

> **IMPLEMENTADO em 24/12/2026 — ver ADR 0020.** Backward-only ~5 s,
> com um refinamento estrutural em relação a este documento: o compósito
> ingênuo título+artista+duração foi substituído pela **diferença
> confiante por componente** (componente desconhecido de um lado nunca
> testemunha transição), porque o fallback de fila preenche título sem
> duração no boot — o compósito ingênuo faria o refinamento de metadados
> auto-legitimar o fantasma. Texto abaixo preservado como registro da
> análise original.
>
> Nota de design salva em 18/12 para recuperação em sessão futura.
> Pergunta do usuário, análise de viabilidade e regras de implementação.

## A pergunta do usuário

> No boot inicial, seria possível identificar um play do usuário pelo
> celular quando acompanhado de um novo conjunto de metadados (nome da
> música/artista)? Exemplo: o usuário liga o carro, a head unit dá boot,
> e o usuário pega o celular e aperta em uma música **diferente** da que
> estava pausada.

## Por que a pergunta existe — o falso positivo atual

A defesa de boot single-shot (ADR 0010, emenda 2026-12-18) pausa uma
única vez qualquer PLAYING sem legitimidade nos primeiros 120 s de boot
(`MediaResumeGuardPolicy.BOOT_DEFENSE_WINDOW_MS`). O falso positivo
documentado em `MediaResumeGuardController.enforceBootDefense` é
exatamente o cenário do usuário:

> "O falso positivo restante e o play deliberado NO TELEFONE dentro da
> janela (nao passa por nenhum canal de legitimidade): pausado uma vez,
> o segundo toque ja sobrevive porque a defesa desarmou."

Canais de legitimidade existentes hoje:

1. Tecla real do volante proxied pela escudo (timestamp,
   `LEGITIMATE_KEY_GRACE_MS` = 3 s);
2. Play pelo card de mídia (desarma a defesa);
3. `btAutoPlay` ligado desliga a defesa inteira (retomar é o pedido).

Play iniciado **no telefone** não passa por nenhum canal — a proposta é
criar o primeiro canal phone-side.

## Fundação teórica — por que o sinal é forte

O auto-resume vendor/telefone só pode **retomar a faixa já carregada**
no player — não tem como *selecionar* faixa nova. Só o usuário (ou a
fila avançando sozinha) produz transição de identidade de faixa.
Portanto: PLAYING acompanhado de troca de faixa é forte evidência de
ação deliberada.

O baseline **não precisa persistir entre boots**: a sessão AVRCP, ao
vincular no boot, já entrega os metadados da faixa carregada em estado
pausado — a comparação é intra-sessão.

## ⚠️ A armadilha central: comparação instantânea NÃO funciona

A versão ingênua — "se os metadados no momento do PLAYING diferem da
faixa pausada, é legítimo" — quebra nas duas ordenações possíveis dos
eventos AVRCP:

1. **Metadata-first** (ordenação comum: player publica a faixa ao
   carregar, PLAYING só quando o buffer enche — em streaming, segundos
   depois): a troca de metadados chega *enquanto o estado ainda é
   PAUSED*. O baseline ("identidade da última observação pausada") é
   **contaminado pela própria ação do usuário** — quando o PLAYING
   chega, os dois lados da comparação já são a faixa nova e a
   transição fica invisível.
2. **State-first** (players otimistas que publicam PLAYING no toque e
   metadados depois): no instante do PLAYING os metadados ainda são os
   antigos — a comparação instantânea também falha.

**Formulação correta: correlação temporal, não comparação de estados.**
"Houve transição de identidade de faixa numa janela de alguns segundos
antes da transição para PLAYING."

## Regras de design obrigatórias

- **Baseline não-vazio é obrigatório.** A transição vazio→preenchido é
  ruído de propagação (metadados às vezes chegam vazios/"Not provided"
  no boot e preenchem depois — episódio documentado). Se contar como
  "troca", todo fantasma se auto-legitima e a defesa perde os dentes.
- **Primeira observação já em PLAYING** (auto-resume anterior ao attach
  — boot 3 da logs-test10): sem baseline, sem sinal, pausa como hoje.
  Correto: é o cenário-fantasma real.
- **Janela backward generosa é barata** (3-10 s): depois do attach os
  metadados ficam estáveis enquanto pausado, transições espúrias são
  raras. **Janela forward tem custo real**: esperar metadados após o
  PLAYING estende o blip audível dos fantasmas de verdade. Começar
  backward-only e medir em campo.
- **Buraco do avanço de fim de faixa**: se a faixa pausada estava
  exatamente no fim, o próprio auto-resume faz o player avançar — troca
  de metadados produzida pelo fantasma, que se auto-legitima. Raro
  (exige pausa no segundo exato do fim); custo é degradar para o
  comportamento pré-defesa. Documentar, não superengenharia.
- **Limite fundamental**: play no telefone *na mesma faixa* pausada é e
  sempre será indistinguível do auto-resume. O sinal é inerentemente
  parcial: cobre "usuário escolheu música diferente", não "resume da
  mesma".

## Identidade de faixa

Compósito sugerido: título + artista + duração (`MediaInfo` já carrega
os três). Título sozinho repete entre álbuns; duração discrimina bem.

## Integração com a semântica existente

Play legitimado por troca de faixa deve **desarmar a defesa de boot** —
mesma lógica das desarmadas por tecla real e por play no card: a partir
dali o usuário está no comando da sessão, e plays que propagam com
dezenas de segundos de atraso (player frio) são consequência das ações
dele.

## Tubulação já existente (implementação é pequena)

- `MediaInfo` carrega title/artist/durationMs;
- `MediaResumeGuardController.observePlayback(info)` é chamado a cada
  rebuild — ponto natural para alimentar o histórico de identidade;
- `enforceBootDefense` é o ponto de decisão;
- callbacks de metadados já disparam rebuild
  (`onMetadataChanged → notifyChanged`);
- lógica pura de correlação temporal vai para `core:common` (testável
  em JVM), seguindo o padrão de `MediaResumeGuardPolicy` e
  `EndOfTrackZombiePolicy`.

## Hipótese que precisa de evidência de campo ANTES de decidir a janela

**A ordenação metadata-first é dominante nos players em uso?** E quanto
tempo separa os dois eventos?

Como medir sem escrever código: o `FieldLog` já registra
`metadata: titulo=...` — num play deliberado no telefone, comparar o
timestamp da troca de metadados com o da transição PLAYING. Se o player
for state-first, a janela backward não captura nada e a feature exige
janela forward (com o custo de blip) — decisão que só faz sentido com
o log na mão.

## Em aberto — decisão pendente do usuário

Implementar direto com as regras acima (backward-only, janela ~5 s) ou
fazer primeiro uma rodada de campo medindo a ordenação dos eventos no
player real.
