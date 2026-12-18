# ADR 0016: Painel de lugar so com toque deliberado — gesto tap-like e defesa em profundidade no fechamento

- **Contexto:** o core Organic Maps ativa o place page por eventos
  programaticos alem do toque (bug de campo 12/2025: painel "Lugar"
  abrindo sozinho no meio da navegacao, e fecha-lo ainda derrubava a
  rota). A rodada de 15/12 instituiu um gate temporal: so abre painel
  se houve `ACTION_DOWN` no mapa nos ultimos 1,5 s. O gate zerou as
  ativacoes espurias no logs-test9 — mas o relogio marcava QUALQUER
  `ACTION_DOWN`, inclusive o inicio de pan e pinch: uma ativacao
  programatica colada num gesto de arrastar o mapa passaria no gate
  sem toque deliberado algum. Alem disso, a decisao de fechar o painel
  sem tocar no popup nativo dependia apenas da maquina de estado da UI
  — sem defesa contra dessincronia com a verdade nativa.

- **Decisao:**
  1. **O relogio de toque deliberado so registra gesto tap-like** — um
     dedo so, sem deslocamento alem do `scaledTouchSlop`. O
     `OrganicMapsGestureFilter` rastreia um tap-candidato por gesto:
     invalida no segundo dedo (`ACTION_POINTER_DOWN`), no movimento
     alem do slop e no cancelamento; conclui no `ACTION_UP` valido.
     Dois sinais alimentam o gate: o candidato EM CURSO (cobre o
     long-press, cuja ativacao dispara com o dedo ainda na tela) e o
     ultimo tap concluido. Pan/pinch/rotacao nunca abrem painel, mesmo
     colados numa ativacao programatica — a janela de 1,5 s permanece
     so para a causalidade temporal do tap legitimo.
  2. **Fechamento com defesa em profundidade:** alem da maquina de
     estado da UI, `RoutingController.get().isNavigating()` tambem
     barra o `nativeDeactivatePopup`. Falha na consulta trata como
     navegando: o caminho do circulo de selecao e sempre seguro, o do
     popup nunca e inocente.

- **Limite causal registrado:** sem correlacao geo entre o ponto
  tocado e o objeto ativado (exigiria projetar tela→geo no instante do
  toque, com a camera em movimento no modo follow), um tap numa area
  vazia seguido de ativacao programatica dentro de 1,5 s ainda passa
  no gate. E o melhor discriminante disponivel no SDK 0.3.1; se o
  campo mostrar ativacao espuria dentro da janela, a correlacao geo
  vira a proxima iteracao.

- **Consequencias:** exigencias do painel, agora cobertas por
  construcao — (a) nada abre o painel exceto toque deliberado; (b)
  fechar nunca finaliza rota ativa (dupla barreira); (c) fechar sempre
  apaga a selecao do mapa (ambos os caminhos de dismiss limpam); (d)
  o painel nunca esconde a navegacao ponto a ponto (composicao
  empilhada nos dois hosts + `routeState` preservado no recalculo,
  ADR 0009 emenda 18/12). Validacao em campo entra na rodada
  logs-test11.
