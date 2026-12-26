# Checklist de testes no carro

> Espelho da seção 9 do plano. Cada sessão registra: data, versão do app,
> versão do pacote de mapas e resultado. **Nada é declarado validado sem
> passar por aqui com a unidade real.**

## Build de campo: sempre RELEASE (desde 15/12/2025)

**Testes de campo usam `app-online-release.apk` — nunca mais o debug.**
Os diagnosticos necessarios continuam todos disponiveis no release:
`StartupTimer` (startup_metrics.jsonl), `FieldLog` (field-debug.log),
crash-log e broadcasts ficam no source set `main`, sem gate de
`BuildConfig.DEBUG`. O que muda no release e so performance — e ela e
brutal na janela de boot: medido no mesmo emulador, o trecho
`activity_onCreate -> first_frame` caiu de 905 ms (debug) para 181 ms
(release), 5x — na ARM fraca da TS18 a diferenca tende a ser maior,
porque o debug nao tem AOT, JIT-compila tudo na hora, roda StrictMode
e nao passa por R8. Otimizar boot medindo debug e otimizar o alvo
errado.

Diferencas operacionais do release (cuidado — e OUTRO app):

- Package `app.carlauncher` (sem `.debug`): instala AO LADO do debug,
  nao substitui. Definir como HOME padrao e desinstalar o debug depois
  de validado (`adb uninstall app.carlauncher.debug`).
- Logs/metricas em `/sdcard/Android/data/app.carlauncher/files/`
  (sem `.debug`). Coleta:
  `adb pull /sdcard/Android/data/app.carlauncher/files/ campo-logs/`
- Ajustes e mapas NAO migram automaticamente (storage por app). Copiar
  os mapas sem re-download:
  `adb shell "mkdir -p /sdcard/Android/data/app.carlauncher/files && cp -r /sdcard/Android/data/app.carlauncher.debug/files/260714 /sdcard/Android/data/app.carlauncher/files/"`
  (o subdiretorio numerico e a versao dos mapas — conferir o nome real
  com `ls` antes de copiar)
- Build assinado: `./gradlew assembleOnlineRelease` — exige
  `keystore.properties` na raiz (docs/manual-do-dono.md §3). Toda
  atualizacao futura precisa do MESMO keystore.

## Sessão: ____________  Data: ____/____/______  App: v____  Mapas: ____

### Recuperação do launcher e navegação
- [ ] Com navegação ativa, encerrar deliberadamente o processo do launcher;
      abrir novamente e confirmar oferta de retomada para o destino correto
- [ ] Recusar a retomada e confirmar que o próximo início não oferece o destino
- [ ] Reiniciar a unidade durante navegação ativa e confirmar recuperação da HOME
- [ ] Testar switches de evitar pedágio/estrada não pavimentada e verificar
      o comportamento da rota na TS18

### Launcher (Etapa 2)
- [ ] Barra inferior: adicionar quatro apps pelo botão `+`; confirmar que
      não é possível adicionar um quinto e que tocar em cada favorito abre o app
- [ ] Definir o app como launcher padrão e confirmar que Home abre a grade
- [ ] Voltar ao launcher original pelos ajustes da unidade (registrar em
      `docs/recuperacao.md`)
- [ ] Abrir um app da grade; voltar com Home → retorna ao launcher
- [ ] Instalar/desinstalar um app → grade atualiza sem reiniciar
- [ ] Pressão longa: adicionar/remover do dock, ocultar app, ver informações
- [ ] Apps ocultos aparecem em Configurações e podem ser reexibidos
- [ ] Busca filtra sem acento; ordenações alfabética/mais usados/recentes
- [ ] Barra de status: hora 24h, ícones Wi-Fi/Bluetooth/volume funcionais
- [ ] Abertura a frio ≤ 2 s (meta; registrar medição)
- [ ] Forçar crash 3× em < 60 s → modo de segurança com saída para o
      launcher original
- [ ] Matar o processo (ex.: `adb shell am kill`) e reabrir → rota e busca
      restauradas
- [ ] StrictMode limpo (sem I/O na main thread) em uso normal

### Pendências gerais da Etapa 1 🧑
- [ ] Instalar `app-debug.apk` da variante **offline** na unidade/emulador
- [ ] Confirmar que o app abre e a tela aparece
- [ ] (Quando houver device profile real) re-rodar `tools/device-probe.sh`

### Mídia (Etapa 3)
- [ ] Ativar o acesso do launcher em
      Configurações do sistema → Notificações → acesso às notificações
      (ou via `adb shell cmd notification allow_listener app.carlauncher/app.carlauncher.feature.media.data.MediaNotificationListener`;
      em debug o pacote é `app.carlauncher.debug` — o card mostra o comando exato)
- [ ] Tocar música em app local e via Bluetooth → card mostra título/artista/capa
- [ ] Play/pause/próxima/anterior funcionam nos dois casos
- [ ] Controles na base do card (anterior / play-pause / próxima):
      realçam ao toque e o play/pause alterna o ícone play↔pause
- [ ] Com saída de áudio via Bluetooth (A2DP), os controles do card
      continuam comandando a faixa normalmente
- [x] Parear o celular via Bluetooth e tocar música NELE sem abrir
      nenhum player na head unit → card deve mostrar artista/música
      automaticamente via AVRCP (sessão remota exposta pelo media
      center do sistema); anotar se a sessão aparece ou não
      **(TS18, 09/12: OK — sessão aparece sozinha em ~5s via polling
      ocioso do MediaRepository; antes só aparecia após abrir o
      player. Restam validar troca de faixa e primeiro boot frio.)**
- [ ] **🧑 CRÍTICO (ADR 0010):** reboot da unidade com celular já
      conectado via BT → dar play no celular **sem abrir o player BT**
      → card deve mostrar artista/música, **som sair imediatamente** e
      controles do volante funcionarem. O launcher conecta ao
      `BluetoothMediaBrowserService` do media center via `MediaBrowser`
      e envia um `play()` de wake único ao detectar `STATE_PLAYING`
      (destrava AudioFocus/A2DP/SWC da central). Em builds debug,
      verificar `field-debug.log` por linhas `AvrcpMedia`
- [ ] **BT pausado (ADR 0010):** com música pausada no celular,
      conectar o BT → card deve mostrar a faixa pausada (se a ROM
      publicar metadados em PAUSED) e os controles do volante devem
      funcionar sem tocar no card — o probe `play()`→`pause()` (~1,2 s)
      pode gerar um blip curto de áudio proposital. Com "Retomar
      música ao conectar Bluetooth" ligado em Configurações, a música
      deve retomar sozinha; ligado, observar se ela pausa sozinha
      1–2 s depois (bug em investigação — estados vão para
      `field-debug.log`, tag `AvrcpMedia`, agora com `a2dp=on/off`)
- [ ] **Crash ao abrir app da gaveta:** reproduzir abrindo apps pela
      gaveta → se o launcher "cair", verificar `field-debug.log` (tag
      `Crash` para exceções Java) e `files/logs/app.log` (log nativo
      do OM, rotativo) em `Android/data/app.carlauncher/files/`
- [ ] **Keep-alive (ADR 0010):** abrir outro app (ex.: gerenciador de
      arquivos) e voltar ao launcher → NÃO deve haver novo blip de
      áudio (processo preservado pelo `KeepAliveService`/FGS) e os
      controles do volante devem continuar funcionando. Conferir se
      aparece notificação discreta "Launcher ativo em segundo plano"
- [ ] **BT — primeiro boot após muito tempo desligado:** replicar o
      caso do launcher padrão (ligar o carro após horas/dias desligado,
      conectar BT, dar play no celular). Verificar se título/artista
      aparecem sem abrir o player BT da unidade; se não aparecerem,
      anotar se abrir o player uma vez resolve (igual ao launcher padrão)
      ou se nunca aparece — limitação do stack AVRCP da TS18
- [ ] **BT — troca de faixa automática:** com música tocando via BT,
      pular faixa no celular algumas vezes SEM abrir o player BT →
      card deve atualizar título/artista a cada troca sozinho
- [ ] Barra de progresso acompanha e não pula ao pausar/retomar
- [ ] Toque no card abre o player; toque na capa abre o app de origem
- [ ] Com 2 apps tocando, o card alterna para o que está tocando
- [ ] Sem permissão: card explicativo com botão de ativação aparece
- [ ] Sem nenhum app tocando: card "Nenhuma mídia tocando" (sem crash)
- [ ] Metadados nulos/capa gigante não causam crash nem OOM

#### Investigação da retomada fantasma (ADR 0010 — rodada A/B)

Objetivo: descobrir qual componente do sistema dispara o `PLAY`
espúrio ao apertar Home (inclusive já estando na Home) e testar se o
bind do `MediaBrowser` é a condição habilitante. Fundamento na emenda
2026-12-16 do ADR 0010.

**Preparação (uma vez, via adb com a unidade conectada):**

```sh
adb shell pm grant app.carlauncher android.permission.READ_LOGS
```

- [ ] Permissão concedida → no boot seguinte, `field-debug.log` deve
      mostrar `SystemLog` com `captura iniciada` e o censo `VendorCensus`
      (uma linha por pacote `com.tw.*`/`com.syu.*`/`com.dofun.*` — anotar
      quais existem na unidade). Sem o grant, o log mostra instrução de
      concessão e nenhuma captura acontece.

**Rodada A — modo atual (com bind):**

- [ ] Boot frio com celular BT conectado e música pausada → comportamento
      como antes (blips esperados nos bounces do boot).
- [ ] **Estando já na HOME**, apertar o botão Home físico 3 vezes com
      ~10 s de intervalo, música pausada no celular → anotar quantas
      vezes houve blip/play.
- [ ] Copiar da unidade ANTES de desligar (a captura faz append entre
      boots — não precisa copiar a cada reboot, mas a rotação é de 2 MB):
      `adb pull /sdcard/Android/data/app.carlauncher/files/system-evidence.log`
      `adb pull /sdcard/Android/data/app.carlauncher/files/system-evidence.prev.log`
      `adb pull /sdcard/Android/data/app.carlauncher/files/field-debug.log`
- [ ] **Não sanitizar nem editar os arquivos na unidade** — copiar
      crus; a sanitização (coordenadas etc.) acontece na máquina antes
      de qualquer commit.

**Rodada B — modo passivo (experimento):**

- [ ] Configurações → Mídia → ligar **"Modo passivo de mídia
      (experimento)"** → matar o app (`adb shell am force-stop
      app.carlauncher`) e reabrir — o modo só vale para processo novo;
      `field-debug.log` deve mostrar `modo passivo: bind AVRCP
      desativado`.
- [ ] Repetir exatamente os mesmos fluxos da rodada A.
- [ ] Resultado esperado/aceito: o card pode demorar a mostrar a faixa
      (ou só aparecer depois de abrir o player BT de fábrica uma vez) e
      o SWC pode não responder no início — isso é do experimento, não
      bug novo. **Anotar essas regressões separadamente do resultado
      principal.**
- [x] **RESULTADO (16/12, logs-test5): H2 REFUTADA — as retomadas
      continuaram identicas no modo passivo (uma injecao por Home, nas
      duas rodadas). A captura de sistema revelou o mecanismo: a firmware
      injeta um `KEYCODE_MEDIA_PLAY` sintetico no manuseio da propria
      tecla Home, 1-5 ms antes do resume da Activity, roteado a sessao
      AVRCP do celular. E incondicional — nenhuma configuracao de app
      pode evita-lo. Detalhes na emenda 2026-12-16 do ADR 0010.**
      Efeito colateral confirmado do modo passivo: metadados do card so
      apareceram apos abrir o player uma vez. O modo passivo permanece
      disponivel apenas como ferramenta de diagnostico.
- [x] Ao final, copiar os mesmos arquivos da rodada A e desligar o
      modo passivo (ou deixar ligado se o resultado for melhor — decidir
      com base nos logs). **(feito — modo passivo desligado)**

#### Validação do pause preventivo (pos logs-test5)

- [x] **RESULTADO (16/12, logs-test6):** sem regressao com musica
      tocando (Home nunca interferiu). Com musica pausada: parte dos
      retornos em silencio total, parte com blip residual mais curto —
      intermitencia explicada pela corrida de inicializacao do player
      do telefone (pause chega durante a inicializacao e e absorvido).
      Evoluido para rajada escalonada — ver proxima secao.

#### Validação da rajada de pause preventivo (pos logs-test6)

O guarda agora dispara pauses em 0/150/350 ms na largada da cauda: o
imediato ganha as inicializacoes rapidas do player, os companheiros
chegam depois da janela de inicializacao (onde o pause era absorvido
como no-op) sem depender da propagacao jittery do estado PLAYING.

- [x] **RESULTADO (16/12, logs-test7): 100% de kill no Home (a musica
      nunca continua tocando), mas blip curto audivel em 100% dos
      casos — o mais curto ate aqui e ainda perceptivel. E o piso
      estrutural da arquitetura de pause: o PLAY alcanca o telefone
      ~30 ms apos a injecao e renderiza audio antes de qualquer pause
      possivel. Blip zero exige impedir o PLAY de sair da unidade —
      motiva a sessao-escudo (secao propria ao fim). No boot/connect
      persistiram multiplos blips e um caso de musica tocando ~28 s sem
      pausar: evidencia de briga de controllers vendor diretos na
      sessao (com.tw.bt, RemoteMediaService/MediaSourceService do
      launcher de fabrica) + injecoes de tecla de boot em +5,7 s/+19 s
      pos-connect — fora do alcance do guarda, que so arma em
      interrupcoes do launcher. Detalhes na emenda 2026-12-16 do
      ADR 0010.**
- [ ] **🧑 Sem regressao do play legitimo:** com musica TOCANDO,
      apertar Home → a musica NAO pode pausar.
- [ ] **🧑 Play manual na janela:** pausar a musica, ir a outro app,
      dar play no celular e voltar a home em seguida → anotar se o play
      legitimo foi interrompido (ambiguidade conhecida e aceita — a
      rajada torna a interrupcao mais certeira dentro da janela, sem
      amplia-la).
- [ ] Conferir no `field-debug.log` as linhas `pause preventivo +0ms`,
      `+150ms` e `+350ms enviado` — tres por retorno com midia pausada
      (ou menos, com `rajada preventiva encerrada`, quando a defesa
      reativa consumir a protecao antes — esperado nos casos em que o
      play fantasma propaga rapido).

### Localização (Etapa 4)
> Por ora nenhuma tela consome os fixes (o velocímetro chega na Etapa 5).
> Validar por enquanto via `adb logcat | grep -i carlauncher` ou aguardando
> o dashboard. O fluxo de permissão já pode ser testado em Configurações.

- [ ] Configurações → Localização → "Permitir": diálogo do sistema aparece
      e o estado muda para "concedida" (em ROM com diálogo bugado:
      `adb shell pm grant app.carlauncher.debug android.permission.ACCESS_FINE_LOCATION`)
- [ ] Fonte "GPS do sistema": após conceder, fixes começam a fluir
      (logcat/`GpsStatus`: PermissionMissing → Acquiring → Ok)
- [ ] Fixes param por > 3 s (túnel/estacionamento): status vira `Stale`
- [ ] Precisão ruim (> ~30 m) é descartada sem quebrar o fluxo
- [ ] Fonte "Replay de GPX": "Escolher arquivo GPX" via SAF, selecionar um
      .gpx, ajustar velocidade 1x/2x/5x/10x — fixes no ritmo dos timestamps
- [ ] Fonte "Rota simulada": fixes fluem na geometria de demonstração
      (~36 km/h por padrão)
- [ ] Trocar de fonte nas configurações não derruba o app; voltar para
      "GPS do sistema" retoma o GPS normalmente
- [ ] Reiniciar o app: última posição conhecida persistida (base da câmera
      do mapa na Etapa 6+)

### Dashboard (Etapa 5)
- [ ] Card de clima permanece visível sem rede e mostra a previsão em cache
- [ ] Com rede no início do boot, clima atualiza; sem rede, cache permanece
- [ ] Uma atualização bem-sucedida encerra novas consultas nesse boot;
      falhas podem tentar novamente durante a janela de cinco minutos
- [ ] Ícone de GPS na barra de status (entre Bluetooth e volume):
      pin normal com GPS ligado, pin cortado com GPS desligado nas
      configurações do sistema; conferir também na gaveta de apps
- [ ] Relógio 24h e data corretos; atualiza a cada segundo
- [ ] Gravação de viagem: acima de ~5 km/h por alguns segundos o card
      mostra "Gravando viagem" e a distância acumulada
- [ ] Após ~5 min parado a viagem encerra; em Configurações → Viagens
      gravadas a viagem aparece com data/distância/pontos
- [ ] "Exportar GPX": arquivo abre no visualizador de GPX de referência
      e a distância bate com o odômetro dentro de ~3%
- [ ] Editor de cards (⚙ no fim da fileira): desligar/reordenar cards
      persiste após reiniciar o app
- [ ] Tela apagada/ligada: GPS e sensores param e retomam (bateria)
- [ ] Tema: manual claro/escuro aplica na hora; "Automático (sol)" troca
      claro↔escuro perto do nascer/pôr do sol reais
- [ ] Apagar a tela do carro (standby) e voltar: nada trava, cards voltam

### GPS / Mapa / Navegação

#### TomTom SDK (branch feat/tomtom-sdk)
- [x] **CRÍTICO 🧑:** mapa TomTom renderiza na TS18 (Android 10 / API 29,
      PowerVR GE8322, Vulkan 1.1.114, arm64) — validado em 2026-12-06;
      performance suficiente. O kill em emulador API 29 era limitação do
      gfxstream (sem Vulkan hardware em imagens ≤29), não do aparelho
- [ ] Mapa TomTom renderiza com `TomTomSdk` inicializado (log
      `TomTomInitializer: TomTomSdk inicializado`), sem internet
- [ ] Voz de instruções em pt-BR (validar Gate 0.7)

#### Mapa offline (Etapa 7)
- [ ] Botão de mapa na barra de status abre a tela de mapa; sem pacote
      instalado mostra aviso + atalho para "Mapas"
- [ ] Tela "Mapas": importa pasta via SAF (~10 GB — conferir espaço em
      `getExternalFilesDir`), mostra Importando→Verificando→"Instalado"
- [ ] Mapa renderiza Brasil do `brasil.pmtiles` sem rede (modo avião);
      zoom 3–17 liso, rótulos `name:pt` corretos
- [ ] Tema claro/escuro do mapa acompanha o tema do app (inclusive
      automático por sol)
- [ ] Puck segue o veículo liso (sem saltos) em movimento; câmera
      NORTH_UP/HEADING_UP alterna pelo botão; arrastar pausa o seguimento
      e retoma após ~8 s parado
- [ ] Toque longo marca ponto no mapa; toque simples limpa
- [ ] GPS real: velocidade/bússola coerentes; fonte replay GPX também
      move o puck suavemente
- [ ] `places.db` busca (Etapa 8+) usa a mesma ordenação do
      `verify_pack.py` (place/ → bm25 → importance)

#### Roteamento offline (Etapa 8)
- [ ] Engine Valhalla inicializa sem crash (~5–10 s na primeira vez) e
      `isReady()` confirma; logcat limpo
- [ ] Botão de rota no mapa abre `RoutePlanScreen`; sem pacote mostra
      `RoutePlanMissingPack` + atalho para "Mapas"
- [ ] Toque longo define origem/destino (ou GPS como origem); alternar
      alvo por toque
- [ ] Rota de teste BH→Contagem: tempo ≤ 3 s na unidade, até 3
      alternativas exibidas com tempo/distância/pedágio corretos
- [ ] Rotas douradas de validação: distância confere com referência
      ±5% e tempo ±15% em vias urbanas; sem rota/fora de cobertura mostra
      mensagem clara em vez de crash
- [ ] Chaves "Evitar pedágio"/"Evitar estrada de terra" em Configurações
      alteram as rotas; `hasToll` aparece no cartão quando há pedágio
- [ ] Memória: app + Valhalla estável em uso prolongado (mapear 10+ min,
      calcular várias rotas) — sem OOM nem crescimento contínuo
- [ ] "Iniciar navegação" grava a rota escolhida para a Etapa 10

#### Busca offline (Etapa 9)
- [ ] Ícone de busca na barra de status abre a tela; sem pacote mostra
      resultados vazios sem crash
- [ ] Golden queries: as 20 consultas de `golden_queries.json` aparecem
      entre os 3 primeiros (medir no aparelho)
- [ ] "av brasil", "avenida brasil" e "Av. Brasíl" produzem resultados
      equivalentes; "br 040" acha a rodovia
- [ ] Busca ≤ 300 ms no banco completo na unidade (medir com logcat)
- [ ] Endereço com número inexistente resolve para a rua com aviso
      "posição aproximada"
- [ ] Toque longo no mapa → botão "Buscar aqui" mostra o nome do lugar
      (reverse); "Ir" leva ao planejamento de rota com destino preenchido
- [ ] Favorito "Casa"/"Trabalho" salva e aparece no topo; recentes
      registram destinos usados; remoção funciona
- [ ] Acima de ~10 km/h o teclado bloqueia com aviso; modo passageiro
      mantém bloqueado mesmo parado e o contrário também

#### Navegação turn-by-turn (Etapa 10)
- [ ] "Iniciar navegação" no planejamento abre a tela de navegação;
      banner de manobra, ETA/hora de chegada, distância e limites
      aparecem; rota total + restante desenhadas no mapa
- [ ] Voz pt-BR fala as instruções na hora certa e **abaixa a música**
      (audio focus) restaurando depois; botão de mudo funciona;
      sem voz pt-BR instalada o app avisa no logcat
- [ ] Simulador (botão na barra inferior): navegação 1×–10× percorre
      a rota inteira com manobras e chegada; sem GPS real necessário
- [ ] Saída de rota: desviar da rota dispara "Recalculando rota…" e a
      navegação continua sem loop de recálculo
- [ ] Limite de velocidade aparece quando a rota tem anotação; excesso
      deixa a velocidade vermelha (opção em Configurações → Navegação,
      se exposta)
- [ ] Desligar/largar o carro e voltar: HOME oferece "Retomar
      navegação?" com o nome do destino; aceitar continua de onde parou,
      descartar apaga o snapshot
- [ ] Notificação de navegação persistente mantém o serviço vivo com o
      app em segundo plano (verificar que não é morto pela ROM)
- [ ] **Teste real (🧑):** três trajetos — urbano, rodovia e estrada
      de terra — com logcat salvo e revisão de manobras/voz/recálculo
- [ ] Variedade offline: nenhuma requisição de rede durante a
      navegação (variante `offline` não tem `INTERNET`)

#### Integracao dashboard + mapa (Etapa 11)
- [ ] Mini-mapa no dashboard mostra posicao/puck e rota ativa durante
      a navegacao; toque abre a navegacao (sessao ativa) ou o mapa
- [ ] Mini-mapa nao degrada a fluidez do dashboard nem vaza memoria
      apos 20 alternancias HOME ↔ mapa/navegacao
- [ ] Faixa de midia aparece sobre o mapa de navegacao com faixa atual
      e controles (anterior/play/pausa/proxima) funcionando
- [ ] Dashboard durante a navegacao mostra proxima manobra, tempo
      restante e limite de velocidade no mini-mapa
- [ ] Gestos do mini-mapa estao desativados (toque unico abre tela
      cheia; sem scroll/zoom acidental)

#### Robustez veicular (Etapa 12)
- [ ] Boot: desligar e ligar a unidade → HOME do Car Launcher aparece
      sem intervenção; logcat sem crash no `BootReceiver`
- [ ] Início automático: Configurações → "Início automático" → ligar,
      escolher app (ex.: player de música), atraso 5 s → após o boot o
      app escolhido abre sozinho; desligar a opção e repetir → não abre
- [ ] Tela apagada (standby do carro): GPS e sensores param; durante
      navegação ativa o GPS **continua** (rota não para) e o serviço
      foreground segue vivo
- [ ] Remover/corromper um arquivo do pacote de mapas e esperar a
      checagem (~1 min após abrir o app) → tela "Mapas" marca o pacote
      como corrompido
- [ ] Importação de mapas com pouco espaço livre → erro "espaço
      insuficiente" sem copiar pacote pela metade
- [ ] Forçar crash (`adb shell am crash` ou kill -9) → `filesDir/
      crash-log.txt` registra a exceção; 3 crashes em <60 s → modo de
      segurança; reiniciar limpa a janela
- [ ] ANR watchdog: app responde a toques durante uso pesado
      (navegação + mapa + mídia); stall >10 s apareceria no log
- [ ] GPS: entrar em túnel/estacionamento subterrâneo em movimento →
      puck/navegação projetam por até ~8 s sem saltos grandes; ao sair,
      o fix real retoma suavemente
- [ ] Volume da voz: slider em Configurações → Navegação ajusta o
      volume das instruções; ao encerrar a navegação o volume de mídia
      volta ao anterior
- [ ] **Teste de estresse (12.9, 🧑):** 50 ciclos de ligar/desligar a
      tela + abrir/fechar apps + navegação simulada 10 min — sem crash,
      sem vazamento de memória, logcat limpo

#### Personalização (Etapa 13)
- [ ] Cor de destaque: trocar paleta e cor livre → tema inteiro muda;
      textos continuam legíveis (contraste AA); "Padrão" restaura
- [ ] Papel de parede: escolher foto grande (~12 MP) → não trava nem
      consome muita memória; slider de escurecimento ajusta a leitura
- [ ] Pacote de ícones: instalar um pacote ADW e selecionar → ícones
      trocam; apps sem mapeamento mantêm o ícone original; "Ícones
      originais" restaura
- [ ] Fonte 85–130% e ícones P/M/G aplicam na grade sem quebrar o layout
- [ ] Unidades mph/milhas refletem nos cards (dashboard/viagens)
- [ ] Editor de cards: "Restaurar padrão" volta todos os cards ligados
      na ordem original
- [ ] Backup: exportar JSON, mudar tudo, importar → configurações
      voltam exatamente; arquivo abre em outro aparelho também

#### Dados offline (Etapa 6)
- [ ] `tools/data-pipeline/install_to_device.sh` copia o pacote para
      `/sdcard/Android/data/app.carlauncher/files/maps/brasil/` (~10 GB —
      verificar espaço livre antes)
- [ ] App confere `manifest.json` (SHA-256) sem divergências
- [ ] Rota de teste BH→Contagem via Valhalla offline funciona (o
      `verify_pack.py` não pôde testar — `valhalla_service` não é
      compilado na imagem do pipeline)

### Mapas Organic Maps (feat/organic-maps)

> Motor OM SDK 0.3.1 (dados v260714). Itens que só fazem sentido com a
> unidade real ou que não puderam ser validados no emulador.

#### Botão de apps (card Apps do dashboard)
- [ ] **🧑 CRÍTICO:** tocar no card "Apps" (metade direita do card
      Data/hora) → abre a tela inicial do launcher original da TS18.
      Na unidade o HOME original normalmente **é** a grade/lista de
      apps (launchers automotivos não têm workspace de celular); no
      emulador abriu o workspace do Nexus Launcher — a gaveta fica a
      um gesto. Se na TS18 o HOME for só workspace, registrar e
      reavaliar (não há intent público para abrir a gaveta de outro
      launcher)
- [ ] Após abrir o launcher original, apertar HOME → volta ao Car
      Launcher **com o mini-mapa renderizado** (regressão do contrato
      de surface — corrigido via claimant ids; validar também após
      ~1 min parado no outro launcher)
- [ ] Se a unidade não tiver outro launcher HOME, o toque não faz nada
      (verificar `adb logcat | grep "Nenhum outro launcher"`)

#### Gestos e orientação do mapa
- [ ] Pinça (dois dedos) dá zoom; **rotação com dois dedos não gira o
      mapa** (gesto bloqueado no container — o SDK OM não expõe toggle)
- [ ] Pan com um dedo, toque (place page) e duplo toque funcionam
      normal após o bloqueio de rotação
- [ ] Com GPS real em movimento: modo "seguir" mantém o mapa
      **heading-up** — o mapa gira conforme a direção do veículo
- [ ] Recentralizar (botão ⌖) volta ao FOLLOW_AND_ROTATE

#### Navegação e chegada
- [ ] Navegar até um destino real → ao chegar (raio de chegada do OM)
      a navegação encerra sozinha e aparece o aviso "Destino alcançado"
      sobre o mapa; qualquer toque dispensa
- [ ] Cancelar a navegação manualmente **não** mostra o aviso de
      chegada
- [ ] Após a chegada, o puck permanece no destino (não salta) — com
      GPS real não deve haver "teleporte"

#### Voz de navegação (TTS embarcado)
- [ ] Navegar com voz ligada → anúncios de manobra em pt-BR (voz
      Piper "faber") na hora certa, com nomes de rua quando o core os
      gera — **sem nenhuma configuração de TTS no sistema** (o TTS da
      ROM crasha; o motor é embarcado: sherpa-onnx + piper-phonemize)
- [ ] O TTS **abaixa a música** durante o anúncio e restaura depois
      (audio focus `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`)
- [ ] Botão de alto-falante na faixa de navegação alterna voz
      ligada/desligado; desligado não fala nada
- [ ] Se a síntese falhar (logcat `TTS embarcado`), a navegação
      continua só visual — sem crash
- [ ] Encerrar/cancelar a navegação no meio de um anúncio corta a
      fala imediatamente
- [ ] Anúncios consecutivos (ex.: "vira à esquerda" + "chegou") tocam
      em fila, sem sobrepor
- [ ] Volume da voz acompanha o volume do sistema (mesmo stream de
      navegação); se ficar baixo/alto, anotar para ajuste de gain

#### Dados de mapa e tema
- [ ] Tela de regiões mostra "Dados do mapa: 14/07/2026" (versão
      260714 do SDK 0.3.1)
- [ ] Se houver regiões `UPDATABLE`, o banner "N regiões com
      atualização" + "Atualizar tudo" funciona (download via Wi-Fi)
- [ ] Configurações → "Tema do mapa": Claro/Escuro forçam o estilo do
      mapa no mini-mapa e na tela cheia; Automático segue o tema do
      app (inclusive suncalc)

### Release e campo (Etapa 14)
- [ ] **14.1 🧑:** gerar keystore, configurar `keystore.properties`,
      guardar backup fora do PC; gerar APK assinado
- [ ] **14.2 🧑:** instalar o APK **release** (não debug) na unidade e
      confirmar paridade com o debug: mapa renderiza, rota calcula,
      navegação guia, mídia controla, busca responde
- [ ] **14.3 🤖→🧑:** Configurações → Sobre mostra versão, data do
      pacote de mapas e licenças
- [ ] **14.4 🧑:** `./tools/install.sh` roda de ponta a ponta
      (permissões, listener de notificação, HOME)
- [ ] **14.5 🤖:** `docs/manual-do-dono.md` cobre instalação, update,
      mapas, recuperação do launcher e logs
- [ ] **14.6 🧑:** duas semanas de uso diário — checklist da seção 9
      do spec; cada problema vira issue priorizada
- [ ] **14.7:** corrigir críticos → marcar `1.0.0`

### Otimização de startup (Sprint 4 — `task-startup-optimization-plan.md`)

> Antes de instalar: guardar o APK release **anterior** para comparação.
> Procedimento de medição: ver "Como reproduzir" em
> `docs/startup-baseline.md` (no release, `run-as` não funciona —
> usar `adb logcat -s StartupTimer:I` ou build debug para os JSONL).

#### Medição antes/depois
- [ ] Cold start medido na unidade (release): `app_onCreate_end`,
      `first_frame`, `home_ready`, `om_init_done` — anotar na tabela
      de `docs/startup-baseline.md`
- [ ] Transições medidas: HOME→mapa (`nav_map`→`map_ready`),
      HOME→apps (`nav_apps`→`apps_ready`), mapa→HOME
- [ ] Comparar com o APK anterior (mesmo procedimento, 3 corridas cada,
      mediana); registrar ganho % no baseline doc
- [ ] Se disponível: rodar `:baselineprofile:connectedDebugAndroidTest`
      na TS18 para gerar perfil arm64 nativo

#### Não-regressão (features tocadas indiretamente)
- [ ] Mapa OM mini (HOME) e tela cheia renderizam tiles e tema
- [ ] Navegação com voz TTS: anúncio toca, pausa/retoma música, corta
      ao encerrar — TTS continua pré-carregado (attach do mini-mapa)
- [ ] Gaveta de apps abre e lista apps; favoritos respondem
- [ ] Tema claro/escuro e cor de destaque: primeiro frame já abre no
      tema correto (sem flash branco/preto)
- [ ] Wallpaper e modo passageiro/safe funcionando
- [ ] Sem ANR/crash no cold start nem nas transições (logcat limpo)

### Estabilidade
- [ ] Sem crash no arranque (logcat limpo: `adb logcat | grep -i carlauncher`)

#### Baseline Profile
- [x] Gerar o perfil da variante online release com
      `./gradlew :app:generateOnlineReleaseBaselineProfile` em dispositivo
      conectado — executado em 15/12/2025 no emulador Tablet_9; perfis
      `baseline-prof.txt`/`startup-prof.txt` atualizados.

### Card de clima — campanha diária e previsões horárias (`task-weather-card-adjustments-plan.md`)

> Tudo que depende de GPS/rede real na TS18. Os testes automatizados usam
> fakes de relógio, GPS, conectividade e HTTP; nada disso comprova o
> comportamento físico.

#### Primeira atualização do dia (boot)
- [ ] Com internet validada e GPS fix, dar boot: em até ~10 min o card de
      clima deve mostrar temperatura/condição do timestep atual, nome da
      cidade mais próxima e fundo temático (dia/noite).
- [ ] Sem internet ou sem fix: o card mostra o último cache (ou "Sem dados
      de clima") e **não** consome a tentativa do dia — ligar a internet
      ainda dentro da janela de 10 min deve disparar a atualização.
- [ ] Dar boot de novo no mesmo dia: nenhuma nova chamada de rede deve
      ocorrer (verificar em logcat/mitm ou ausência de spinner no Settings).

#### Atualização manual (Configurações → Clima)
- [ ] Botão "Atualizar clima agora" dispara a campanha e o status mostra
      "Última atualização completa em …".
- [ ] Segundo clique no mesmo dia executa a campanha de novo (sem cota
      diaria desde 15/12/2025 — antes mostrava "já usada hoje").
- [ ] Sem GPS válido: mensagem de posição indisponível; sem internet
      validada: mensagem de conexão.

#### Cache local e reavaliação (sem rede)
- [ ] Em túnel/sem internet, dirigir >5 km ou cruzar para área de outra
      cidade do raio de 300 km: o card troca a localidade/previsão usando
      apenas o cache, sem chamadas de rede.
- [ ] Virada de hora e transição dia/noite (amanhecer/entardecer): o card
      atualiza temperatura/condição e o fundo sem nova consulta.
- [ ] Matar o app durante a campanha e reabrir: a campanha retoma só os
      pontos pendentes (status permanece "em andamento" até concluir).

#### Recuperação do launcher
- [ ] Forçar parada do processo no meio da campanha de clima e reabrir:
      launcher volta ao dashboard sem travar; campanha retoma ou marca
      parcial no dia seguinte.
- [ ] Alternar para outro app e voltar (onResume): card reavalia cache
      local sem iniciar rede.

### Mídia BT/AVRCP e papel de parede — bugs de campo (`task-media-wallpaper-field-bugs-plan.md`)

> Validar na TS18 (SPRD s9863a1h10, Android 10 / SDK 29). APK debug via
> `assembleOnlineDebug` + instalação manual. O FieldLog fica em
> `files/fieldlog/` do app — coletar após cada cenário.

#### Bug 1 — música pausada "voltando" sozinha
- [ ] Com música BT **pausada**, navegar entre páginas do launcher por
      vários minutos: a música **não** pode retomar sozinha (btAutoPlay
      desligado).
- [ ] Reconectar o BT do celular (desligar/largar fone BT e religa):
      probe de wake dispara uma vez (ver `wake` no FieldLog) e, com
      btAutoPlay desligado, a música **volta a ficar pausada** após o
      blip do probe — SWC/volante deve funcionar (troca de faixa).
- [ ] Com btAutoPlay **ligado**, reconectar BT: música pausada retoma
      (comportamento esperado) e não há probes repetidos.
- [ ] Matar o processo do app com música tocando e reabrir: o wake de
      PLAYING dispara uma vez e a música continua (sem dupla retomada).
- [ ] Seletor "Variante do probe de wake" (só em build debug): testar
      cada variante, anotar no FieldLog qual acorda o SWC com menor
      áudio audível (`wake`/`seekTo`/`state=`).
- [ ] Verificar no FieldLog se `ACL connect/disconnect` aparece —
      confirma se a ROM emite ACTION_ACL_* (gate de conexão genuína).

#### Bug 2 — picker de papel de parede vazio
- [ ] Abrir Configurações → Papel de parede → Escolher imagem com fotos
      em Download/DCIM/Pictures: a grade deve popular (via MediaStore
      após indexação ou fallback).
- [ ] Se a grade ficar vazia, aguardar ~15 s: estado "Indexando
      imagens…" e depois fotos ou botão "Escolher na galeria".
- [ ] Botão "Escolher na galeria": abre o seletor SAF da ROM e a imagem
      escolhida vira wallpaper.
- [ ] FieldLog `wallpaper`: anotar `state=`, `roots=[...]`,
      `filesStore=` para confirmar se o MediaScannerConnection
      indexou (`scanFile`/`callbacks=`).

### Rodada de campo 12/2025 — seekOnly, storage legado, clima e mapa

> APK `assembleOnlineDebug` mais recente. FieldLog em `files/fieldlog/`
> e log nativo OM em `files/logs/`.

- [ ] **Waker SEEK_ONLY (novo default):** boot com celular BT pareado e
      música pausada — SWC/volante deve funcionar **sem** a música
      iniciar (procurar `wake seekTo` no FieldLog). Sessão sem
      `ACTION_SEEK_TO` cai no play+pause fixo.
- [ ] **Wallpaper:** com `requestLegacyExternalStorage`, a grade do
      picker deve listar fotos de DCIM/Pictures/Download direto do
      filesystem (FieldLog `wallpaper`: `files>0`). Se a ROM ignorar a
      flag, comportamento anterior permanece (indexação → fallback).
- [ ] **Clima:** primeira campanha do dia ainda faz Overpass (raio
      150 km); as seguintes no mesmo centro (<20 km, <1 ano) **não**
      chamam Overpass — conferir no FieldLog/código que só saem
      requests `open-meteo`. Card deve popular **durante** a campanha
      (refresh a cada ~4 s), não só no fim.
- [ ] **Mapa:** render deve estar mais fluido com 3D/camadas
      vetoriais desligadas; conferir no `app.log` do OM se não há
      erros nas chamadas `nativeSet*` (procurar por exceções JNI).
- [ ] **Bussola do mapa:** com o mapa girado (heading follow ligado),
      a bussola deve aparecer abaixo dos botoes do canto superior
      direito — mini-mapa: abaixo de recentralizar+tela cheia; tela
      cheia: abaixo de recentralizar+regioes. Se ficar sobreposta ou
      muito baixa, ajustar OM_COMPASS_CENTER_GAP (32 dp assumido ~48 dp
      de widget).

### Rodada de campo - sessao proxy de SWC (experimental)

> Toggle "Controles do volante via sessao de midia (experimental)" em
> Configuracoes > Midia. Desligado por padrao. FieldLog tag `SwcProxy`.

- [ ] Ligar o toggle e conectar o celular BT com musica **pausada**:
      FieldLog deve mostrar `proxy session ativada`; se houver
      controller AVRCP, `focus handshake result=`.
- [ ] Volante SWC **sem** nenhum play previo: play/pause/prox/anterior
      devem aparecer no FieldLog como `swc key ... -> <pkg>` e a musica
      deve responder (play abre o som sozinho).
- [ ] PLAY_PAUSE com musica tocando deve pausar (estado real do remoto
      decide, nao o da sessao proxy).
- [ ] Card de midia continua mostrando a faixa do celular (a sessao
      proxy nao pode aparecer como fonte "CarLauncher" - filtro por
      packageName no registry).
- [ ] Desligar o toggle: SWC volta ao comportamento anterior (probe do
      waker); religar: sessao reativa sem restart.
- [ ] Sem celular conectado e toggle ligado: teclas nao podem quebrar
      radio/outros players (`swc ... ignorado: sem controller AVRCP`).

> Resultado (13/12): picker de papel de parede **validado** - as fotos
> de DCIM/Pictures/Download aparecem de cara na grade ao abrir
> "Escolher imagem" (scan legado + MediaStore ok).

> Resultado (13/12): bussola do mapa **validada** - aparece na posicao
> esperada (abaixo dos botoes do canto) quando ha rotacao do mapa.

> Resultado (14/12): clima **validado** - campaign AUTO ok=132 failed=0,
> open-meteo http=200 em batches, card de clima exibindo corretamente.
> PROBE VARIANTS: PLAY_PAUSE_INSTANT e PLAY_THEN_PAUSE_ON_PLAYING NAO
> acordaram o caminho SWC nesta ROM (so PLAY_THEN_PAUSE_FIXED/SEEK_ONLY
> via play() funcionam).
> BUG: card de midia fica dessincronizado apos pause - progresso e
> botao play/pause continuam como PLAYING por alguns segundos ate
> recuperar. Investigar.
> SUSPEITA: PermissionMissing pode ter aparecido no boot mesmo com
> permissao concedida - verificar se o fix tri-state cobriu todos os
> caminhos.

> Update (14/12): dessincronia do card - causa provavel: callbacks
> zumbis de MediaControllers duplicados da sessao AVRCP + callbacks de
> PlaybackState perdidos/atrasados pela ROM. Fix: semantica de
> substituicao no AvrcpMediaBrowser + poll de 2s no MediaRepository.
> Retestar: pause no celular deve refletir no card em <=2s. Se ainda
> dessincronizar, o FieldLog "MediaRepository: sessoes=..." mostra as
> sessoes e a selecionada.
> PermissionMissing: improvavel com permissao concedida (so aparece
> com leitura definitiva sem o listener); agora loga hasAccess/sessions
> no Timber se ocorrer.

> Update (14/12): variantes de probe e feat swcProxy REMOVIDAS do
> codigo. O probe agora e sempre play()+pause() fixo ~1,2s. Novo log
> "probe: play->PLAYING em Xms" no FieldLog mede a latencia ate o
> PLAYING - serve para estimar se os 1,2s podem ser reduzidos num
> proximo teste (a falha e silenciosa: SWC morre sem aviso).
> Configuracoes > Midia agora so tem o toggle btAutoPlay.

> Novo item (14/12): botao HOME deve SEMPRE voltar para a home do
> launcher. Antes, HOME -> pagina de apps -> abrir app externo ->
> botao home retornava para a pagina de apps (singleTask mantem a
> back stack do NavController). Fix: onNewIntent detecta intent
> ACTION_MAIN+CATEGORY_HOME e faz popBackStack para Routes.HOME.
> Validar: de qualquer pagina (apps, mapa, player, ajustes), abrir um
> app externo e apertar o botao home do carro -> deve cair na home.

### Rodada de campo 14/12 — GPS auto-curativo, BT consistente e probe silencioso

Contexto: pacote de correcoes da analise de midia/GPS/render (ver
emendas das ADRs 0009/0010). Instalar `assembleOnlineDebug` e capturar
`field-debug.log` ao final.

#### GPS da navegacao (prioridade maxima)

- [ ] Cenario base (regressao): puck/seta visivel no mapa, follow com
      rotacao funcionando, rota traca e navega com manobras.
- [ ] **Intermitencia de campo**: se a seta sumir ou a rota acusar
      "Aguardando sinal de GPS", observar se recupera SOZINHO em ~5 s
      (watchdog). No FieldLog, procurar `OmLoc: helper morto:` seguido
      de `watchdog: helper ressuscitado`. Antes do fix a morte era
      permanente — recuperacao espontanea confirma o watchdog.
- [ ] Boot com mapa aberto na home: GPS da navegacao sobe mesmo se o
      servico de localizacao da ROM ligar depois do launcher (corrida
      de boot — o SDK nunca inscrevia providers que habilitam depois
      do start).
- [ ] Barra de status vs navegacao: nao devem mais divergir (barra ok
      + nav sem sinal). Se divergir, capturar log.

#### Mapa nao renderiza no boot

- [ ] Boot com regiao baixada: o mapa deve renderizar sempre. No
      FieldLog: `OmMap: aguardando storage` (se houve espera),
      `storage visivel apos Xms`, `engine ready: mwm visiveis=N`
      (N deve ser > 0) e `surface created: <host>`.
- [ ] Se o mapa NAO renderizar: o log distingue a causa — sem
      `surface created` e o contrato de surface; `mwm visiveis=0` e
      o scan de storage; os dois presentes e ainda assim sem render
      indica terceira causa (novo ciclo de investigacao).

#### Midia BT — conexao e metadados

- [ ] Ciclo de conexao: desligar BT do celular por 30 s, religar —
      o card deve sincronizar metadados SEM abrir o player de fabrica.
      No FieldLog: `ACL connect`, `reconnect`, `controller attach #N
      fresh=true` (o #N DEVE mudar entre reconexoes — mesma identidade
      indica token morto, causa do "Not provided").
- [ ] Episodio "Not provided": se acontecer, o log `metadata: titulo=`
      + `state=` mostram se havia sessao viva sem faixa (player morto
      no celular — o probe de NONE deve reavivar) ou token velho.
- [ ] PermissionMissing: nao deve mais aparecer no boot com a permissao
      concedida. Se aparecer, o log `listener AUSENTE no settings: [...]`
      mostra a string crua do settings no instante da negativa.

#### Probe silencioso — experimento ENCERRADO (mute removido)

Resultado de campo 14/12: REFUTADO. Com volume zero durante todo o
probe, o blip continuou audivel — o audio BT da TS18 nao passa pelo
mixer do Android (a2dp nunca aparece em getDevices). O mute foi
removido: o blip curto (~400 ms) no boot e comportamento ESPERADO,
preco do vinculo do SWC.

- [ ] Boot com musica pausada: blip curto audivel e normal. O que NAO
      pode acontecer: musica continuar tocando depois do probe (o
      pause final tem que valer) nem volume do sistema zerado/preso.
- [ ] SWC: continua vinculando normalmente apos o probe.
- [ ] Latencia: coletar `probe: play->PLAYING em Xms` para avaliar
      reducao futura dos 1,2 s.

#### Probe de NONE (player morto no celular)

- [ ] Com o app de musica do celular morto (fechado/swipe), conectar
      BT: o play() do probe de NONE pode reavivar o player. Observar
      se a musica aparece no card sem intervencao. No log:
      `wake play(): probe (NONE)`.
- [ ] Sem celular conectado: nao pode haver probe de NONE (gate ACL)
      — procurar ausencia de `probe (NONE)` no log.

#### Regressao dessincronia do card

- [ ] Pause no celular deve refletir no card em <= 2 s (poll). O card
      NAO deve mais recompor sem mudanca real — progresso congelado
      quando pausado, avancando quando tocando, seek refletindo.

### Rodada de campo — energia, recomposicao e boot (auditoria estatica)

Correcoes da auditoria de performance/energia. Validar na TS18:

#### GPS volta ao ligar a tela (bug: morria no primeiro screen-off)

- [ ] Com a HOME visivel e GPS ativo (satelites na barra/OM), apagar a
      tela sem navegacao; ligar de volta: os satelites/fix devem voltar
      sozinhos. Antes: ficavam mortos ate reiniciar o app ou iniciar
      navegacao — conferir tambem clima/trips atualizando apos o ciclo.
- [ ] Apagar a tela DENTRO de outro app (GPS nunca rodou): ligar de
      volta — o GPS NAO deve ligar sem consumidor (sem icone de fix
      na barra). Confirma o gate `producing` do receiver.
- [ ] Apagar a tela durante navegacao ativa: a navegacao e os anuncios
      continuam (GPS nunca para em rota).

#### Tela de regioes sem lease permanente de GPS

- [ ] Abrir Mapas offline (regioes), voltar para a HOME e aguardar ~1 min:
      o GPS do OM deve desligar (sem outra tela consumindo). Antes ficava
      ligado para sempre apos a primeira visita — observar consumo/
      aquecimento da unidade em uso prolongado.
- [ ] Dentro da tela de regioes: a secao de proximidade/ordenacao
      continua funcionando enquanto a tela esta aberta.

#### Botao play/pause consistente com o icone

- [ ] Alternar play/pause varias vezes seguidas pelo card e pelo SWC:
      a acao deve sempre corresponder ao icone exibido (nunca pausar
      quando o icone mostra pause-recente-invertido). Antes a decisao
      lia o controller por binder e podia inverter a direcao.

#### TTS pre-aquecido na rota (lazy)

- [ ] Planejar uma rota e iniciar navegacao: o primeiro anuncio de voz
      deve sair normalmente (o modelo sobe durante o planejamento). Se
      o primeiro anuncio atrasar ou se perder, registrar — sinal de
      que o warm-up nao teve tempo suficiente.
- [ ] Boot SEM navegacao: o launcher nao deve carregar o modelo TTS
      (memoria). No logcat/FieldLog, `engine READY` so deve aparecer
      apos o primeiro planejamento de rota — nunca no boot puro.

#### Recomposicao da HOME (performance perceptivel)

- [ ] HOME parada (sem dirigir): a interface deve estar estatica —
      relogio muda so na virada do minuto. Nao ha teste visual direto;
      observar fluidez geral e temperatura/consumo em uso longo.
- [ ] Dirigindo: o mini-mapa acompanha normalmente (posicao 1 Hz) e o
      clima/relogio nao piscam nem resetam scroll/estado.

#### Medicao: init do OM vs primeiro frame — MEDIDO 14/12

Resultado (startup_metrics.jsonl da TS18): bloco loadlib+init na main
de ~2,7 s contiguos logo apos o primeiro frame (loadlib 844 ms + init
1.895 ms); home_ready so 94 ms depois do fim do bloco — o init era o
gargalo dominante do boot (8,7 s). DECISAO: init movido para thread
dedicada om-init (ADR 0014) — validar na rodada "init OM fora da main".

#### Poll de midia ocioso (backoff)

- [ ] Sem celular conectado por > 1 min: nenhum comportamento visivel
      muda; ao conectar o BT, a sessao AVRCP aparece no card normalmente
      (eventos imediatos, sem depender do poll).

### Rodada de campo — splash so no boot e painel de lugar na navegacao

Contexto: duas correcoes de campo da rodada anterior. (1) O splash de
boot agora existe SOMENTE no cold start: o manifesto carrega o tema de
splash e a MainActivity troca para o tema normal (fundo preto) antes
de qualquer frame — recriacoes de janela e navegacao entre telas nao
podem mais exibir a logo. Depois do primeiro frame, o fundo preto em
transicoes e aceitavel/inevitavel. (2) Painel "Lugar" na navegacao: o
core OM ativa o place page por eventos PROGRAMATICOS alem do toque, e
fechar o painel durante certos estados de rota derrubava a navegacao.
Correcoes validadas no emulador (evidencias no fieldlog do emulador):

- painel so abre com toque fisico recente no mapa (janela de 1,5 s —
  busca/favoritos nao passam pelo painel, vao direto ao planejamento);
- desvio de rota com recalculo (simulado por geo fix): navegacao
  recalculada SEM painel espurio;
- fechar o painel com navegacao ativa NAO cancela a rota
  (o deactivate nativo so acontece com rota Idle/Failed);
- bonus: tocar na area vazia do painel nao atravessa mais para o mapa
  (antes mudava a selecao por acidente).

#### Splash restrito ao boot

- [ ] A logo da marca aparece APENAS no boot (cold start) ate a home
      renderizar. Navegar entre telas/abas durante o uso NUNCA pode
      mostrar a logo de novo — fundo preto breve e aceitavel.
- [ ] Trocar de pagina na home, abrir/fechar o mapa tela cheia e os
      ajustes repetidamente: nenhum flash da logo.

#### Painel de lugar na navegacao (bug de campo)

- [ ] Navegacao ativa + desvio proposital da rota (entrar numa rua
      fora): o recalculo NAO pode abrir o painel "Lugar" sozinho.
      Se abrir, coletar field-debug.log — a linha
      `ativacao ignorada`/`ativacao aceita` com `touchAge` discrimina
      se o toque foi real ou fantasma.
- [ ] Com navegacao ativa, tocar numa rua de proposito: o painel
      abre (toque real continua funcionando). Fechar pelo X: a rota
      CONTINUA — instrucoes e voz seguem normalmente.
- [ ] Fechar o painel em qualquer estado de rota (planejada,
      construindo, navegando): nunca cancela nada.
- [ ] Ao fechar o painel, a marcacao de selecao no mapa (circulo no
      ponto tocado) SOME junto — inclusive com navegacao ativa (usa o
      caminho nativo de desativar so o circulo, o mesmo que o proprio
      core usa ao voltar para FollowAndRotate no meio da navegacao).
- [ ] Toque no corpo do painel (fora dos botoes): nao faz nada — nao
      muda a selecao no mapa.

### Rodada de campo — retomada de rota, skip sem som e probe sem mute

Contexto: correcao do dialogo de retomada espurio, diagnostico do skip
sem som e mute do probe removido. O init do OM fora da main foi tentado
e REVERTIDO antes desta build — crash JNI fatal estrutural no
emulador (ADR 0014): a ponte JNI do SDK captura afinidade de thread no
init alem do storage; nao ha workaround externo. O boot desta build e
igual ao da rodada anterior (freeze de ~2,7 s permanece, estrutural do
SDK 0.3.1). Instalar `assembleOnlineRelease` (secao permanente acima —
release e o build de campo agora; na primeira vez, copiar os mapas do
app debug conforme o comando la). Apagar `startup_metrics.jsonl` antes
do primeiro boot e coletar os logs ao final. Splash de boot novo: o
preto de ~5s vira a tela da marca — observar a transicao para a home.
Comparar o boot com a rodada anterior: a janela preta
(activity->first_frame) deve cair MUITO — de ~5s para a casa de 1-2s
ou menos; o freeze do OM continua (estrutural, ADR 0014) mas dentro
de um boot total menor.

#### Boot — regressao apenas (sem freeze novo, sem melhora)

- [ ] **Boot igual ao anterior**: a HOME fica utilizavel em ~8-9 s com
      o congelamento de ~3 s logo apos o primeiro frame — e o custo
      estrutural do SDK (ADR 0014), nao uma regressao. Alarme apenas
      se PIOR que isso ou se o freeze sumir E o mapa nao abrir.
- [ ] `startup_metrics.jsonl`: `om_main_block_start`/
      `om_loadlib_done`/`om_main_block_end` continuam medindo o bloco
      na main — servem de baseline para comparar com a rodada 14/12.
- [ ] **Regressao funcional do mapa**: mini-mapa renderiza, tela cheia
      abre, pan/zoom, busca, rota, navegacao com voz, tela de regioes
      (lista, navegar na arvore, iniciar/cancelar download).

#### Dialogo de retomada de rota (bug do teste anterior)

- [ ] Iniciar uma rota nova: o dialogo "retomar rota?" NAO pode mais
      aparecer logo em seguida (antes ele aparecia porque o save da
      propria rota nova reemitia no observador continuo).
- [ ] Confirmar retomada na home com mini-mapa: a navegacao retoma NO
      CONTEXTO ATUAL (mini-mapa mostra a navegacao) — sem pular para o
      mapa tela cheia. Na tela cheia, idem.
- [ ] Regressao do caso legitimo: matar o launcher no meio de uma rota
      ativa e reabrir — o dialogo de retomada DEVE aparecer (uma vez).

#### Skip backward sem som (diagnostico — episodio sem correcao)

O episodio do teste anterior nao tem correcao porque a causa ainda nao
foi discriminada: a barra de progresso do card interpola localmente,
entao ela andar nao prova que o celular tocava. Novo log `pos: raw=
updAge= speed= buf=` amostrado a cada 5 s enquanto toca.

- [ ] Reproduzir o episodio (avancar/retroceder faixas em sequencia)
      e coletar o field-debug.log. Leitura do diagnostico:
      `updAge` renovando (baixo) durante o silencio = celular tocando
      de verdade — falha no caminho BT->MCU da TS18, fora do alcance;
      `updAge` crescendo (segundos) = stream morto no celular apesar
      do estado PLAYING — falha no player/celular.
- [ ] Se o episodio nao se repetir: as amostras de playback saudavel
      ja valem como baseline do padrao AVRCP da unidade.

#### Probe de boot sem mute

- [ ] O blip curto no boot e esperado (ver secao encerrada acima) —
      o que mudou: nao existe mais risco de volume zerado/preso.
      Conferir volume inalterado ao longo de toda a rodada.


### Rodada de campo — glifo de clima coerente com a noite

Contexto: observacao de campo — depois do por do sol o glifo a esquerda
da temperatura mostrava um sol escondido atras da nuvem. Causa raiz
dupla, ambas corrigidas:

1. O dia/noite do card vinha EXCLUSIVAMENTE do sunrise/sunset da
   previsao — que e da cidade da previsao (pode estar longe) e some
   quando a previsao falta ou expira; nesses casos o fallback era
   sempre DIURNO. Agora a fonte primaria e o calculo solar offline
   (SunCalc, o mesmo do tema claro/escuro do app) na posicao real —
   sunrise/sunset da previsao vira so reserva.
2. Dois glifos nao tinham variante noturna: parcialmente nublado a
   noite vira lua (🌙) e garoa a noite vira nuvem de chuva neutra (🌧)
   — o glifo diurno de garoa (🌦) carrega sol.

Validado no emulador a 1h30 da manha: fundo do card noturno e glifo de
garoa sem sol. Confirmacao em campo:

- [ ] Apos o por do sol, o card de clima mostra fundo noturno E glifo
      sem sol em todas as condicoes: ceu limpo = lua, parcialmente
      nublado = lua, garoa/chuva = nuvem com chuva, nublado = nuvem.
- [ ] Durante o dia, regressao: ceu limpo = sol, parcialmente nublado =
      sol atras de nuvem, garoa = sol atras de nuvem com chuva.
- [ ] Na transicao do entardecer, o card e o tema do app escurecem
      juntos (mesma fonte SunCalc) — nenhum dos dois adiantado/atrasado
      de forma perceptivel em relacao ao outro.

### Rodada de campo — revisao das chamadas de clima (Overpass/Open-Meteo)

Contexto: revisao pedida da logica de APIs de clima, com correcoes de
bugs encontrados por inspecao estatica (detalhes no commit). Em campo
interessa observar:

- [ ] Campanha automatica roda no boot MESMO COM A UNIDADE LIGADA HA
      HORAS (sem cold boot): antes a janela era medida do uptime do
      aparelho e, passados 10 minutos de boot, nenhuma campanha
      automatica executava — o clima so atualizava em cold boot ou por
      retomada. Reiniciar/forcar parada do launcher com a unidade ligada
      ha muito tempo e conferir que o clima atualiza.
- [ ] Cache nao cresce sem limite: depois de semanas de uso (viagens a
      outras regioes), as previsoes de localidades fora do indice atual
      sao removidas ao fim de cada campanha — atencao: so as fora do
      raio de 150 km da regiao atual; as vizinhas dentro do raio sao
      preservadas de proposito (a politica do card e reusar previsao
      antiga de localidade conhecida). Sintoma visivel: sem
      travamentos/engasgos no card durante a campanha — o I/O de
      escrita caiu de centenas de MB (127 commits de um XML de ~2 MB,
      medido) para poucos MB por campanha.
- [ ] Clima com 7 dias de grade (antes 3): ficar varios dias sem ligar a
      unidade/sem rede e o card continuar mostrando previsao valida no
      retorno, sem precisar de campanha manual.
- [ ] Previsao fora da grade some do card: se a unidade ficar mais de 7
      dias sem atualizar, o card NAO mostra mais temperatura/condicao
      velhas como se fossem atuais (fica sem dado ate a proxima
      atualizacao) — nome da cidade e dia/noite continuam.
- [ ] "Atualizar clima agora" quantas vezes quiser no mesmo dia — cada
      clique executa a campanha completa (status volta a "em andamento").
- [ ] Regressao normal: com rede e GPS no boot, o card atualiza sozinho
      e uma segunda inicializacao no mesmo dia nao refaz chamadas.

### Rodada de campo 15/12 — resultado `logs-test2` e correções de ciclo de vida

> Artefatos em `docs/specs/logs-test2/` (`app.log`, `crash-log.txt`,
> `field-debug.log`, `startup_metrics.jsonl`). Estes resultados descrevem a
> build anterior; as correções abaixo ainda precisam de nova rodada na TS18.

Resultados positivos observados:

- Clima: campanha AUTO concluiu `ok=132 failed=0` e a MANUAL também
  concluiu `ok=132 failed=0`, reutilizando a descoberta Overpass
  (`reuseDiscovery=true`) e fazendo só os lotes Open-Meteo.
- Painel de lugar: toques reais abriram o painel (`touchAge` ~280 ms);
  fechar o painel com navegação ativa não cancelou a rota.
- Voz: o teste de voz sintetizou em pt-BR (`engine READY` e amostras
  geradas).

Falhas confirmadas e corrigidas no código:

1. **Crash real do launcher às 18:18:19:** `LauncherApps.unregisterCallback`
   foi chamado sem registro vigente (`IllegalStateException: Not registered`)
   durante a limpeza de um ViewModel. Há consumidores sobrepostos do mesmo
   callback singleton (HOME/gaveta e recriações da HOME). O callback agora é
   compartilhado por leases com contagem de referência; o release é
   idempotente e exceções de register/unregister são registradas sem derrubar
   o processo.
2. **HOME recriada sem necessidade:** quando o launcher já estava na HOME e
   o usuário voltava de um app externo pelo botão Home, o destino era
   destruído e recriado. As métricas mostram vários `home_ready` seguidos sem
   novo processo — inclusive dois em menos de 2 s imediatamente antes do
   crash. Isso reiniciava mini-mapa, ViewModels e campanha de clima.
   Agora o pedido de Home é no-op quando a HOME já é o destino atual.
3. **Duas linhas `campaign AUTO inicio`:** houve só uma sequência efetiva de
   rede, mas a retomada concorrente podia esperar a primeira campanha terminar
   e depois reexecutar todos os lotes com um checkpoint novo. A campanha
   automática agora é abandonada se, ao entrar na seção crítica, o dia já
   estiver `COMPLETE`/`PARTIAL`; o log mostra
   `campaign AUTO ignorada: dia ja finalizado` em vez de repetir chamadas.

Validação parcial em emulador (Tablet_9, API 29, não substitui a TS18):

- Três ciclos de abrir Configurações do sistema e voltar por `KEYCODE_HOME`:
  depois da criação esperada da task HOME na primeira tecla, os retornos
  seguintes não geraram novos `activity_onCreate`/`home_ready`.
- Com a gaveta de apps aberta, instalar e desinstalar um APK de teste manteve
  o processo do launcher vivo (mesmo PID), a gaveta aberta e o crash-log vazio.
- `./gradlew build` final passou no host, incluindo lint, detekt, ktlint,
  testes JVM e `verifyNoTelemetry`; os 2 testes de Baseline Profile também
  rodaram no emulador.

Validação necessária na próxima rodada:

- [ ] Estando já na HOME do launcher, abrir um app externo e voltar pelo
      botão Home várias vezes: a HOME não deve piscar/reiniciar o mini-mapa e,
      sem morte de processo/Activity, `startup_metrics.jsonl` não deve ganhar
      um `home_ready` novo a cada retorno.
- [ ] Abrir a gaveta, abrir um app externo, voltar pelo botão Home e repetir
      o ciclo; instalar/desinstalar um app em seguida: a grade deve atualizar
      e o processo não pode morrer. Conferir `crash-log.txt`/tag `Crash`.
- [ ] Na primeira campanha do dia, o FieldLog deve ter uma única sequência
      efetiva de lotes Open-Meteo. Se uma retomada concorrente chegar depois
      da conclusão, pode aparecer `campaign AUTO ignorada`, mas não podem
      aparecer batches extras para a mesma campanha.
- [ ] Regressão de navegação: de apps/mapa/player/ajustes, abrir app externo
      e apertar Home deve continuar voltando para a HOME do launcher.
- [ ] Regressão de splash: a logo continua restrita ao cold start; voltar de
      apps externos não pode exibir splash nem recriar a HOME visivelmente.
- [ ] **Mídia pausada ao voltar pelo botão Home:** com `btAutoPlay`
      desligado e uma faixa pausada, abrir gaveta de apps, Configurações
      e um app externo, voltando pelo botão Home em cada caso e repetindo
      o fluxo pelo menos três vezes. A música não pode continuar tocando.
      Um blip curto ainda é aceitável quando a firmware tenta retomar por
      conta própria, mas o `field-debug.log` deve mostrar `HomeLife` com
      `activity pause`/`activity resume` seguidos de
      `MediaGuard: guard HOME_RETURN: pausa registrada`, `janela`,
      `resume externo` e `guard pause enviado`.
- [ ] **Voltar pela navegação interna:** repetir os mesmos fluxos usando
      o botão de voltar na tela. Isso não deve gerar retomada nem blip;
      também não deve aparecer um par `HomeLife activity pause/resume`
      correspondente, porque a Activity do launcher permanece em primeiro
      plano.
- [ ] **Mídia pausada no teste de voz:** com a mesma faixa pausada, iniciar
      uma rota e usar clique longo no botão de voz para reproduzir o teste.
      Ao fim da fala a música não pode continuar tocando; procurar
      `guard NAVIGATION_GUIDANCE` no FieldLog. Repetir com a música já
      tocando antes do teste: ela deve continuar tocando depois da fala
      (a proteção só vale para mídia que estava pausada).
- [ ] **Play legítimo:** ainda com a proteção em uso, sair da HOME, dar play
      pelo celular/volante, aguardar 2–3 s e só então voltar. Como a mídia
      já estará tocando bem antes do fim da interrupção, a proteção não deve
      pausar essa reprodução. Dar play pela UI do launcher também deve
      cancelar o guarda.
- [ ] **Sem probes repetidos:** depois do blip único de boot, navegar entre
      HOME/apps/apps externos por alguns minutos e procurar no FieldLog por
      novos `wake play(): probe` sem uma desconexão Bluetooth real. Não deve
      haver sequência `ERROR -> NONE -> PAUSED` rearmando probe. Se houver
      blips adicionais no boot, verificar se cada um segue um bounce
      `HomeLife activity pause/resume` e é revertido pelo `MediaGuard` —
      isso indica retomada externa da firmware, não probe do launcher.

## Sessão-escudo (permanente desde 18/12 — antes, toggle em Configurações → Mídia)

> **Nota (18/12):** a hipótese foi confirmada nas rodadas logs-test8/10/11
> e a escudo virou comportamento permanente do sistema — a toggle deixou
> de existir junto com o modo passivo (ADR 0010, emenda 2026-12-18b).
> Tudo que se segue diz "ligar o toggle" por registro histórico; nas
> builds atuais a escudo simplesmente está sempre ativa.

Rodada dedicada a validar a hipótese central do ADR 0010 — se a
titularidade de media button session é vencível sem privilégio. Ligado
o toggle, o app cria a sessão "CarLauncherShield" e mantém reprodução
silenciosa contínua; as teclas interceptadas aparecem no
`field-debug.log` como `MediaShield: tecla recebida: ... -> DISCARD/PROXY`.

- [x] **RESULTADO (16/12, logs-test8): HIPÓTESE CENTRAL CONFIRMADA.**
      Blip zero no Home em todos os cenarios testados (Home na home,
      gaveta de apps, outros apps — retorno por botao): 28 pares
      DOWN/UP do fantasma descartados na escudo, silencio total. O
      titularidade e vencivel sem privilegio.
- [x] **Teclas do volante fingerprintadas e preservadas:** chegam pela
      sessao com `eventTime==downTime` reais, `deviceId=-1`,
      `source=0x101` — claramente distinguiveis do fantasma — e o proxy
      verbatim entregou todas ao AVRCP (play/pause, proxima). Controle
      do volante pleno com a escudo ativa.
- [x] **Sem audio fantasma da escudo:** nenhum som, estatica ou pop
      atribuivel a reproducao silenciosa em nenhum cenario.
- [x] **Boot muito mais limpo, com ressalvas:** as injecoes tardias de
      boot (~+16 s pos-connect) cairam na escudo e morreram. O blip
      play->pause unico observado no boot foi atribuido ao proprio
      wake probe (PLAYING de ~600 ms com `probeSent=true` — mecanismo
      nosso, nao vendor). Porem dois efeitos novos emergiram, ambos da
      convivencia guarda+escudo — ver ADR 0010 emenda 2026-12-16b:
      (1) o guarda matou um play legitimo do volante por falso positivo
      (janela HOME_RETURN armada por piscada vendor da home activity
      durante o boot); (2) um PLAY espurio sem nenhuma tecla na escudo
      apos o TTS de navegacao — evidencia ao vivo do canal de
      controller direto, contido pela defesa reativa em ~300 ms.
- [ ] **Sem regressão de chamadas:** receber/fazer uma chamada e
      confirmar áudio e microfone normais. **(nao exercitado na
      rodada — manter na proxima)**
- [x] **Card de mídia íntegro:** metadados e transporte corretos o
      tempo todo; nenhuma dessincronia observada; a escudo nao aparece
      como fonte de midia.

#### Convivência guarda+escudo (pos logs-test8)

O guarda foi re-planejado sobre o sinal de legitimidade da escudo
(ADR 0010 emenda 2026-12-16c): rajada preventiva suprimida com a
escudo ativa; defesa reativa poupa PLAYING dentro de 3 s de tecla
real proxied. No `field-debug.log` as marcas novas sao
`rajada suprimida (escudo ativa cobre injecoes)` e
`play legitimado por tecla real recente; protecao ... encerrada`.

- [ ] **🧑 Play do volante sobrevive à janela (o teste decisivo):**
      música pausada; voltar ao Home pelo botão e IMEDIATAMENTE
      apertar play no volante — repetir algumas vezes variando a
      pressa. O play NUNCA pode ser pausado. É a reprodução direta
      do falso positivo da rodada anterior.
- [ ] **🧑 Play do volante no boot:** repetir o cenário original do
      incidente — play pelo volante alguns segundos após o boot,
      dentro da janela de piscadas vendor. A música deve tocar e
      permanecer.
- [ ] **🧑 Home continua silencioso:** mesma bateria da rodada
      anterior — nenhum blip em nenhum retorno.
- [ ] **🧑 TTS de navegação:** repetir o toque longo de teste de voz
      com música pausada. Se o blip de controller direto se repetir,
      ele deve ser revertido rapidamente (defesa reativa) — anotar a
      duração percebida. Se NÃO houver blip algum, a briga vendor
      aquietou-se de vez — registrar.
- [ ] **🧑 Pausa pelo volante não legitima nada:** pausar a música
      pelo volante e em seguida voltar ao Home — o silêncio deve
      permanecer (PAUSE não gera legitimidade).
- [ ] **🧑 Chamadas telefônicas** (pendente da rodada anterior):
      receber/fazer uma chamada — áudio, microfone e retorno da
      música ao fim.
- [ ] Conferir no `field-debug.log`: nenhuma linha
      `pause preventivo` nas janelas (rajada suprimida); as linhas
      `play legitimado` nos plays do volante dentro de janelas;
      `guard pause enviado` somente para PLAYING sem tecla previa
      (canal direto).


## Rodada logs-test9 — a armadilha da reinstalação (2026-12-17)

Relato inicial de "regressão gigantesca" que a análise desmontou: o app
foi **desinstalado antes da instalação do APK novo**, o que apagou as
preferências — o toggle da escudo (off por padrão) nunca foi religado.
**Zero linhas `MediaShield` na rodada inteira**; tudo rodou em modo
legado pré-escudo e reproduziu o piso já conhecido (blips de Home
idênticos ao logs-test7, rajada presente, defesa reativa ~500-800 ms).

Achados independentes da configuração:

- **Morte do volante na 1ª sessão é upstream do Android:** zero teclas
  PLAY_PAUSE chegaram ao `MediaSessionService` antes do reboot (a
  captura de sistema cobre todos os despachos). O afogamento é na
  camada vendor/nativa — nem reconexão BT resolve; só reboot.
- **Wake probe caótico no pós-instalação:** probe em STOPPED propagou
  com ~34 s de atraso vendor e a máquina do waker reagiu ao PLAYING
  tardio com mais plays — o player ficou ~4,5 min em PLAYING fantasma.
  Candidato a revisão/simplificação.
- **Notificação do celular retomou música pausada:** o som de
  notificação toca pelo A2DP sem passar pelo foco local — evidência de
  que o gatilho vendor é **transição de atividade de áudio**, não o
  ciclo de foco. Classe de gatilho insuprimível (é phone-side).
- **TTS ponto-a-ponto nunca é gerado:** engine funciona (sintetizou
  "Recalculando rota" 4x) e a rota tem instruções, mas nenhum anúncio
  de curva foi emitido — problema no pipeline de guidance do núcleo
  Organic Maps, não no speaker nem na mídia. Bug separado, em aberto.
- **Bug do painel de navegação:** ao sair da rota, o painel de lugar
  abre, o painel de navegação some, e fechar o painel de lugar encerra
  a rota ativa. Bug separado, em aberto.

## Rodada logs-test10 — escudo ativa: validação ampla (2026-12-17)

Com o toggle religado. Resumo do relato: notificação, TTS e navegação
essencialmente silenciosos; primeiro-evento-de-áudio de cada "estado
fresco" ainda produz um blip curto único.

Evidência dos logs:

- **Roteamento confirmado pelo próprio sistema:** logcat mostra
  `Sending KeyEvent ... to app.carlauncher/CarLauncherShield` — a
  escudo é a media button session. 42 teclas PLAY fantasma descartadas;
  60 PLAY_PAUSE reais (volante) proxied; **zero falhas de proxy**.
- **Notificação com música pausada — silêncio total:** o PLAYING de
  ~6,5 s (o próprio som da notificação refletido no estado AVRCP) veio
  e foi embora sem nenhuma resposta vendor — nem tecla fantasma, nem
  PLAYING espúrio posterior. Inconclusivo se o vendor sequer disparou
  ou se a resposta morreu na escudo (nenhuma tecla de descarte na
  janela sugere que nem disparou — hipótese: o vendor retoma só quando
  havia música tocando antes da interrupção).
- **Blip de TTS é controller direto — prova conclusiva:** no primeiro
  teste de voz (16:07:43) o PLAYING espúrio apareceu **sem nenhum
  despacho de tecla em todo o logcat do sistema** — nem na escudo, nem
  na sessão BT. O canal de resposta a áudio-transiente é
  controller-direto. A defesa reativa pausou em **11 ms** após a
  observação (blip total ~300 ms). TTS seguintes: silêncio total.
- **Padrão "primeiro dispara, demais não":** consistente no TTS de
  teste, nos "Recalculando rota" pré-reboot (zero blips) e pós-reboot
  (primeiro blipou — 16:17:40, morto pelo guarda — demais silenciosos).
  O ator vendor de controller-direto parece disparar uma única vez por
  estado fresco e aquietar-se (ou a supressão rápida do guarda inviabiliza
  a retomada sustentada).
- **Home: silencioso** — nenhum relato de blip nos retornos; phantoms
  descartados na escudo (ex.: 16:17:10, logo após boot, PLAY fantasma
  sincronizado com janela HOME_RETURN morreu na escudo).
- **Boot ainda é a fronteira aberta:** num dos boots, PLAYING externo
  apareceu ~5 s após o boot com `probeSent=false` (não foi nosso probe)
  e tocou ~21 s até o usuário pausar pelo volante — canal direto ou
  auto-resume do telefone fora de qualquer janela armada. O guarda não
  tem proteção de boot porque suas janelas são orientadas a eventos
  (Home, guidance). Lacuna documentada.
- **Volante bugou uma vez ao ligar o toggle da escudo** (relato,
  resolvido com reboot): teclas chegavam e eram proxied (ex.: rajada de
  presses 15:59:51-55 com proxy entregue), mas o estado AVRCP não
  respondia — plausível estado STOPPED confuso do player phone-side no
  pós-reboot, não falha da escudo. Observar em rodadas futuras.
- **Áudio de WhatsApp com música pausada não sai no alto-falante** (o
  card reage, mas silêncio); funciona se a música estiver tocando ou se
  o play vier logo após pausar. Com música tocando, ducking correto.
  Comportamento phone-side/vendor a investigar — não é ação do guarda
  (sem janelas armadas nos horários) nem da escudo (não intercepta
  nada além de teclas).

Pendentes para próximas rodadas: chamadas telefônicas (ainda não
exercitadas), repetição do boot para medir a frequência do play
contínuo, e observação do comportamento de áudio WhatsApp.

## Rodada logs-test11 — binding sob demanda, defesa de boot e TTS sem foco (protocolo)

Mudanças desta rodada (ADR 0010 emenda 2026-12-18), todas ativas
somente com a escudo ligada:

1. **Probe e wake-play suprimidos** — nenhum comando de transporte sai
   da unidade sem intenção real do usuário. O SWC/A2DP passa a vincular
   na primeira tecla real do volante (binding sob demanda).
2. **Defesa de boot single-shot** — o primeiro PLAYING sem tecla
   legítima nos primeiros 120 s de boot é pausado uma única vez
   (`boot: PLAYING sem legitimidade na janela de boot ... disparo
   unico`). Desarma na primeira ação deliberada do usuário.
3. **TTS sem pedido de foco com música pausada** — o gatilho vendor do
   blip de TTS (PLAY pós-duck do stack BT SPRD) deixa de existir.
   Marca no log: `foco pulado (midia pausada)`.

### Bateria

- [ ] **🧑 TESTE CENTRAL — primeira tecla do volante após o boot:**
      após boot completo com música pausada no telefone, NÃO tocar em
      nada por 1 minuto. Depois apertar play no volante. Esperado: a
      música toca (pode levar alguns segundos no player frio — é a
      latência phone-side normal). Se nada acontecer mesmo após ~15 s,
      apertar de novo e anotar. **Se o volante não responder nunca, a
      premissa do binding sob demanda caiu — registrar com máxima
      atenção** (horário, quantos presses, se o play do card funcionou).
- [ ] **🧑 Boot silencioso:** em pelo menos 2-3 boots (incluindo um
      com o carro ligado há mais tempo — phone-side frio), nada deve
      tocar sozinho. Se algo tocar, a defesa de boot deve pausar uma
      vez — anotar se houve blip audível, quanto tempo durou e se a
      música ficou pausada depois. Se tocar DE NOVO após a defesa ter
      pausado (ela é single-shot), registrar — é evidência de que o
      auto-resume insiste e a defesa precisa de reforço.
- [ ] **🧑 Auto-resume do telefone contido:** com a música tocando no
      telefone ao desligar o carro na vez anterior, ligar a unidade e
      observar — o auto-resume phone-side deve aparecer como PLAYING
      sem legitimidade e ser pausado pela defesa de boot. Exceção: se
      "Retomar música ao conectar Bluetooth" estiver LIGADA nas
      configurações, a retomada é o comportamento pedido e a defesa
      não age — validar os dois modos se possível.
- [ ] **🧑 TTS de teste sem blip algum:** música PAUSADA, disparar o
      TTS de teste (toque longo) várias vezes. Esperado: voz audível,
      zero blips — inclusive o primeiro. Conferir no log as linhas
      `foco pulado (midia pausada)`. Depois repetir com a música
      TOCANDO: a voz deve sair com duck da música e a música retoma
      ao final (aqui o foco é pedido e o PLAY vendor pós-duck é no-op
      porque a música já estava tocando).
- [ ] **🧑 Play/pause/next pelo card:** legitimidade do transporte do
      card — dar play pelo card dentro dos 120 s de boot não pode ser
      pausado pela defesa de boot mesmo que o PLAYING demore dezenas
      de segundos para propagar.
- [ ] **🧑 Home silencioso:** bateria padrão de retornos ao Home —
      nenhum blip.
- [ ] **🧑 Volante estável na sessão inteira:** após o binding da
      primeira tecla, play/pause/next/previous devem funcionar o
      tempo todo. Qualquer morte: anotar horário exato e se havia
      acabado de mexer em configurações/toggles.
- [ ] **🧑 Chamadas telefônicas** (pendente de duas rodadas):
      receber/fazer uma chamada — áudio, microfone e retorno da música
      ao fim.
- [ ] Conferir no `field-debug.log`: AUSÊNCIA total de linhas
      `probe: play enviado` e `wake play()` (suprimidos pela escudo);
      presença de `probe suprimido (escudo ativa)` /
      `wake play() suprimido (escudo ativa)` nos momentos certos;
      no máximo UM disparo da defesa de boot por boot; nenhum pause
      da defesa em cima de play legítimo do usuário (o teste decisivo
      da lógica de desarme).

### Navegação — gate nativo de voz e estado da rota no recálculo (mesma build)

Duas correções de bugs da rodada logs-test9 entram nesta build
(ADR 0009, emenda 18/12):

1. **Anúncios de curva nunca gerados** — o gate nativo
   (`nativeEnableTurnNotifications`) nunca era aberto porque o
   TtsPlayer oficial é bypassed. Agora o attach e o toggle de voz
   sincronizam o gate com a preferência. Marca no log:
   `gate nativo anuncios=true (pedido true)`.
2. **Faixa de navegação sumia no primeiro desvio** — o recálculo
   automático completava pelo canal do build inicial e derrubava o
   estado para Ready. Agora `Navigating` é preservado durante o
   recálculo. Marcas no log: `recalculo concluido em navegacao;
   estado preservado`.

#### Bateria de navegação

- [ ] **🧑 TESTE CENTRAL — anúncio de curva falado:** planejar rota
      real e dirigir em velocidade de via. Ao se aproximar de uma
      curva/manobra (o núcleo anuncia ~8 s antes, 35-150 m conforme a
      velocidade), a voz DEVE anunciar em pt-BR — primeira vez na
      história do app. Importante: parado ou em manobra de
      estacionamento (0-2 m/s) NÃO vale — os anúncios dependem de
      progresso real ao longo da rota.
- [ ] **🧑 Faixa de navegação sobrevive ao desvio:** durante a
      navegação, desviar propositalmente (entrar numa rua fora).
      Esperado: "Recalculando rota" falado, a faixa de navegação
      (manobra/distância/ETA) PERMANECE o tempo todo e segue
      atualizando após o recálculo. Se sumir, coletar o log — as
      marcas `recalculo concluido em navegacao` discriminem se o
      callback chegou.
- [ ] **🧑 Voz nas manobras seguintes ao recálculo:** após o desvio
      acima, continuar dirigindo — os anúncios de curva devem sair na
      rota recalculada (o poll de manobras não pode mais morrer no
      recálculo).
- [ ] **🧑 Regressão do planejamento:** sem navegação ativa, planejar
      uma rota — a barra de rota mostra distância/tempo e o botão de
      iniciar normalmente (o caminho Ready fora de navegação está
      inalterado). Iniciar navegação, encerrar pelo botão — volta ao
      estado inicial.
- [ ] **🧑 Painel de lugar em navegação:** com navegação ativa, tocar
      numa rua de propósito — painel abre; fechar pelo X — a rota e a
      faixa de navegação CONTINUAM. E o painel não pode abrir sozinho
      no recálculo (regressão do gate de toque).
- [ ] **🧑 Toggle de voz:** desligar a voz no botão da faixa — os
      anúncios param (a geração nativa também para — log
      `gate nativo anuncios=false`); religar — voltam.
- [ ] Conferir no `field-debug.log`: `gate nativo anuncios=true`
      logo após o attach; `anuncio: <texto de manobra>` (não só
      "Recalculando rota"); `recalculo concluido em navegacao; estado
      preservado` a cada desvio; AUSÊNCIA de queda para Ready/Failed
      durante navegação ativa.

### Painel de lugar — gate endurecido e defesa em profundidade (mesma build)

Refinamento do gate de toque (ADR 0016): o relógio de toque deliberado
agora só registra gesto de um dedo e quase estático (tap/long-press) —
pan, pinch e rotação nunca alimentam o gate. E o fechamento do painel
ganhou segunda barreira: a verdade nativa de navegação também bloqueia
o `deactivatePopup`, independente do estado da UI. Marcas no log:
`ativacao ignorada: sem toque deliberado` (com `tapAge`/`ongoing`) e
`dismiss place=... nativeNav=... idle=...`.

#### Bateria do painel de lugar

- [ ] **🧑 TESTE CENTRAL — arrastar o mapa nunca abre painel:** dar
      pans longos e pinch zoom repetidos no mapa (com e sem navegação
      ativa), imediatamente seguidos de espera de 2-3 s sem tocar —
      o painel NUNCA pode abrir. Antes desta correção, uma ativação
      programática colada num pan passaria no gate.
- [ ] **🧑 Tap deliberado continua abrindo:** toque simples numa rua/
      POI — o painel abre normalmente, com e sem navegação ativa.
- [ ] **🧑 Long-press continua abrindo:** pressionar e segurar um
      ponto do mapa — o painel abre com o ponto marcado.
- [ ] **🧑 Fechar nunca mata rota — mesmo em estados estranhos:**
      com navegação ativa, abrir o painel por tap e fechar pelo X em
      momentos variados (inclusive logo após um desvio/recálculo) —
      a navegação e a faixa continuam SEMPRE. Conferir no log a linha
      `dismiss ... nativeNav=true idle=false` — o caminho do popup
      não pode ter sido tomado.
- [ ] **🧑 Fechar sempre apaga a marca:** em qualquer estado (com e
      sem rota), fechar o painel faz o círculo/marca de seleção
      sumir do mapa junto.
- [ ] **🧑 Painel não esconde a navegação:** com navegação ativa e
      painel aberto, a faixa de navegação ponto a ponto (manobra,
      distância, ETA) permanece visível — os dois convivem.
- [ ] Conferir no `field-debug.log`: ZERO linhas `ativacao aceita`
      sem tap correspondente; qualquer `ativacao ignorada` indica
      tentativa de ativação programática bloqueada (registrar o
      contexto — é a evidência de que o fantasma existe ou não no
      SDK 0.3.1).

## Rodada logs-test11 — resultado (2026-12-18)

Rodada executada no mesmo dia do protocolo, com a build que unificava
mídia (binding sob demanda + defesa de boot + TTS sem foco), navegação
(gate nativo de voz + estado preservado no recálculo) e o gate de
painel endurecido. Relato do usuário: **todos os ajustes funcionaram —
nenhum bug ou comportamento indesejado reproduzido**, com uma única
exceção pequena (play morto pós-chamada, analisado abaixo — corrigido
nesta build seguinte).

### Confirmado nos logs

- **Boot perfeito pela primeira vez na história do app:** escudo ativa
  desde o início, play fantasma descartado no primeiro HOME_RETURN
  (14:24:21), `wake play() suprimido` no único ponto em que dispararia
  (14:24:28), zero probes. Primeira tecla do volante às 14:24:26 →
  música tocando às 14:24:28 — **binding sob demanda confirmado** — e
  a defesa de boot desarmou por tecla real sem jamais ter precisado
  agir (`boot: defesa desarmada por tecla real do usuario`).
- **TTS ponto-a-ponto falou pela primeira vez:** anúncios de manobra
  gerados, sintetizados e falados em pt-BR — "Vire à esquerda",
  "Entre na rotatória", "Pegue a segunda saída", "Saia da rotatória",
  com distâncias ("Em cem metros"). Gate nativo abrindo/fechando com o
  toggle (`gate nativo anuncios=true/false` nos momentos certos).
  Ducking confirmado pelo usuário com música tocando; com música
  pausada, `foco pulado (midia pausada)` em todos os anúncios — zero
  blips, confirmado no relato.
- **Faixa de navegação sobreviveu a todos os recálculos:** 3x
  `recalculo concluido em navegacao; estado preservado` e anúncios de
  manobra continuando imediatamente após cada um (ex.: recálculo
  14:26:13 → "Vire à esquerda" 14:26:14).
- **Painel de lugar:** uma única ativação na rodada inteira — tap
  deliberado real (`ativacao aceita (tapAge=175ms obj=Rua Quintiliano
  Alves)`). **Zero `ativacao ignorada`** — nenhuma ativação
  programática sequer tentou acontecer no SDK 0.3.1 durante a rodada
  (o gate fica como defesa dormente).
- **Chamadas telefônicas:** popup de atender/rejeitar correto, popup
  de chamada em curso persistente e fechando ao fim — confirmado no
  relato e na evidência de sistema (HFP INCOMING 14:34:19 → ACTIVE
  14:34:26 → TERMINATED 14:34:39, foco devolvido 14:34:44).
- **Home silencioso em toda a rodada:** todos os retornos com phantom
  descartado na escudo, inclusive o último às 15:02.

### O único bug da rodada — zumbi de fim de faixa AVRCP

Relato: após o fim da chamada, o play do volante não retornou a
música; o next funcionou e ressuscitou tudo. **Causa raiz completa
(3 camadas de evidência):**

1. A faixa "Are You In?" (duration=264200 nos metadados AVRCP)
   terminou exatamente durante a chamada — a posição congelou em
   264200 (~4:24, o fim da faixa) já no início do ringue, e o player
   do celular não avançou para a próxima nem atualizou o estado:
   **PLAYING zumbi com posição congelada no fim**, por 30+ s.
2. Os dois presses de play/pause do usuário (14:34:46 e 14:34:52)
   foram transmitidos — mas o logcat do sistema mostra
   `msgPassThru 70` = **PAUSE** nas duas: como o estado reportado era
   PLAYING, o toggle foi resolvido como pausa, um no-op num player já
   parado. O play/pause nunca teve chance.
3. O NEXT (passthrough 75) carregou "Anna Molly" e destravou a
   máquina — play/pause voltou a funcionar normalmente em seguida
   (pausa às 14:34:59, play às 14:35:01, tudo responsivo).

Não é bug nosso de transmissão nem da escudo — é a resolução de toggle
contra um estado zumbi mentiroso. Correção nesta build: detector de
zumbi de fim de faixa (posição crua congelada + PLAYING + a ≤3 s da
duração por ≥6 s, policy pura testada em core:common) e os DOIS
caminhos de play/pause (volante via escudo, card via MediaTransport)
reescrevem o toggle para NEXT quando o zumbi está presente — o
comando com evidência de campo de ressuscitar. A faixa atual já
acabou no zumbi, então reescrever nunca perde música. Marcas no log:
`zumbi fim-de-faixa DETECTADO` / `encerrou` e `zumbi: ... reescrito
para NEXT`.

## Rodada logs-test12 — zumbi de fim de faixa (protocolo)

### Bateria

- [ ] **🧑 TESTE CENTRAL — reproduzir o zumbi:** deixar uma faixa
      terminar durante uma chamada telefônica (ou pausar bem no final
      da faixa e retomar — o ponto é a faixa acabar sem avançar). Com
      a música morta, apertar play/pause no volante UMA vez. Esperado:
      a faixa seguinte começa (não a mesma — a atual já acabou).
      Antes da correção: nada acontecia.
- [ ] **🧑 Mesmo teste pelo card de mídia:** play/pause no card com
      zumbi presente — mesma ressurreição pela faixa seguinte.
- [ ] **🧑 Regressão — fim de faixa saudável:** em reprodução normal
      sem chamadas, as faixas devem continuar avançando sozinhas no
      fim de cada uma; play/pause e next/prev normais em qualquer
      ponto do meio das faixas (o detector não pode reescrever nada
      fora do zumbi — custo seria pular faixa indevidamente).
- [ ] **🧑 Regressão — pause real perto do fim:** pausar faltando
      poucos segundos para acabar uma faixa, esperar 30 s, dar play:
      a faixa retoma de onde parou (pause real não é zumbi — o estado
      reportado é PAUSED e o detector zera).
- [ ] Conferir no `field-debug.log`: `zumbi fim-de-faixa DETECTADO`
      aparecendo ~6-8 s após a morte da música nos testes de zumbi;
      `reescrito para NEXT` a cada press de play/pause no zumbi;
      AUSÊNCIA de DETECTADO durante reprodução saudável longa (falso
      positivo — reportar com horário se aparecer; vereditos que abrem
      e fecham sozinhos (`encerrou` sem toque) indicam transição de
      fim de faixa lenta do player, não necessariamente erro).

## Rodada logs-test12 — resultado (2026-12-22)

Rodada de ~37 minutos (boot 13:41:59 → parada final 14:18), com a
build do detector de zumbi. Dois episódios de conexão BT: boot frio
(13:42:44) e reconnect após ~20 min estacionado (14:07-14:08).

### Zumbi de fim de faixa — central NÃO exercitado, regressões aprovadas

- **Nenhuma chamada na rodada** — o alinhamento raro (faixa terminando
  durante a chamada) não aconteceu e nenhum zumbi se formou. O teste
  central segue PENDENTE para a próxima rodada.
- **Zero falsos positivos do detector:** nenhuma marca `zumbi
  DETECTADO`/`reescrito` em toda a rodada, incluindo ~8 min de
  reprodução saudável contínua (14:08–14:16) e as duas transições
  naturais de fim de faixa (Polly→Territorial Pissings ~14:12,
  Territorial→Drain You ~14:16 — posições avançando até o fim, fila
  virando sozinha). A regressão "fim de faixa saudável" passa.
- **Resolução do toggle correta em todos os presses confirmada no
  passthrough:** PLAY (68) com sessão parada/pausada (14:08:36,
  14:14:04), PAUSE (70) tocando (14:12:19/30/33, 14:16:34). Pause real
  retomando da mesma posição, sem reescrita — regressão "pause real"
  passa.
- **Latência/absorção phone-side observada:** os presses de 14:12:19 e
  14:12:30 foram transmitidos como PAUSE mas só o terceiro (14:12:33)
  surtiu efeito (~14 s depois do primeiro). Transmissão nossa correta
  nas três — a absorção é do player telefone-side, fora do nosso
  alcance. Vale relato do usuário sobre como foi percebido.

### Descoberta estrutural — a fábrica de zumbis tem nome: foco HFP transitório

Às 14:12:01.269, sem nenhuma chamada em curso, o cliente HFP pediu
foco transitório (`HeadsetClientStateMachine: requestAudioFocus`,
`AudioFocus_For_Phone_Ring_And_Calls`); o A2DP sink recebeu
`AUDIOFOCUS_LOSS_TRANSIENT` e o `AvrcpControllerStateMachine` da ROM
disparou **PAUSE AVRCP espontâneo ao telefone** (msgPassThru 70) —
seguido de PLAY (68) às 14:12:08 quando o foco voltou. Mesmo mecanismo
do PAUSE de connect às 13:42:51 (HFP conectando). Ou seja: **toda
perda transitória de foco vira um par PAUSE/PLAY automático ao
telefone** — e é essa interrupção caindo em cima de uma transição de
fim de faixa que fabrica o zumbi da logs-test11. O comportamento é do
stack vendor, não desligável por nós — reafirma a importância da
reescrita para NEXT (ADR 0017) como remediação no gesto do usuário.
Nesta rodada a faixa sobreviveu (a transição absorveu o ciclo).

### A investigação central — metadados ausentes no boot (ADR 0018)

Relato confirmado e dissecado nos DOIS episódios de connect:

1. **Sintoma nos logs:** connect → estado STOPPED + título literal
   `Not Provided` (13:42:45 e 14:08:03) — e nada mais por 33 s+, até o
   primeiro play. O card ficava vazio porque o seletor nunca exibe
   STOPPED — e mesmo que exibisse, o título era placeholder.
2. **O telefone tinha a faixa carregada:** o play de 14:08:36 retomou
   "Lithium" na posição exata 229112 — sessão inativa, não vazia. Os
   metadados existiam no telefone; simplesmente não atravessavam o
   AVRCP com a sessão inativa.
3. **Causa raiz (fonte AOSP android10-release verificado):** os
   atributos da faixa chegam montados dentro do próprio callback
   `btavrcp_track_changed` — não há fetch posterior nem retry. Sessão
   inativa → atributos vazios na notificação → placeholder definitivo
   até a sessão reativar (isto é, até tocar). Nudge por
   `prepare()` descartado: no AOSP ele só pede audio focus — e na ROM
   SPRD foco ganho dispara PLAY fantasma ao telefone.
4. **O canal que resta:** o telefone notifica
   `now_playing_content_changed` no connect e a ROM sincroniza o escopo
   NOW_PLAYING na hora — **fetch com count 1 nos dois episódios**: um
   item de mídia existia na fila mesmo sem metadados na notificação.
   Pelo AOSP, esses itens viram a `queue` da sessão espelhada, legível
   pelo controller que já temos — somente leitura, zero efeito
   colateral.

**Correção nesta build (ADR 0018):** fallback de metadados pela fila
now-playing (`NowPlayingQueueFallback`) — título/artista do card e o
`hasMetadata` do seletor passam a usar a fila quando o título direto não
é útil; `"Not Provided"` tratado como ausência (`isUsefulMediaTitle`);
regra 3 do seletor estendida — STOPPED com metadados úteis emerge no
card, porque o STOPPED do espelho é sessão inativa e comprovadamente
retomável. Instrumentação decisória: `fila np: ctrl=#… n=… activeId=…
titulos=[…]` no field-debug enquanto o título direto não for útil —
confirma se o canal browse traz títulos reais nesta ROM+telefone.

## Rodada logs-test13 — metadados de boot pela fila + zumbi autônomo + legitimidade phone-side (protocolo)

### Bateria

- [ ] **🧑 TESTE CENTRAL — card no boot sem tocar em nada:** ligar o
      carro com música pausada no celular (de preferência após horas
      desligado — sessão phone-side inativa). Quando o BT conectar,
      observar o card de mídia SEM apertar nada. Esperado: em alguns
      segundos o card aparece com o título da faixa carregada (sem
      capa/progresso — limitação aceita). Antes: card vazio até o
      primeiro play. Reportar: apareceu? quanto demorou? título certo?
- [ ] **🧑 Play retoma pelo card e pelo volante:** com o card exibido
      via fallback, o play deve retomar a faixa certa na posição certa
      — e os metadados completos (artista/capa/progresso) devem
      aparecer ao tocar.
- [ ] **🧑 Sanidade de não-invenção:** se trocar de música no celular
      com o carro desligado, o card do boot deve mostrar a faixa NOVA
      (o dado vem do telefone no connect, não de memória nossa).
- [ ] **🧑 Zumbi AUTÔNOMO (pendente da logs-test12, redesenhado pelo
      ADR 0019):** se houver chamada na rodada, deixar uma faixa
      terminar durante ela e **não tocar em nada** ao desligar a
      chamada. Esperado: a música volta SOZINHA em ~10-12 s (detecção
      6-8 s + histerese 4 s), já na faixa seguinte. Reportar: voltou?
      quanto demorou? era a faixa certa (a seguinte da que morreu)?
      Depois, repetir a encenação testando o gesto: play/pause no zumbi
      deve pular para a seguinte SEM disparo autônomo colado (nunca
      pode pular duas faixas). Na impossibilidade de encenar, o
      protocolo segue rolando.
- [ ] **🧑 Zumbi — regressão de zero falsos positivos:** com reprodução
      saudável contínua (sem chamadas), NENHUM NEXT autônomo pode
      acontecer — música pulando faixa sozinha em reprodução normal é
      falha grave, reportar imediatamente.
- [ ] **🧑 NOVO — legitimidade phone-side (ADR 0020), teste central:**
      ligar o carro com música pausada; quando o BT conectar (ainda na
      janela de boot), pegar o celular e tocar numa música DIFERENTE da
      que estava pausada. Esperado: toca sem ser pausada pela defesa —
      antes desta build ela era pausada uma vez e só o segundo toque
      sobrevivia. Reportar: sobreviveu de primeira?
- [ ] **🧑 NOVO — limite documentado:** mesmo cenário, mas retomando a
      MESMA música pausada pelo celular: indistinguível do fantasma por
      construção — será pausada uma vez e o segundo toque sobrevive.
      Confirmar que é isso que acontece (e não algo pior).
- [ ] **🧑 Regressão — fantasma de boot:** se o telefone auto-retomar
      sozinho no connect (sem nenhum toque), a defesa deve continuar
      pausando — o auto-resume retoma a mesma faixa, sem troca de
      identidade, e não pode se legitimar.
- [ ] **🧑 Regressão — parada curta:** numa parada rápida (posto,
      mercado), o card deve continuar mostrando a faixa ao voltar —
      agora possivelmente até mais rápido/completo que antes.
- [ ] Conferir no `field-debug.log`: linhas `fila np:` nos connects —
      o conteúdo `titulos=[…]` decide se o canal browse carrega títulos
      reais (sucesso do fallback) ou placeholders/vazio (próximo passo
      seria browse ativo por subscribe). `n=0` persistente indicaria
      que o telefone não expõe a fila com a sessão inativa.
- [ ] Conferir no `field-debug.log` as marcas novas: `zumbi: histerese
      completa, NEXT autonomo autorizado` / `NEXT autonomo entregue` —
      cada disparo autônomo deve ter uma música morta correspondente na
      percepção; `boot: play legitimado por troca de faixa no telefone`
      — os instantes `trocadaEm`/`playingDesde` medem a ordenação
      metadata-first vs state-first do player real (hipótese pendente
      do design). Vereditos `zumbi DETECTADO` que abrem e fecham sozinhos
      SEM disparo são a histerese trabalhando certo (transição lenta) —
      mas se forem frequentes, a janela precisa de revisão.

## Rodada logs-test13 — mapa: auto-recentralizar por inatividade (protocolo, ADR 0021)

### Bateria

- [ ] **🧑 TESTE CENTRAL — pan simples:** com o carro parado e o mapa
      seguindo o puck, arrastar o mapa para longe do carro e largar.
      Esperado: em ~10-11 s o mapa volta sozinho ao puck, no modo de
      rotação configurado. Reportar: voltou? quanto demorou?
- [ ] **🧑 Exploração longa não é interrompida:** arrastar e SEGUIR
      mexendo no mapa por mais de 10 s contínuos (explorando a região).
      Esperado: NADA acontece enquanto o dedo trabalha — o countdown
      só corre depois da última interação. Ao parar de mexer, voltar em
      ~10 s.
- [ ] **🧑 Revisão de rota protegida:** traçar uma rota (busca ou
      favorito) e, na tela de revisão (antes de "Navegar"), arrastar o
      mapa para inspecionar o trajeto. Esperado: o mapa NÃO recentraliza
      enquanto a revisão estiver aberta. Ao iniciar a navegação (ou
      cancelar a rota) com o mapa descentralizado e ocioso, o disparo
      sai no primeiro tick.
- [ ] **🧑 Durante a navegação:** com rota ativa, arrastar para ver um
      trecho à frente e largar. Esperado: em ~10 s o mapa volta ao puck
      e a navegação segue normalmente.
- [ ] **🧑 Mini-mapa do dashboard:** arrastar o mapa dentro do card da
      home. Esperado: mesmo comportamento — volta sozinho em ~10 s.
- [ ] **🧑 Toggle de Config:** desligar "Centralizar mapa
      automaticamente" em Config e repetir o pan. Esperado: o mapa
      permanece descentralizado indefinidamente (só o botão manual
      recentraliza). Religar ao final.
- [ ] **🧑 Regressão — botão manual:** o botão de recentralizar deve
      continuar funcionando em qualquer estado, inclusive antes dos
      10 s.
- [ ] Conferir no `field-debug.log`: marcas `auto-recentro: 10s ocioso,
      alvo=...` — cada marca deve corresponder a um momento em que o
      mapa estava visivelmente parado fora do puck. Marca SEM pan
      anterior é falso positivo estrutural, reportar. Observação
      pendente de design: anotar se um PINCH de zoom sozinho (sem
      arrastar) também dispara o countdown depois — decide se o zoom
      exploratório deve ou não contar como descentramento.

## Rodada logs-test14 — cache de última faixa + controles habilitados sem metadados (protocolo, ADR 0022/0023)

### Bateria

- [ ] **🧑 TESTE CENTRAL — card na reconexão sem tocar em nada:**
      pré-condição: ter ouvido música no carro na sessão anterior (o
      cache precisa ter gravado algo). Ligar o carro com música pausada
      no celular. Quando o BT conectar, observar o card SEM apertar
      nada. Esperado: o card aparece com o título/artista da última
      faixa ouvida — vindos do cache, não do telefone. Reportar:
      apareceu? era a faixa certa (a última que tocou de verdade)?
- [ ] **🧑 Controles habilitados mesmo sem metadados:** no cenário
      acima (ou no primeiro uso, com cache ainda vazio — título
      "Desconhecido"), os botões play/pause/next/previous NÃO podem
      estar esmaecidos/inertes. Esperado: aspecto habilitado e
      funcionais — o play pelo CARD retoma a música no telefone.
      Reportar: aspecto? funcionou?
- [ ] **🧑 Cache não inventa — troca fora do carro:** ouvir música no
      carro, desligar, trocar de faixa/playlist no celular longe do
      carro (fones, por exemplo) e depois ligar o carro. Esperado: o
      card mostra a faixa VELHA do cache por alguns segundos — custo
      documentado — e se corrige quando o metadado real chega (ou ao
      dar play). Reportar: o que apareceu? corrigiu? incomodou?
- [ ] **🧑 Metadados reais sempre vencem o cache:** com a música
      tocando de verdade (metadados fluindo), o card nunca pode exibir
      a faixa do cache no lugar da atual. Troca de faixa em reprodução
      normal atualiza na hora.
- [ ] **🧑 Regressão — play retoma faixa e posição certas:** o cache é
      display-only — o play deve continuar retomando o que o TELEFONE
      tem carregado, não o que o card mostra. Num cenário de divergência
      (trocou fora do carro), o play traz a faixa nova e o card se
      corrige — nunca o contrário.
- [ ] **🧑 Regressão — fantasma de boot:** o auto-resume no connect
      segue pausado pela defesa. O cache não pode ter enfraquecido
      nada da defesa.
- [ ] Conferir no `field-debug.log` as marcas novas:
      `identidade BT: mac:...` ou `solo` — qual chave foi resolvida;
      `cache ultima faixa: exibindo '<título>' dev=...` — cada uso do
      cache deve corresponder a um card que o usuário viu sem metadados
      reais. Uso de cache COM metadados reais fluindo é bug, reportar.
- [ ] Observação de identidade: anotar quantos dispositivos estão
      pareados na unidade — se mais de um, a chave será `solo` e a
      resolução fina por perfil vira candidata a refinamento.

## Rodada logs-test14 — áudio: binding de plays tolerados + retomada retroativa (protocolo, ADR 0024)

### Bateria

- [ ] **🧑 TESTE CENTRAL — música escolhida no celular sai som sozinha:**
      ligar o carro com música pausada; quando o BT conectar, pegar o
      celular e tocar numa música DIFERENTE da pausada. Esperado: a
      música sai pelos alto-falantes SOZINHA em alguns segundos, sem
      tocar em nada na unidade — antes exigia play/pause manual no
      volante. Reportar: saiu som? quanto demorou? houve algum soluço?
- [ ] **🧑 Meio da sessão:** com o carro já ligado há minutos, pausar a
      música e depois escolher outra faixa no celular. Esperado: som
      imediato/curto delay, sem intervenção na unidade.
- [ ] **🧑 Mesma faixa pausada (limite documentado):** retomar a MESMA
      música pelo celular dentro da janela de boot: pode ser pausada
      uma vez pela defesa — o segundo toque deve sobreviver E sair som.
      Reportar se algo pior acontecer.
- [ ] **🧑 Regressão crítica — fantasma não pode ganhar voz:** se o
      telefone auto-retomar sozinho no connect (sem nenhum toque), a
      música NÃO pode tocar — a defesa pausa e o fantasma não recebe
      binding. Ouvir atentamente o boot: qualquer música iniciando
      sozinha audível é regressão grave, reportar com o horário.
- [ ] **🧑 Regressão — pausa respeitada:** pausar no celular ou no
      volante e confirmar que a música NÃO volta sozinha nunca. Um
      pause desfeito espontaneamente é a corrida documentada do ADR —
      reportar se acontecer mais de uma vez.
- [ ] **🧑 Regressão — zumbi autônomo:** o NEXT autônomo segue único por
      episódio e sem loop; música saudável nunca pula faixa sozinha.
- [ ] **🧑 Kill-switch:** se qualquer comportamento incomodar, desligar
      "Ativar som do Bluetooth automaticamente" em Config — o
      comportamento deve voltar a ser exatamente o de antes (som só após
      tecla manual). Reportar se o toggle não reverter de fato.
- [ ] Conferir no `field-debug.log` as marcas novas: `audio binding:
      play() de binding enviado` — cada uma deve corresponder a um play
      que VOCÊ iniciou no celular; `audio binding: play() de retomada
      retroativa enviado` — deve aparecer só quando a defesa pausou um
      play que era seu. Marca sem play correspondente, ou colada em
      fantasma, é o sinal de falha que decide a reversão.
