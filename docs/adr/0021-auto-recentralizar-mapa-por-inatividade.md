# ADR 0021: Auto-recentralizar o mapa no puck após inatividade

- **Contexto:** o core do Organic Maps derruba o modo de posição para
  `NOT_FOLLOW` no primeiro arraste do usuário e **nada o traz de volta
  sozinho** — o app oficial se comporta igual e o launcher copiava essa
  escolha (comentário histórico no `ModeChangeListener` do
  `OrganicMapsRuntime`). Numa head unit o efeito é desproporcional: um
  pan acidental no mini-mapa do dashboard (toque gordo, raspão de dedo)
  ou uma olhada rápida num ponto ao redor deixam o mapa descentralizado
  **para sempre** até o motorista perceber e apertar o botão de
  recentralizar — atenção desviada para destravar um estado que quase
  nunca era intenção. Todo sistema de navegação automotivo (Waze,
  Google Maps em modo direção, navegadores OEM) recentraliza
  automaticamente após alguns segundos ociosos. Em 24/12 o usuário
  pediu a verificação de viabilidade e a implementação, delegando o
  intervalo ("10 segundos ou o que achar interessante").

- **Fundação técnica:** a viabilidade é alta porque a arquitetura
  existente já entrega os três ingredientes — (1) o veredito de
  "descentralizado" chega pronto do engine: pan → `NOT_FOLLOW`, lido
  via `LocationState.getMode()` (nenhuma geometria puck-centro
  necessária); (2) o atuador existe: `requestMode()` com a máquina de
  modos orientada a eventos, mesmo caminho do botão manual; (3) o funil
  de toques é único: `OrganicMapsGestureFilter` vê todos os gestos do
  mapa dos dois hosts (mini-mapa e tela cheia) — bastou um relógio de
  "última interação qualquer" ao lado dos relógios de tap já existentes.

- **Decisão** (`AutoRecenterPolicy`, pura em core:common, testada; poll
  de 1 s no `OrganicMapsRuntime` avaliando modo + ociosidade + supressões):

  1. **Timeout de 10 s ancorado na ÚLTIMA INTERAÇÃO, não no instante do
     descentramento.** Enquanto o usuário mexe no mapa (pan contínuo,
     pinch, exploração longa) nada dispara — um recenter no meio de um
     gesto ativo lutaria contra a mão do motorista. Na prática:
     descentralizou, largou, 10 s → recentraliza. `lastInteractionMs`
     cobre TODO evento de toque — inclusive os gestos de rotação
     engolidos pelo filtro — porque o que importa é o usuário mexendo,
     não o destino do evento.
  2. **Disparo único por episódio de descentramento** — o mesmo
     conservadorismo do zumbi (ADR 0019): o token é consumido mesmo se
     a sequência de modo falhar, porque a máquina de modos tem orçamento
     e retry próprios e re-disparos resetariam seu contador de passos no
     meio do voo. Novo pan = novo episódio, rearma. Um pan coberto pelo
     botão manual encerra o episódio sem deixar disparo pendente.
  3. **Alvo = a preferência "girar mapa com a direção"** lida DIRETO do
     DataStore no runtime (não do `desiredHeadingFollow`, que só é
     alimentado na composição de um host): ligada → `FOLLOW_AND_ROTATE`,
     desligada → `FOLLOW` norte-cima. Coerente com o que o mapa faria
     por conta própria naquele instante.
  4. **Supressão durante revisão de rota** (`RouteState.Building` /
     `Ready`): o planejamento enquadra a rota origem→destino inteira
     para o usuário avaliar antes de "Navegar" — recentralizar ali
     destruiria a revisão, o caso hostil mais claro. A supressão NÃO
     consome o token: se a revisão termina e o mapa continua
     descentralizado e ocioso, o disparo sai no primeiro tick. Em
     **navegação ativa não há supressão** — é o caso de maior valor da
     feature (inspeção da rota à frente volta sozinha ao puck).
  5. **Toggle em Config → seção do mapa, default LIGADO** — padrão de
     todo navegador automotivo, reversível se incomodar no campo.
     Exportada/importada no backup de configurações.
  6. **Instrumentação:** marca `auto-recentro: 10s ocioso,
     alvo=<modo>` no field-debug a cada disparo — a forense reconstrói
     frequência e contexto, e um disparo por episódio não polui o log.

- **Sem supressão de painel de lugar/busca/favoritos:** os overlays não
  dependem da câmera — o recenter não fecha painel nem perde estado, e
  parado (lendo um POI) o recentralizar é visualmente inofensivo.
  Adicionar supressão acoplada a estado de UI de composable seria
  complexidade sem custo de não tê-la comprovado em campo. Se a
  experiência mostrar o contrário, o ponto de extensão é único
  (o `suppressed` do poll).

- **Interações conhecidas registradas:**
  - *Pan em sequência de modo em voo:* a máquina de modos já completava
    sequências apesar de pan manual (comportamento pré-existente do
    boot/heading-sync) — independente desta feature e fora de escopo.
  - *`NOT_FOLLOW` exige posição:* sem fix de GPS o modo é
    `NOT_FOLLOW_NO_POSITION`, fora do discriminante — sem GPS não há
    disparo (recentralizar sem puck é sem sentido de qualquer forma).
  - *Pinch-zoom:* se o core derrubar o modo em pinch (a verificar em
    campo — o comentário histórico só atesta arraste), o zoom exploratório
    também recentraliza em 10 s ociosos — coerente com a intenção da
    feature, e a observação vale registrar na forense.

- **Limites registrados:** o polinômio de estados do engine (quando o
  core enquadra rota, se modo cai ou não) é observado em campo, não
  lido do nativo — a supressão por revisão cobre o caso hostil
  independentemente da resposta; a precisão do disparo é ±1 s (período
  do poll), irrelevante para um timeout de 10 s; a corrida residual
  "usuário toca no exato instante do disparo" é irredutível e custa um
  recenter benigno.
