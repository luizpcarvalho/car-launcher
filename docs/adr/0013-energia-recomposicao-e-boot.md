# ADR 0013: Energia, recomposicao e boot — auditoria estatica de 12/2025

- **Contexto:** Auditoria estatica de bugs/performance/energia cobrindo boot, navegacao de telas, pipeline de rota e custo continuo de runtime na TS18 (Unisoc A55, always-on com keep-alive). Achados priorizados; este ADR registra as decisoes de desenho que atravessam modulos. Os bugs pontuais (attach selado de rota, play/pause por binder) estao documentados nos comentarios de codigo.

- **Decisoes:**
  - **GPS do sistema segue SCREEN_ON/OFF explicitamente.** Na TS18 a Activity launcher nao recebe ON_STOP ao apagar a tela, entao o lifecycle nao salva: o receiver para a fonte no SCREEN_OFF e religa no SCREEN_ON somente se foi ele quem parou (`stoppedByScreenOff`) e somente se havia producao de fixes em curso — ligar a tela dentro de outro app nunca acorda o GPS sem consumidor. Navegacao ativa nunca e interrompida.
  - **Leases de GPS do OM sao sempre delimitados por ciclo de vida.** Nenhum consumidor process-wide pode segurar lease permanente (a tela de regioes segurava — bastava abri-la uma vez no setup para o GNSS ficar ligado por semanas, anulando o desenho de holds dos demais hosts). A ordenacao por proximidade do catalogo usa `savedLocation` como fallback.
  - **Tickers no escopo minimo do composable, na precisao do mostrador.** Relogio HH:MM ticka por minuto alinhado na virada (`rememberMinuteNowMs`) dentro do card que o exibe — nunca no `uiState` compartilhado: um ticker de 1 s no estado agregado reemitia `DashboardUiState` inteiro por segundo e arrastava recomposicao de cards estanques. Estados agregados de ViewModel nao carregam relogio.
  - **TTS embutido e lazy com pre-aquecimento por intencao de rota.** O modelo (~19 MB onnx) nao carrega no boot: `warmUp()` dispara no `selectDestination` (planejamento antecede a primeira manobra em minutos) e na retomada de navegacao. Falha de init permite retry no proximo warm-up — melhor que a tentativa unica de boot anterior.
  - **Polls ociosos relaxam; eventos seguem imediatos.** O poll de midia (rede de seguranca) cai de 2 s para 15 s apos ~1 min sem sessoes; attach/callbacks/ACL continuam disparando rebuild na hora. Padrao aplicavel a outros polls futuros.
  - **Instrumentacao antes de mexer no boot.** O init nativo do OM bloqueia a main por centenas de ms (exigencia do SDK); posterga-lo para depois do primeiro frame e um trade-off real (HOME mais cedo vs mapa pronto mais tarde) que exige medicao na TS18 — marcos `om_main_block_start/end` no `startup-metrics.jsonl` alimentam a decisao, sem mudanca de comportamento ainda.

- **Alternativas:**
  - `startService`+wakelock para manter GPS continuo (head unit alimentada) — rejeitada: viola RNF-06 e o consumo do GNSS nao e zero nem alimentado (termico).
  - Fatiar `DashboardUiState` em flows separados por card — adiado: o slicing nas bordas da composicao ja protege as subarvores pesadas; reavaliar se o shuffle de 1 Hz dirigindo ainda aparecer em profiling.
  - Descartar anuncios TTS durante o warm-up — aceito: a janela e pequena e so existe na primeira navegacao do processo.

- **Consequencias:** Validacao em campo em `docs/testes-no-carro.md` (rodada "energia, recomposicao e boot"). O experimento de postergar o init do OM fica bloqueado na medicao dos marcos — nao implementar sem os numeros.
