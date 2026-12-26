# ADR 0023: Cache da última faixa por dispositivo Bluetooth

- **Contexto (rodada logs-test13, 25/12/2026):** o fallback de metadados
  pela fila now-playing (ADR 0018) é **estruturalmente morto nesta ROM**.
  A evidência da rodada é definitiva: nas 6 leituras `fila np:` dos dois
  ciclos de boot, a fila ou estava vazia (`n=0`) ou continha um item cujo
  próprio título é o placeholder — `titulos=[Not Provided]`. Não é falha
  de acesso ao browse: o título real **nunca** transita pelo canal de
  fila deste stack vendor. Com o metadado direto também em placeholder
  no connect, o card nascia vazio em toda reconexão até o primeiro play.

  O usuário propôs em campo: persistir os últimos metadados conhecidos
  por dispositivo conectado e usá-los como fallback na reconexão do
  mesmo dispositivo. Esta ADR implementa a proposta com os limites de
  segurança abaixo.

- **Decisão:**

  - **`LastTrackStore`** (feature:media): persiste por dispositivo
    (SharedPreferences, JSON por chave, máximo 8 dispositivos em janela
    de recência) título/artista/álbum/duração da última faixa com
    metadados diretos úteis. Capa não é persistida — só texto e
    duração.
  - **`BtDeviceIdentity`**: chave do telefone pela lista de pareados —
    exatamente um pareado → `mac:<endereço>`; zero ou vários → slot
    compartilhado `solo`. As fontes diretas de identidade estão mortas
    nesta ROM: bordas ACL nunca foram observadas e o broadcast vendor
    `com.android.bt.connected` não carrega extras. Refinamento pendente
    (proxies HEADSET/A2DP) fica para evidência de campo.
  - **Cadeia de fallback de display**: direto → fila now-playing →
    cache persistido. O cache entra somente quando os dois primeiros
    falham, e se dissolve na hora em que qualquer metadado real chega.
  - **Contrato "display apenas"** — o invariante central desta ADR:
    o cache NUNCA alimenta legitimidade de boot (ADR 0020), detector de
    zumbi (ADR 0017/0019) nem qualquer decisão de transporte. O dado é
    potencialmente velho (o usuário pode ter trocado de música longe do
    carro) e dado inventado não decide nada — é o pecado capital do
    projeto. Para garantir o invariante, a alimentação da legitimidade
    foi **separada do canal de display**: `observeTrackIdentity` recebe
    os metadados crus do controller (direto ou fila — dados genuínos do
    telefone), enquanto antes consumia o título já misturado do
    `MediaInfo`. O detector de zumbi segue com posição e duração crus.
  - O cache também conta como `hasMetadata` no snapshot — redundância
    barata ao `canPlay` (ADR 0022) para o caso de o bitmask de ações
    vir zerado em alguma propagação.
  - Permissão legada `BLUETOOTH` (maxSdk 30) adicionada ao manifest —
    sem ela `bondedDevices` falha na unidade de campo (API 29).
  - Evidência no field-debug: `cache ultima faixa: exibindo '<título>'
    dev=<chave>` throttled por assinatura, e `identidade BT: <chave>`
    na resolução — a leitura decisiva da próxima rodada.

- **Consequências e custos aceitos:**
  - **Staleness visível e autocorrigido:** se o usuário trocar de música
    no telefone longe do carro, o card exibe a faixa velha até o
    metadado real chegar (ou até o play revelar a verdade, no cenário
    em que ele nunca chega). Aceito — a alternativa é o card vazio de
    sempre, e a proposta original é do próprio usuário.
  - **Família multi-pareada** cai no slot `solo`: uma troca de telefone
    pode exibir a faixa do outro por alguns segundos. Mesmo custo
    visual temporário, mesma autocorreção.
  - **Durabilidade da verdade:** o cache reflete o que o telefone
    efetivamente retomará na maioria dos casos — players como Spotify
    recarregam a mesma fila/posição ao reabrir, então o dado "velho" é
    frequentemente o dado certo.
  - ADR 0018 segue valendo para ROMs cuja fila traga títulos reais — a
    cadeia consulta a fila antes do cache.
