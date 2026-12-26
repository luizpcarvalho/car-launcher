# ADR 0022: Emergência por ação de play — controles habilitados mesmo sem metadados

- **Contexto (rodada logs-test13, 25/12/2026):** relato do usuário — ao
  conectar o Bluetooth, mesmo sem metadados no card, **os controles do
  volante funcionam**, mas os botões de transporte na tela
  (previous/next/play-pause) ficam com aspecto de desabilitado —
  alpha 0.38 e inertes. Nada indica ao usuário que ele pode dar play.

  O mecanismo, fechado pela evidência de campo e pelo código:

  1. O seletor de sessão (regra 3, ADR 0018) exigia **metadados úteis**
     para emersão de sessão PAUSED/STOPPED — proteção contra "parado de
     verdade" imaginada antes de se conhecer o ambiente real.
  2. Nesta ROM o espelho AVRCP **nunca** expõe título real no connect —
     nem pelo metadado direto (`"Not Provided"`) nem pela fila
     now-playing, que carrega o placeholder **dentro dos próprios itens**
     (`fila np: n=1 titulos=[Not Provided]`, todas as 6 leituras da
     rodada em ambos os ciclos de boot). Sem metadados úteis, o seletor
     retornava null → `MediaUiState.Empty` → card ocioso com controles
     esmaecidos e inertes.
  3. Enquanto isso a sessão era plenamente controlável: a escudo faz
     proxy das teclas do volante direto para a sessão AVRCP
     **independente do card**, e o telefone respondia (transições
     PLAYING/PAUSED documentadas na rodada a cada tecla). O card tratava
     como inexistente uma sessão que operava o telefone.
  4. O "parado de verdade" que a exigência de metadados evitava nunca
     se concretizou em campo neste ambiente — a única sessão existente é
     o espelho do telefone, sempre retomável enquanto o link vive.

- **Decisão:** sessão PAUSED/STOPPED passa a emergir quando anuncia
  ação de play no bitmask do `PlaybackState` (`ACTION_PLAY` ou
  `ACTION_PLAY_PAUSE`), **mesmo sem metadados** — `canPlay` no
  `MediaSessionSnapshot` e regra 3 do seletor ampliada para
  `hasMetadata || canPlay` (pura em core:common, testada em JVM). O
  critério de verdade passa a ser o do próprio transporte: se a sessão
  anuncia play e o comando não faz nada, a falha acontece no toque —
  visível, corrigível — não na composição silenciosa de um card
  enganosamente desabilitado.

  Sem ação de play anunciada e sem metadados, o comportamento anterior
  segue: estado vazio.

- **Consequências:**
  - O card exibe "Desconhecido" (título/artista nulos) com controles
    **habilitados** no cenário de connect sem metadados — exatamente a
    affordance que o usuário pediu: dá para ver que play existe.
  - O cache de última faixa (ADR 0023) cobre a maioria dos casos com
    título real; esta regra cobre o resto — primeiro uso, cache vazio,
    troca de telefone.
  - Custo aceito: uma sessão hipotética que anuncie play sem executar
    nada exibiria controles que falham no toque. Não existe evidência
    desse caso neste ambiente; se aparecer em campo, a forense a
    distingue pela assinatura de sessões no field-debug.
  - Casamento com o zumbi/zumbi-autônomo: nenhum — a emersão não altera
    estados de reprodução nem alimenta observadores.
