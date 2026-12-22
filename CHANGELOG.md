# Changelog

## [Unreleased] — branch `feat/organic-maps`

### Removido
- **Stack de mapas anterior (Etapas 7–10):** TomTom (dados NDS, busca
  offline), MapLibre (`MapScreen`, `style/`), Valhalla (roteamento,
  pipeline `places.db`), Ferrostar (navegação turn-by-turn, TTS,
  serviço em foreground, retomada de sessão) e `feature:search` /
  `feature:routing`.
- `MapPackScreen`/`MapPackRepository`, `MapViewModel`, preferências
  `NavigationPreferences`/`RoutingPreferences`/`SearchPreferences`,
  `QuickRoute`/`QuickRouteCard` e entidades `SavedPlace`/`RecentPlace`
  (`CarDatabase` v4, migração `MIGRATION_3_4`).
- ~19 arquivos scratch de investigação (manifests PMTiles/MBTiles,
  dumps `ui*.xml`, `tree.json`).
- **Modo passivo de mídia (ADR 0010, emenda 2026-12-18b):** experimento
  A/B concluído e refutado em campo (15/12) — as retomadas fantasma
  continuavam idênticas sem bind e os metadados do card atrasavam.
  Removidos a toggle, a preferência, os gates no registry e as entradas
  de backup; backups antigos com a chave a restauram sem efeito.
- **Toggles experimentais da seção Mídia:** a sessão-escudo virou
  comportamento permanente (ver abaixo) e o modo passivo foi
  aposentado — a seção fica reduzida ao toggle legítimo `btAutoPlay`.

### Corrigido
- **Card de mídia BT/AVRCP (ADR 0010):** nova fonte `AvrcpMediaBrowser`
  conecta ao `BluetoothMediaBrowserService` exportado do media center
  (`com.android.bluetooth`) e obtém o `MediaSession.Token` da sessão
  AVRCP via `MediaBrowser` — o card passa a mostrar metadados e
  controlar play/pause/próxima sem abrir o player Bluetooth de
  fábrica, inclusive logo após reboot da unidade. Removido o polling
  de 1 s do `MediaRepository`; reconexão com retry de 10 s.
- **"Wake" de áudio BT/AVRCP:** na TS18 o A2DP Sink ficava passivo
  quando o celular dava play logo após o boot — metadados OK, mas sem
  som e sem controles do volante até tocar play no card. O registry
  agora envia um `transportControls.play()` único ao detectar
  `STATE_PLAYING` (no-op para o celular, mas destrava AudioFocus/A2DP
  e o registro SWC da central).
- **Sessão AVRCP pausada visível e "wake" proativo:** faixa pausada
  com metadados passa a aparecer no card sem precisar ter tocado
  (`MediaSessionSnapshot.hasMetadata` + nova regra no
  `MediaSessionSelector`, testada). Sessão `PAUSED`/`STOPPED` recebe
  um probe de transporte único — `play()` sempre (único comando que
  vincula o SWC na TS18); com "Retomar música ao conectar Bluetooth"
  desligada um `pause()` é enviado ~1,2 s depois, e ligada a música
  retoma sozinha. O probe também é alimentado por `onMetadataChanged`
  (cobre sessão já pausada antes do attach) e cada estado observado
  vai para o `field-debug.log` para diagnóstico da pausa externa
  observada em campo.
- **Keep-alive do processo (ADR 0010):** `KeepAliveService` (FGS
  `specialUse` + notificação mínima) impede o Android de matar o
  launcher em background — antes cada troca de app matava o processo
  e o probe AVRCP repetia o blip ao voltar. Logs do waker agora
  incluem `a2dp=on/off` para investigar a pausa fantasma pós-autoplay.
- **"Pause que voltava sozinho" (ADR 0010):** com `btAutoPlay`, dar
  pause após o autoplay disparava o probe `play()` (sessão anexada já
  tocando não consumia `probeSent`) e a música retomava — corrigido com
  a flag `seenPlaying`. Crashes agora também vão para o
  `field-debug.log` (tag `Crash`, escrita síncrona).
- **Log nativo do Organic Maps em campo:** `LogsManager` do SDK
  ativado no init — o core OM escreve `logs/app.log` (rotativo) em
  `Android/data/app.carlauncher/files/logs/`, único canal que enxerga
  erros do engine nativo (o `CrashGuard` só vê exceções Java).
- **Crash ao abrir apps da gaveta (TS18):** `app_usage` usava upsert
  `ON CONFLICT ... DO UPDATE`, que exige SQLite >= 3.24 — o build da
  unidade é mais antigo e lançava `SQLiteException` ~3 s após abrir,
  derrubando o launcher. `recordLaunch` agora faz UPDATE e insere só
  quando não há linha (ADR 0003).
- **Crash `AbstractMethodError` no GPS (TS18):** o `LocationListener`
  de `SystemLocationSource` não implementava `onProviderEnabled`/
  `onProviderDisabled` — defaults no compileSdk, abstratos na API 29.
  O `LocationManager` derrubava o processo ao alternar o provider
  (~a cada 90 s em campo). Overrides vazios adicionados.
- **Música voltava a tocar ao retornar ao launcher:** o probe
  play→pause do `AvrcpAudioWaker` re-disparava após restart do
  processo porque `probeSent`/`seenPlaying` são em memória. O waker
  agora persiste o último estado por pacote e semeia as flags no
  attach — sessão que já existia antes do processo (PAUSED/STOPPED/
  PLAYING) é tratada como pré-existente e não recebe probe; o estado
  é limpo quando a sessão AVRCP termina, então conexão BT nova
  continua disparando wake/autoplay normalmente.
- **Blips de boot e play contínuo (ADR 0010, emenda 2026-12-18):** a
  latência de resposta do telefone no boot é ilimitada (medido em
  campo: 400 ms a 42 s) — o pause fixo de +1,2 s do probe caía como
  no-op na corrida de init do player e a reprodução disparada pelo
  próprio probe continuava indefinidamente, realimentada pelo wake
  play. Com a escudo ativa, probe e wake-play ficam totalmente
  suprimidos: o SWC/A2DP vincula na primeira tecla real do volante
  (binding sob demanda, sem blip). Gap de double-probe fechado
  (`probeAlreadySent`). Com a escudo desligada o comportamento legado
  se preserva.
- **Auto-resume do telefone no boot sem cobertura:** o telefone
  retoma a música ao conectar BT sem nenhum PLAY da unidade — o stack
  vendor tentava conter com PAUSEs absorvidos na corrida de init e a
  música tocava ~20 s. Nova **defesa de boot** single-shot no guarda:
  o primeiro PLAYING sem tecla legítima nos primeiros 120 s de boot é
  pausado uma única vez; a defesa desarma na primeira ação deliberada
  do usuário (tecla do volante ou play/next/previous no card), porque
  a propagação AVRCP no boot frio pode levar dezenas de segundos.
  Inativa com `btAutoPlay` ligada (retomar é o comportamento pedido).
- **Blip do primeiro TTS de navegação eliminado estruturalmente:** o
  stack BT da ROM (SPRD) responde ao `AUDIOFOCUS_GAIN` pós-duck com um
  PLAY AVRCP incondicional ao telefone (passthrough 2 ms após o gain,
  sem nenhuma tecla). O TTS agora só pede foco quando há música
  tocando — único caso em que o duck é necessário e o PLAY vendor é
  no-op. Com música pausada não há ciclo de foco e o gatilho não
  existe; o áudio do TTS sai normalmente (foco é cooperativo). Estado
  de reprodução chega ao speaker via `MediaPlaybackMirror`
  (process-wide, JVM-puro).
- **Anúncios de voz de manobra nunca gerados (ADR 0009, emenda 18/12):**
  o `NotificationManager` do núcleo OM nasce com `m_enabled=false` e o
  gate só abre via `TtsPlayer.nativeEnableTurnNotifications` — chamado
  pelo `TtsPlayer` oficial, que bypassamos por exigir o TTS de sistema
  da ROM. "Recalculando rota" era o único anúncio que escapava do gate
  (não confere `m_enabled`), daí o padrão de campo. O `OmTurnSpeaker`
  agora sincroniza o gate nativo com a preferência no attach e a cada
  toggle de voz (reflexão, mesmo padrão do locale pt-BR).
- **Faixa de navegação sumia no primeiro desvio de rota:** o recálculo
  automático completa pelo mesmo canal nativo do build inicial
  (`onRoutingEvent` → `onBuiltRoute`) e o container reescrevia o estado
  para `Ready` — a faixa de manobras sumia, o poll de navegação morria
  e a UI inteira de guidance evaporava no meio do trajeto com a
  navegação real seguindo ativa no núcleo. `onBuiltRoute`/
  `onCommonBuildError` agora preservam `Navigating` quando o
  `RoutingController` Java segue navegando (no erro de recálculo o
  núcleo mantém a rota anterior, como no app oficial).
- **Gate do painel de lugar endurecido (ADR 0016):** o relógio de
  toque deliberado marcava qualquer `ACTION_DOWN` — pan e pinch
  incluídos — então uma ativação programática colada num arrastar de
  mapa passaria no gate sem toque deliberado. Agora só gesto de um
  dedo e quase estático (tap/long-press, deslocamento dentro do
  `scaledTouchSlop`) alimenta o relógio: arrastar, pinçar e rotacionar
  o mapa nunca abrem painel, mesmo colados numa ativação fantasma.
- **Fechamento do painel de lugar com defesa em profundidade:** a
  decisão de não desativar o popup nativo dependia só da máquina de
  estado da UI. Agora `RoutingController.isNavigating()` também barra
  o `deactivatePopup` — se a UI um dia dessincronizar da verdade
  nativa, a rota ativa continua intocada (falha na consulta trata
  como navegando: o caminho do círculo de seleção é sempre seguro).
- **Play/pause morto no zumbi de fim de faixa AVRCP (ADR 0017):** se a
  faixa termina durante uma interrupção (chamada) e o player do
  celular não conclui a transição, a sessão reporta PLAYING com a
  posição congelada na duração — e o toggle play/pause é resolvido
  como PAUSE, no-op num player já parado (evidência logs-test11:
  `msgPassThru 70` nas duas tentativas; só o NEXT ressuscitou). Novo
  detector em `core:common` (posição crua congelada ≥6 s + PLAYING +
  a ≤3 s da duração, com testes de unidade) e os dois caminhos de
  play/pause — volante via escudo e card — reescrevem o toggle para
  NEXT no zumbi: a faixa atual já acabou, reescrever nunca perde
  música. Duração desconhecida desliga o detector — falso positivo
  custaria no máximo os segundos finais de uma faixa.
- **Card vazio no boot com música carregada no celular (ADR 0018):**
  com a sessão do player inativa no telefone (player frio ou sessão
  desativada na pausa longa), o espelho AVRCP reporta STOPPED + título
  literal "Not Provided" no connect — e nunca se corrige: os atributos
  da faixa chegam dentro do callback `track_changed` e não existe
  re-leitura no AOSP/ROM (fonte verificado; evidência nos dois connects
  da logs-test12). O card ficava vazio até o primeiro play, embora o
  telefone tivesse a faixa carregada (play retomava faixa e posição
  exatas). Correção em três partes: (1) fallback de metadados pela
  **fila now-playing** — o telefone notifica
  `now_playing_content_changed` no connect, a ROM sincroniza o escopo
  (1 item nos dois episódios) e os itens viram a `queue` da sessão
  espelhada, um canal somente-leitura independente que o
  `NowPlayingQueueFallback` usa para título/artista do card;
  (2) `"Not Provided"` tratado como ausência (`isUsefulMediaTitle` em
  core:common) — antes podia ser exibido como título literal;
  (3) regra 3 do seletor estendida — sessão STOPPED com metadados
  úteis passa a emerger no card, porque o STOPPED do espelho é sessão
  inativa e comprovadamente retomável, não parada de verdade. Sem
  capa/progresso até o primeiro play (limitação aceita e documentada).
  Instrumentação `fila np:` no field-debug decide em campo se o canal
  browse traz títulos reais nesta ROM+telefone.

### Adicionado
- **Marquee no card de mídia:** título e artista longos deslizam em
  loop infinito quando não cabem no card — pausa inicial de 3 s para
  leitura estática, reinício automático a cada troca de faixa, sem
  depender de foco. Quando o texto cabe, nada muda.
- **"Tema do mapa por horário" integrado ao seletor de tema:** a toggle
  avulsa virou a opção "Automático por horário" do combobox Tema do
  mapa (`MapThemeMode.TIME_OF_DAY`) — e o mecanismo ganhou precisão na
  mesma passada: claro/escuro agora segue o **nascer/pôr do sol reais**
  (SunCalc offline, última posição conhecida — o mesmo insumo do tema
  automático do app) em vez das faixas fixas 6h–18h; sem nenhum fix de
  localização, cai no tema do app. Instalações com a toggle ligada
  migram automaticamente para a nova opção (no backup também:
  `mapTimeOfDayTheme: true` de arquivos antigos importa como
  TIME_OF_DAY).
- **Sessão-escudo AVRCP** (ADR 0010; validada em campo nas rodadas
  logs-test8/10/11 e promovida a comportamento permanente em 18/12 —
  sem toggle, sempre ativa): media session própria
  (`CarLauncherShield`) assume a media button session do sistema e
  intercepta as injeções sintéticas de tecla do stack vendor — PLAYs
  fantasma descartados na escudo (42 numa única rodada), retorno ao
  Home silencioso. Teclas reais do volante são distinguidas por
  fingerprint (`eventTime==downTime`, `deviceId=-1`, `source=0x101`) e
  proxied verbatim ao AVRCP — controle do volante preservado. O guarda
  opera por sinal de legitimidade: PLAYING dentro de 3 s de tecla real
  proxied é a resposta ao usuário e nunca é pausado; rajada preventiva
  fica suprimida com a escudo ativa (o alvo dela já morre na escudo).
- **Fundo do card de hora por faixa do dia:** madrugada (00h–05h59),
  manhã (06h–11h59), tarde (12h–17h59) e noite (18h–23h59), cada uma
  com sua imagem (`assets/*.jpeg` → `drawable-nodpi`).
- **Tema do mapa por horário** (Configurações → Tema do mapa por
  horário): toggle que força mapa claro em manhã/tarde e escuro em
  noite/madrugada, sobrepondo o modo configurado; vale para mini-mapa
  e tela cheia e atualiza na virada de cada faixa. Preferência entra
  no backup de configurações (junto com "girar mapa com a direção",
  que faltava).
- **Organic Maps SDK como único motor de mapas** (ADR 0009): mapa,
  busca offline, rota e navegação turn-by-turn via
  `OrganicMapsRuntime`/`OrganicMapsRoute`, regiões offline
  (`OrganicMapsRegions`), `OrganicMapsMapScreen`,
  `OrganicMapsRegionsScreen` e `OrganicMapsMiniMapCard`.
- `ScreenPowerReceiver` mantém GPS/sensores ligados durante a
  navegação consultando `OrganicMapsRoute.routeState`.
- Tela "Sobre" cita Organic Maps (MIT) e OSM (ODbL).

### Notas
- APK offline debug cai de ~551 MB para ~86 MB.
- Perda conhecida: TTS de manobras e serviço em foreground de
  navegação (não existem no SDK OM 0.3.1) — reavaliar no carro.

## [0.14.0] — 2026-12-07 — Etapa 14: Release e campo

### Adicionado
- **Regras R8 (14.2):** `app/proguard-rules.pro` documenta que os AARs
  de MapLibre 13.8, valhalla-mobile 0.6.6 e Ferrostar 0.59 já trazem
  regras de consumidor (JNI/UniFFI/Moshi) aplicadas automaticamente;
  mantém `LineNumberTable` para stack traces legíveis no crash-log.
  APKs release gerados: `app-{offline,online}-release-unsigned.apk`
  (~551 MB) — assinatura depende do keystore (🧑, ver manual).
- **Tela "Sobre" (14.3):** rota `about`, entrada no fim de
  Configurações — versão/build, estado e data do pacote de mapas e
  atribuições de licença (OSM/ODbL, Protomaps, MapLibre, Valhalla,
  Ferrostar, Noto Sans, valhalla-mobile).
- **`tools/install.sh` (14.4):** instalação/atualização idempotente —
  build release offline, `install -r`, `pm grant`, NotificationListener
  de mídia, role HOME e cópia opcional dos mapas (`--with-maps`).
- **`docs/manual-do-dono.md` (14.5):** instalação, atualização do app
  e dos mapas, recuperação do launcher original, exportação de logs
  e tabela de problemas comuns.

### Notas
- Assinatura do release (14.1), instalação na unidade (14.2), campo de
  2 semanas (14.6) e marcação `1.0.0` (14.7) são itens 🧑 pendentes.


## [0.13.0] — 2026-12-07 — Etapa 13: Personalização

### Adicionado
- **Cor de destaque (13.1):** paletas predefinidas + cor livre (sliders
  H/S/L) em Configurações; `ColorMath` (core:common, JVM puro, testado)
  garante contraste WCAG AA ≥4.5:1 ajustando a cor em HSL e escolhe
  on-color preto/branco; `CarLauncherTheme` deriva o esquema claro/escuro.
- **Papel de parede (13.2):** `WallpaperStore` reduz a imagem da galeria
  (SAF) para ≤1280 px e salva JPEG em `filesDir` — sem OOM com foto de
  12 MP; `WallpaperBackdrop` aplica a imagem com *dim* configurável
  (0–80%) atrás de toda a navegação.
- **Pacotes de ícones (13.3):** `AppFilterParser` (ADW/Nova/Lawnchair,
  testado) + `IconPackManager` enumeram apps com `appfilter.xml`
  (res/xml ou assets), resolvem drawable do pacote selecionado com
  fallback ao ícone original; seção "Pacote de ícones" em Configurações.
- **Fonte e ícones (13.4):** escala de fonte global 85–130% via
  `LocalDensity`; tamanho de ícones P/M/G na grade; unidades km/h↔mph e
  km↔milhas (`UnitsPreferences`).
- **Editor de cards (13.5):** botão "Restaurar padrão" no editor do
  dashboard (`DashboardPreferences.resetToDefault`).
- **Backup JSON (13.6):** `SettingsBackup` exporta/importa todas as
  preferências (tema, destaque, fonte, ícones, unidades, wallpaper-dim,
  pacote, auto-start, dashboard, ordenação, localização, navegação,
  roteamento, passageiro) via SAF; dados de uso (Room) ficam de fora —
  documentado.

### Notas
- Aplicação das unidades de velocidade/distância nas telas de
  navegação/mapa fica para polimento — prefs já persistem e o backup
  as cobre.


## [0.12.0] — 2026-12-07 — Etapa 12: Robustez veicular

### Adicionado
- **Ciclo de ignição (12.1):** `BootReceiver` em `ACTION_BOOT_COMPLETED`
  garante o HOME visível no boot (roms que atrasam o restore) —
  `RECEIVE_BOOT_COMPLETED` no manifest.
- **Início automático (12.2):** opção em Configurações → "Início
  automático" — abre um app escolhido (seletor com apps lançáveis) após
  atraso configurável de 5–120 s; `AutoStartPreferences` (DataStore) +
  `BootReceiver` com `goAsync`.
- **Energia de tela (12.3):** `ScreenPowerReceiver` para GPS/fonte de
  localização em `ACTION_SCREEN_OFF` — **exceto durante a navegação**
  (GPS continua para guiar; o serviço foreground mantém o processo).
  Nenhum wake lock fora da navegação.
- **Resiliência de dados (12.4):** checagem leve periódica do pacote de
  mapas (existência+tamanho de cada arquivo, a cada 6 h após 1 min) —
  detecta pack truncado/corrompido por mídia removida e marca
  `MapPackState.Corrupt`; `importFromDirectory` recusa importação sem
  espaço (necessário × 1,2).
- **Telemetria local de crashes (12.5):** `CrashLog` anexa cada crash
  não tratado em `filesDir/crash-log.txt` (rotacionado a 256 KB / 200
  entradas, 15 linhas de stack) — diagnóstico sem rede.
- **Watchdog de ANR (12.6):** `MainThreadWatchdog` bate sinal na main
  thread a cada 2 s; stall > 10 s registra no crash log (StrictMode em
  debug continua cobrindo o resto).
- **Dead-reckoning de GPS (12.7):** `DeadReckoning` (core:common, JVM
  puro, testado) projeta posição por até 8 s em túnel/ponte usando
  velocidade+rumo do último fix; `LauncherLocationProvider` emite
  posições projetadas a cada 500 ms após 3 s sem fix, com precisão
  degradando conforme o gap — a navegação não "voa" nem recalcula.
- **Volume da voz (12.8):** `NavigationPreferences.voiceVolumePercent`
  (10–100%, padrão 100) + slider em Configurações → Navegação;
  `NavigationController` aplica o percentual ao `STREAM_MUSIC` ao
  iniciar e restaura o volume anterior ao encerrar.

### Notas
- Proteção contra crash-loop já existia (`CrashGuard` + `CrashWindow`
  → modo de segurança); agora cada crash também grava stack no
  `crash-log.txt` local.
- Teste de estresse instrumentado (12.9, 50 ciclos) fica como item 🧑
  em `docs/testes-no-carro.md` — requer unidade/emulador Android.


## [0.11.0] — 2026-12-06 — Etapa 11: Integracao dashboard + mapa

### Adicionado
- **Mini-mapa** como card do dashboard (`DashboardCardId.MINIMAP`,
  configuravel no editor de cards): `MapView` pequeno sem gestos com
  posicao, puck rotacionado e rota ativa; toque abre a navegacao quando
  ha sessao ativa, senao o mapa em tela cheia (11.1).
- **Faixa de midia na navegacao** (`NavMediaStrip`): faixa atual +
  controles anterior/play-pausa/proxima sobre o mapa (11.2).
- Dashboard durante a navegacao mostra proxima manobra, ETA/distancia
  e limite de velocidade na faixa inferior do mini-mapa (11.3).
- `DashboardUiState` passa a carregar `position`/`bearingDeg` do ultimo
  fix para o mini-mapa.

### Decisoes
- Widgets flutuantes (`SYSTEM_ALERT_WINDOW`, 11.4) **adiados** — ADR
  `0007`; widgets de terceiros (11.5) seguem fora de escopo.


## [0.10.0] — 2026-12-06 — Etapa 10: Navegação turn-by-turn (Marco M2)

### Adicionado
- **Ferrostar 0.59.0** como motor de navegação (ADR `0006`): máquina de
  estados, map matching na rota, detecção de desvio com recálculo,
  instruções de voz/banner, serviço em primeiro plano e snapshot de
  retomada — tudo offline sobre o Valhalla local.
- `ValhallaOsrmRouteProvider : CustomRouteProvider` (`feature:navigation`):
  converte waypoints do Ferrostar em `LatLon`, chama
  `ValhallaRoutingEngine.routeOsrm()` (`routeRaw` com `"format":"osrm"`,
  `buildOsrm` no `ValhallaRequestFactory`) e parseia com
  `createRouteFromOsrmRoute` — as preferências de pedágio/terra são
  lidas a cada chamada, inclusive nos recálculos.
- `NavigationInstructionInjector`: injeta banner e voz **pt-BR** em cada
  `RouteStep` via `NavigationPhrases`/`ManeuverText` (core:common, JVM
  puro, testado) — o Valhalla local não narra pt-BR.
- `NavigationController` (Hilt singleton): dono do `FerrostarCore`,
  `FerrostarSessionBuilder` com `NavigationCache`, TTS pt-BR via
  `AndroidTtsObserver` (audio focus embutida, aviso quando a voz pt-BR
  não está instalada) e `NavigationLocationProvider` com
  `SimulatedLocationProvider` (warp 1×–10× pela preferência).
- `NavigationCacheStore : NavigationCache`: snapshot de sessão em
  `filesDir/navigation-session.bin` (sobrevive a reinício/ignição).
- `NavigationScreen` (rota `navigate`, entrada por "Iniciar navegação"
  no planejamento de rota): mapa com rota total + restante destacado,
  banner de manobra (ícone, distância, instrução), barra inferior com
  ETA/hora de chegada/distância/limite/velocidade, botão de visão geral,
  controles de voz/simulação/encerrar e cartões de calculando/
  recalculando/chegada/erro. Câmera heading-up com zoom por velocidade
  (`CameraPolicy`/`PuckAnimator` reutilizados).
- Retomada (10.10): `NavigationResumeHost` na HOME oferece "Retomar
  navegação?" quando há snapshot válido (rótulo do destino vem do
  `PendingDestinationStore`).
- Limite de velocidade (10.7): extraído das anotações OSRM do step;
  placa + velocidade atual, com alerta visual em vermelho quando há
  excesso — opção `speedWarningEnabled` em `NavigationPreferences`.
- `LauncherNotificationBuilder` + serviço `FerrostarForegroundService`
  no manifest do módulo; permissões `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_LOCATION` e `POST_NOTIFICATIONS` no app.
- Core library desugaring habilitado (`desugar_jdk_libs` 2.1.5) —
  exigência do AAR do Ferrostar.

### Notas
- `NavigationUiMapping`/`NavigationLocations`/`ManeuverText`/
  `ManeuverTextSpecial`/`NavigationOverlay`/`MapViewLifecycle` são
  divisões criadas para respeitar os limites do detekt.
- `PuckResources` do `feature:map` passou de `internal` para público
  (reuso pelo puck da navegação); `rememberMapViewWithLifecycle` virou
  composable compartilhado.
- Contorno para bug de const-eval do Kotlin 2.2 com `.toUShort()` em
  literais (receptor não-constante).
- Hilt `2.57.2` → `2.58`: o Ferrostar 0.59 foi compilado com Kotlin
  2.3 (metadata 2.3.0) e o `kotlin-metadata-jvm` do Hilt falhava no
  `hiltJavaCompile`. A 2.58 é a mais recente compatível com AGP 8
  (2.59+ exigem AGP 9). Como reforço, `kotlin-stdlib`/`coroutines`/
  `serialization` foram fixados nas versões do projeto via
  `resolutionStrategy.force` no `build.gradle.kts` raiz — necessário
  porque o compilador Kotlin 2.2 também não lê metadata 2.3.

## [0.9.0] — 2026-12-05 — Etapa 9: Busca e lugares

### Adicionado
- `QueryNormalizer` + `SearchQuery` (core:common, JVM puro): mesma
  normalização do indexador (`build_places_db.py`) — minúsculas, sem
  acentos, abreviações pt-BR expandidas — mais detecção de número de
  casa e referência rodoviária ("br 050" → `BR-50`) e montagem do MATCH
  FTS5 com prefixos `tok* AND tok*` (9.2).
- `SearchRanker` + `SearchCandidate` (core:common): ranking por
  correspondência textual (bm25 normalizado), proximidade da posição
  atual, importância e tipo; deduplicação de ruas em trechos (~2 km)
  (9.3).
- `FtsPlaceSearch : PlaceSearch` (`feature:search`): abre `places.db`
  **somente leitura** do pacote, mesma ordenação de referência do
  `verify_pack.py` (place/ → bm25 → importance), fallback sem número de
  casa marcando `isApproximate` ("posição aproximada", 9.4) e
  `reverse(point)` com caixas progressivas (~2/15/100 km) priorizando
  endereço > rua > lugar > poi (9.5).
- `SearchScreen` (rota `search`, entrada pelo ícone de busca na barra de
  status e pelo botão "Buscar aqui" no mapa com o ponto do toque longo):
  sugestões com debounce de 250 ms, resultados agrupados por tipo
  (cidades, ruas/rodovias, lugares, endereços), cartão de reverse
  geocoding, ação "Ir" → `PendingDestinationStore` → `route-plan` (9.6/9.7).
- Favoritos nomeados (Casa, Trabalho etc., com diálogo de rótulo) e
  recentes em Room — `saved_places`/`recent_places`, migração v2→v3
  (9.6).
- Bloqueio de teclado acima de ~10 km/h e opção "Modo passageiro" em
  Configurações → Busca que mantém o teclado bloqueado mesmo parado
  (9.6).

### Notas
- O `places.db` guarda nomes já normalizados (minúsculos, sem acentos) —
  a UI exibe o nome como indexado.
- `MapScreenActions`/`SearchResultsActions`/`RouteStores`/
  `SettingsPreferenceStores`/`SearchDataSource` são agregadores criados
  para respeitar os limites de parâmetros/funções do detekt.

## [0.8.0] — 2026-12-05 — Etapa 8: Roteamento offline

### Adicionado
- `ValhallaRoutingEngine : RoutingEngine` via `valhalla-mobile` 0.6.6
  (Valhalla 3.9.2 — mesma versão dos tiles do pacote, ADR 0005): ator
  nativo criado uma única vez fora da thread principal, `warmup()` em
  segundo plano e `isReady()` (8.1/8.7).
- `ValhallaRequestFactory`: JSON manual via `routeRaw` — `costing:auto`,
  `alternates` ≤ 2 (3 rotas no total), `language:pt-BR`, `units:km`,
  `shape_format:polyline6`, `directions_type:instructions` (8.2).
- Opções do usuário em Configurações → Roteamento: **evitar pedágio**
  (`use_tolls:0.0`) e **evitar estrada de terra** (`exclude_unpaved`,
  opção real do Valhalla 3.9.2 ausente do modelo Kotlin gerado) —
  `RoutingPreferences` em DataStore (8.3).
- `RouteResponseParser` + `PolylineCodec` (core:common, polyline6):
  geometria, manobras com índices por perna, totais por rota,
  `hasToll`, ids estáveis `alt-N`; alternativas com erro são
  descartadas (8.4).
- `RoutingFailure`/`RoutingException` em `core:model`: pacote ausente,
  motor não pronto, sem rota, fora de cobertura, timeout (60 s),
  OOM e desconhecido — mensagens pt-BR na UI (8.5).
- `RoutePlanScreen` (rota `route-plan`, entrada pelo botão de rota no
  mapa): toque longo define origem/destino (alternável), até 3
  alternativas em cores distintas com tempo/distância/pedágio,
  câmera enquadrando a rota e "Iniciar navegação" gravando a escolha
  em `PlannedRouteStore` para a Etapa 10 (8.6).
- Pré-aquecimento do motor no `Application.onCreate` (8.7).

### Corrigido
- `importFromDirectory` agora copia recursivamente — `fonts/` e
  `sprites/` do pacote estavam sendo ignorados na importação SAF,
  o que corromperia a verificação de checksums (bug da Etapa 7).

## [0.7.0] — 2026-12-05 — Etapa 7: Mapa offline

### Adicionado
- `feature:map` (novo módulo): `MapScreen` com `MapView` do MapLibre
  13.8 consumindo `brasil.pmtiles` via `pmtiles://file://` — zero rede
  (7.3/7.6).
- `MapStyleProvider`/`StyleTemplate`: `light.json`/`dark.json` do pacote
  com placeholders `{{PMTILES_URL}}`/`{{GLYPHS_URL}}`/`{{SPRITE_URL}}`
  resolvidos para `file://`; glyphs copiados para `filesDir/map-fonts/`
  sem espaços no font-stack (7.2).
- `MapLayers`/`MapPalette`: 18 camadas do basemap Protomaps (schema v4)
  com temas claro/escuro e rótulos `name:pt` → `name` → `name:en` (7.6).
- `core:common/map`: `PuckAnimator` (suavização exponencial τ=0,6 s,
  determinística) e `CameraPolicy` (zoom/pitch por velocidade e modo
  NORTH_UP/HEADING_UP, retomada de seguimento após 8 s) — JVM puro,
  testados (7.4/7.5).
- `MapViewModel` + `MapScreen`: puck com ícone rotacionado por cache de
  faixas de 10°, câmera seguindo o veículo a ~30 fps, alternância de modo
  de câmera, recentralizar, toque longo marcando ponto no mapa e
  indicador de velocidade/status GPS (7.4/7.5/7.7/7.9).
- `core:model`/`core:data`: `MapPackState.Verifying`, `MapPackRepository.
  packDir`/`verify()`/`importFromDirectory()` e `MapPackRepositoryImpl`
  com SHA-256 por arquivo, progresso e mutex (7.1).
- `MapPackScreen` (rota `maps`): status do pacote, progresso de
  importação/verificação e importação via seletor de pasta SAF
  (`OpenDocumentTree` + cópia para `cacheDir` → `importFromDirectory`)
  (7.1c).
- Rotas `map`/`maps`, botão de mapa na `StatusBar` e tema do mapa
  seguindo `ThemeViewModel` (claro/escuro/AUTO_SUNCALC) (7.6).

### Verificação
- `./gradlew build`, `ktlintCheck`, `detekt` e testes verdes
  (`PuckAnimatorTest` 7 cenários, `CameraPolicyTest` 5).
- ⚠️ MapLibre Android **13.8** tem API nova: anotações em
  `org.maplibre.android.annotations`, `Style` em `org.maplibre.android.
  maps`, `IconFactory` para ícones e `setMinZoom` — documentado no código.

### Pendente 🧑
- Renderização real do PMTiles/glyphs/sprites, desempenho do puck e
  câmera, e importação SAF de ~10 GB na unidade — itens em
  `docs/testes-no-carro.md` §Mapa.

## [Não lançado] — Etapa 6: Pipeline de dados (parcial 🧑)

### Adicionado
- `tools/data-pipeline/`: pipeline reproduzível do pacote offline do
  Brasil — `Dockerfile` (Valhalla **3.9.2** = submodule do
  `valhalla-mobile` 0.6.6, pmtiles CLI, osmium/pyosmium), `Makefile`
  (`download`, `valhalla`, `map`, `search`, `manifest`, `verify`,
  `all`, `install`), `pipeline.env` com versões/URLs fixadas.
- `scripts/download.sh`: extrato `brazil-latest.osm.pbf` do Geofabrik +
  arquivo `.meta` com data/Last-Modified/SHA-256 (6.2).
- `scripts/valhalla_tiles.sh`: `valhalla_build_config` +
  `valhalla_build_tiles` + `valhalla_build_extract` →
  `brasil.valhalla.tar` (arquivo único para `adb push`, ADR 0004).
- `scripts/map_assets.sh`: `pmtiles extract` do build diário Protomaps
  por bbox (lon −74,0 a −34,7; lat −34,0 a 5,4), glyphs Noto Sans
  (0–255), sprites e estilos `light.json`/`dark.json` com placeholders
  `{{PMTILES_URL}}`/`{{GLYPHS_URL}}`/`{{SPRITE_URL}}` (6.4/6.5).
- `scripts/build_places_db.py`: índice `places.db` SQLite+FTS5
  (`unicode61 remove_diacritics 2`) com localidades, ruas/rodovias,
  POIs e endereços; normalização pt-BR (minúsculas, sem acentos,
  abreviações) e peso de `importance` para ranking (6.6, R11).
- `scripts/make_manifest.py`: `manifest.json` com região, data do
  extrato, versões, bbox e SHA-256 de cada arquivo (6.7).
- `scripts/verify_pack.py`: confere checksums, 20 consultas ouro
  (`tests/golden_queries.json`), cabeçalho/bbox do PMTiles e rota de
  teste BH→Contagem via `valhalla_service` com `--valhalla` (6.8).
- `install_to_device.sh`: `adb push` do pacote para
  `/sdcard/Android/data/{APP_ID}/files/maps/brasil/` (6.9).
- `docs/data-pipeline.md`: medições reais (471 GB livres, Docker
  29.x/WSL2), requisitos (~50 GB, ≥16 GB RAM, ~3–8 h), procedimento de
  atualização e licenças (6.10).
- ADR `0004-pipeline-dados.md`: PMTiles extract vs. Planetiler e tiles
  Valhalla em arquivo único.

### Pacote gerado e verificado (2026-12-05)
- `pack/` completo: `brasil.pmtiles` **6,15 GB**, `brasil.valhalla.tar`
  **3,23 GB**, `places.db` **649 MB** (4.915.296 lugares), fonts/sprites/
  estilos — **10,04 GB** em 777 arquivos com `manifest.json`.
- `make verify` → **PASS**: checksums SHA-256, 20/20 consultas golden,
  header PMTiles v3. Rota Valhalla pulada (`valhalla_service` não é
  compilado) — coberta no teste na unidade.
- Incidentes resolvidos: Docker/WSL travado (`.wslconfig memory=26GB`),
  patch upstream p/ SIGSEGV no `enhance` do Valhalla
  (`patches/0001-graphenhancer-turnlanes-empty.patch`), API pyosmium 4.x
  do `NodeLocationsForWays`, CRLF via `.gitattributes`.
- `places.db`: 113.560 vias de classes não-navegáveis excluídas
  (`ROAD_SKIP_CLASSES`); ranking de referência (place/ → bm25 →
  importance) documentado para a busca da Etapa 7.

### Pendências 🧑
- `make install` na unidade e conferência de checksums no app
  (Etapa 7); rota de teste Valhalla na unidade.

## [0.5.0] — 2026-12-04 — Etapa 5: Dashboard, medidores e viagens

### Adicionado
- `core:common/trips/TripLogic`: máquina de estados pura da gravação de
  trajetos — inicia após ~5 s contínuos acima de ~5 km/h, encerra após
  ~5 min parado, com decimação por distância/tempo (5.4).
- `core:common/geo/GpxWriter`: exportação GPX 1.1 de trajetos (5.4).
- `core:common/sensors/SensorMath`: `LowPassFilter` (passa-baixa) e
  `CircularMean` (média circular de ângulos, com epsilon para vetores que
  se anulam) — base dos medidores (5.3).
- `core:model`: `DashboardCardId` (9 cards) e `AppThemeMode`
  (SYSTEM/LIGHT/DARK/AUTO_SUNCALC).
- `core:data`: Room v2 com `trips`/`track_points` (migração manual
  `MIGRATION_1_2`, `exportSchema`), `TripRepository` (lotes em transação),
  `DashboardPreferences` (ordem + cards desligados em DataStore),
  `AppearancePreferences` (tema) e `WeatherCache` (último clima + hora).
- `feature:dashboard` (novo módulo):
  - `SensorRepository` — bússola (rotation vector + média circular +
    declinação via `GeomagneticField`), inclinômetro (pitch/roll
    passa-baixa) e força G (linear acceleration, com fallback para
    acelerômetro bruto); `capabilities` para esconder o que o hardware
    não tiver (5.3).
  - `WeatherRepository` — Open-Meteo somente na variante `online`;
    cache em DataStore, timeout curto, nunca bloqueia a UI; offline nem
    declara INTERNET e o card não existe (5.7, RNF-01).
  - `TripRecorder` — alimenta o `TripLogic` com os fixes da fonte ativa e
    descarrega lotes para o Room a cada 10 s ou 50 pontos (5.4).
  - `DashboardViewModel`/`DashboardUiState` e `DashboardCardsSection` —
    fileira horizontal de cards abaixo da barra de status; GPS, sensores,
    gravação e clima só rodam entre `ON_START`/`ON_STOP` (5.1/5.8).
  - Cards: mídia (reuso do `MediaCard`), velocidade+GPS, relógio, viagem,
    clima, bússola, inclinômetro, força G e altitude — com editor de cards
    (ligar/desligar e reordenar, 5.5).
- `feature:settings`: seção "Aparência" (tema manual/automático por sol/
  sistema, 5.6) e "Viagens gravadas" (lista + exportação GPX via SAF, 5.4).
- `app`: `ThemeViewModel` resolve o tema — AUTO_SUNCALC usa `SunCalc`
  com a última posição conhecida (5.6).

### Alterado
- `LauncherScreen`: `MediaCard` solto substituído por
  `DashboardCardsSection` (a mídia virou um dos cards).
- `versionName` 0.4.0 → 0.5.0, `versionCode` 4 → 5.

### Testes
- `TripLogicTest` (início/fim por dwell, decimação), `GpxWriterTest` e
  `SensorMathTest` (passa-baixa e média circular, incluindo vetores
  opostos).

### Pendências 🧑
- Medidores estáveis na unidade, gravação de trajeto real (distância
  confere com odômetro ~3%), clima online e tema automático — itens em
  `docs/testes-no-carro.md` §Dashboard.

## [0.4.0] — 2026-12-04 — Etapa 4: Localização

### Adicionado
- `core:model`: `LocationSourceMode` (SYSTEM/REPLAY_GPX/SIMULATED_ROUTE),
  `GnssLocationSource` (satélites) e `start()`/`stop()` na interface
  `LocationSource` (RNF-06: GPS só roda quando alguém precisa).
- `core:common/geo/SunCalc`: nascer/pôr do sol offline pelo algoritmo NOAA
  (`sunTimesUtc`, `isDaylight`) — base do modo claro/escuro automático (4.6).
- `core:common/location`: `GpxParser` (GPX→`GpxFix`, XXE-safe),
  `TrackInterpolator` (avanço determinístico sobre polilinha) e
  `GeoFixSmoothing` (velocidade < ~2 km/h zerada, rumo só ≥ ~2 m/s,
  filtro de precisão configurável) — tarefas 4.2/4.3.
- `core:data`: `LocationPreferences` (modo, caminho GPX, velocidades de
  replay/simulação) e `LastLocationStore` (último fix em DataStore, 4.5).
- `core:location`: `SystemLocationSource` (LocationManager GPS a 1 s,
  `GnssStatus.Callback` para satélites, watchdog de 3 s → `GpsStatus.Stale`,
  suavização + persistência do último fix); `ReplayLocationSource`
  (GPX local ou `content://` do SAF, replay 1×–10×); `SimulatedRouteSource`
  + `SimulatedRouteFactory` (geometria de demonstração até a Etapa 10);
  `RoutedLocationSource` (ponto único de injeção que troca a fonte ativa
  via `flatMapLatest`) e módulo Hilt `LocationModule`.
- `core:location/ui`: `rememberLocationPermissionState` +
  `hasLocationPermission` (fluxo de permissão Compose, tarefa 4.4).
- `feature:settings`: seção "Localização" com status/botão de permissão,
  seleção de fonte, seletor SAF de GPX (com permissão persistida) e
  velocidades de replay (1×–10×) e rota simulada (km/h).

### Alterado
- `feature:settings` passou a depender de `core:location`; `core:location`
  ganhou Hilt, Compose e dependência de `core:data`.
- `versionName` 0.3.0 → 0.4.0, `versionCode` 3 → 4.

### Testes
- `SunCalcTest` (referência NOAA de 5 datas/locais do Brasil, tolerância
  de 3 min), `GpxParserTest`, `TrackInterpolatorTest` (determinismo,
  fim de trajeto, rumo por segmento) e `GeoFixSmoothingTest`.

### Pendências 🧑
- Nenhuma tela consome fixes ainda (velocímetro é Etapa 5); validar GPS
  real, replay e troca de fontes na unidade — ver
  `docs/testes-no-carro.md` §Localização.

## [0.3.0] — 2026-12-04 — Etapa 3: Mídia

### Adicionado
- `feature:media`: `MediaNotificationListener` (NotificationListenerService
  que só existe para liberar `MediaSessionManager.getActiveSessions`, tarefa
  3.1) declarado no manifest do módulo.
- `MediaSessionRegistry`: observa sessões ativas e callbacks de
  `MediaController` (metadata/estado), expondo `sessions` + `updates`.
- `MediaRepository`: regra de seleção de sessão ativa (toca > última que
  tocou > vazio), `MediaUiState` (PermissionMissing/Empty/Active),
  transporte play/pause/próxima/anterior/seek filtrado por
  `PlaybackState.getActions()` e `openSourceApp` (tarefas 3.2–3.4).
- Posição estimada sem polling: `playbackPositionMs` +
  `PlaybackPosition` em `core:common` (tarefa 3.5); UI avança a cada 500 ms.
- Capa com fallback `ALBUM_ART` → `ART` → `ART_URI`, reduzida a ≤ 512 px
  (`AlbumArtLoader`, tarefa 3.8).
- UI: `MediaCard` compacto (usado na `LauncherScreen`), `PlayerScreen`
  em tela cheia com seek, metadados e "abrir app de origem" (tarefa 3.6).
- Estado sem permissão com botão para
  `ACTION_NOTIFICATION_LISTENER_SETTINGS` + comando adb exato do componente
  (tarefa 3.7).
- `core:common/media`: `MediaPlayState`, `MediaSessionSnapshot`,
  `MediaSessionSelector` (função pura, testada em JVM).

### Alterado
- `feature:launcher` agora depende de `feature:media` e hospeda o `MediaCard`
  abaixo da barra de status; rota `player` adicionada ao `AppNavHost`.
- `feature:media` ganhou Hilt, lifecycle-compose e o serviço de listener;
  `feature:launcher` passou a depender dele para hospedar o `MediaCard`.
- `versionName` 0.2.0 → 0.3.0, `versionCode` 2 → 3.

### Testes
- `MediaSessionSelectorTest` (9 cenários: tocando/pausada/parada/erro,
  estabilidade com múltiplas sessões) e `PlaybackPositionTest` (avanço,
  velocidade, limites).

### Pendências 🧑
- Validar com apps reais (Bluetooth e local) na unidade — ver
  `docs/testes-no-carro.md`, seção Mídia.
- Risco R4 (tela de acesso a notificações na ROM) continua PENDENTE.

## [0.2.0] — 2026-12-04 — Etapa 2: Launcher base

### Adicionado
- `MainActivity` agora é HOME de verdade: intent-filter `MAIN`+`HOME`+`DEFAULT`
  (mais `LAUNCHER` para a gaveta), `<queries>` MAIN/LAUNCHER sem
  `QUERY_ALL_PACKAGES` (tarefa 2.1).
- `feature:launcher`: `LauncherRepository` (lista apps via `PackageManager`,
  callback `LauncherApps` para instalação/remoção, cache LRU de ícones,
  lançamento com `FLAG_ACTIVITY_NEW_TASK`), `LauncherViewModel` e
  `LauncherScreen` com grade responsiva (`GridCells.Adaptive`), busca sem
  acento, ordenação alfabética/mais usados/recentes, dock de favoritos,
  menu de pressão longa (dock/ocultar/info) e barra de status própria
  (hora 24h, Wi-Fi via `ConnectivityManager`, Bluetooth quando a permissão
  `BLUETOOTH_CONNECT` existir, volume −/+).
- `feature:settings`: tela de Configurações com ordem da grade e lista de
  apps ocultos com opção de reexibir.
- `core:data`: Room (`car_launcher.db`) com `favorite_apps`, `hidden_apps` e
  `app_usage`; `LauncherPreferences` em DataStore; módulo Hilt `DataModule`.
  Decisão em `docs/adr/0003` (uso próprio em vez de `UsageStatsManager`).
- Modo de segurança (RNF-02): `CrashGuard` registra crashes via
  `UncaughtExceptionHandler`; 3 crashes em 60 s abrem `SafetyScreen` com
  "Abrir launcher original" e "Tentar novamente" (`CrashWindow` em
  `core:common`).
- Estado restaurado após morte de processo: rota de navegação (Navigation
  Compose) e query de busca via `SavedStateHandle` (tarefa 2.9).
- Botão voltar consumido dentro do launcher (tarefa 2.7).
- `tools/emulator-setup.sh`: cria os 3 AVDs da matriz 5.4 (API 29,
  1280×720, 1024×600 e variante 2 GB RAM) + `docs/emulador.md` com o
  passo a passo de instalação, definição como HOME e GPS simulado.

### Alterado
- `core:common` agora depende de `core:model` (para `AppListSorter`).
- `PlaceholderScreen` removida; strings de placeholder saíram do app.
- `versionName` 0.1.0 → 0.2.0.

### Testes
- `AppListSorterTest` (filtro sem acento, 3 ordenações), `CrashWindowTest`
  (janela de 60 s/limite), `LauncherViewModelTest` (carga, filtro, launch).

## [0.1.0] — 2026-12-04 — Etapa 1: Fundação

### Adicionado
- Projeto Gradle multi-módulo (Kotlin DSL + version catalog) com os 14 módulos
  do plano: `app`, `core:{model,common,data,location,ui}`, `feature:{launcher,
  dashboard,media,map,routing,search,navigation,settings}`.
- Contratos em `core:model` (GeoFix, GpsStatus, LocationSource, RoutingEngine,
  PlaceSearch, MapPackRepository) + fakes de teste reutilizáveis.
- `core:common`: GeoMath, conversão de unidades, normalização de texto para busca.
- `core:ui`: tema Material 3 para carro (claro/escuro, tipografia grande) e
  componentes `CarCard`, `CarPrimaryButton`, `CarSecondaryButton`, `CarIconButton`
  com alvo mínimo de 56 dp.
- Flavors `offline` (sem `INTERNET`) e `online` (só clima); task
  `verifyOfflineManifest` garante RNF-01; `verifyNoTelemetry` garante RNF-05.
- ktlint, detekt, Kover, StrictMode (debug), CI GitHub Actions.
- `tools/device-probe.sh` (sonda ADB), `tools/data-pipeline/` (stub da Etapa 6).
- Docs: `device-profile.md` (assumido), `recuperacao.md`, `riscos.md`,
  `testes-no-carro.md`, `BLOQUEIOS.md`, ADRs 0001 e 0002.
