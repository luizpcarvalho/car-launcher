# ADR 0015: HOME estavel e callback de pacotes com leases

- **Contexto:** a rodada `logs-test2` (15/12/2025) mostrou dois
  `home_ready` em menos de 2 s e, logo em seguida, crash fatal em
  `LauncherApps.unregisterCallback` (`IllegalStateException: Not registered`).
  A navegacao usava `popBackStack(HOME)` para atender ao botao Home; quando a
  HOME ja era o destino do topo nao havia nada para desempilhar, entao o
  fallback `navigate(HOME) { popUpTo(0) }` destruia e recriava a HOME. Cada
  recriacao podia sobrepor ViewModels que compartilham o mesmo callback
  singleton de pacotes: o release do ViewModel antigo desregistrava o callback
  ainda necessario ao novo, e o release posterior caia em `Not registered`.
  O mesmo efeito reiniciava mini-mapa, ViewModels e a campanha de clima.

- **Decisoes:**
  - Pedido de Home com a HOME ja no topo e **no-op**. Quando o topo for
    outra tela, o comportamento permanece `popBackStack(HOME)`; o fallback de
    recriar o grafo so existe para o caso anomalo de a HOME nao estar na
    back stack.
  - O callback de `LauncherApps` pertence ao repositorio singleton e e
    consumido por **leases com contagem de referencia**. O primeiro lease
    registra; releases sao idempotentes; somente o ultimo release desregistra;
    falhas de register/unregister sao logadas sem propagar em limpeza de
    lifecycle — o launcher nunca pode morrer por ordem/timing de ViewModels.
  - Trabalho disparado pela HOME precisa tolerar sobreposicao e cancelamento.
    Em particular, a campanha automatica de clima verifica novamente o estado
    persistido dentro da secao critica do repositorio e nao reexecuta um dia
    ja finalizado (`COMPLETE`/`PARTIAL`) por uma retomada concorrente.

- **Alternativas:**
  - Apenas envolver `unregisterCallback` em `try/catch` nos call sites —
    rejeitada: evita o crash imediato, mas nao impede o observador antigo de
    desregistrar o callback ainda usado pelo observador novo.
  - Mover toda a campanha de clima para um escopo application-level —
    adiada: eliminada a recriacao espuria, o ViewModel da HOME permanece vivo
    na back stack durante o uso normal; morte real de processo ja e coberta
    pelo checkpoint persistido.
  - Manter a recriacao da HOME como "reset" deliberado — rejeitada: o custo
    de recriar mapa/ViewModels e alto na TS18 e nenhum estado depende desse
    reset quando a propria HOME ja esta visivel.

- **Consequencias:** menos recomposicao e menor risco de corrida ao voltar de
  apps externos; a grade continua atualizando em install/uninstall sem derrubar
  o processo. Validacao parcial em emulador e pendencias de campo estao na
  rodada 15/12 de `docs/testes-no-carro.md`. O Baseline Profile foi
  regenerado por tocar caminhos quentes de startup/navegacao.
