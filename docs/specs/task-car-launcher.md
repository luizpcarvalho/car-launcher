# Plano de Desenvolvimento — Launcher Automotivo Android com Navegação Offline (Brasil)

> **Versão do plano:** 1.0 · **Data:** 08/11/2026
> **Público:** agente de IA que escreve o código + dono do projeto (que executa os passos marcados com 🧑).
> **Referência de produto:** Mini AA Pro (https://miniaa.com), usado só como inspiração de funcionalidades. Não decompilar nem copiar código ou assets do app deles.

---

## 0. Como usar este documento

1. Leia as seções 1 a 5 **inteiras** antes de escrever qualquer código.
2. Execute as etapas da seção 7 **na ordem**. Cada etapa tem: Objetivo, Pré-requisitos, Tarefas, Entregáveis, Critérios de aceite, Testes e Armadilhas.
3. Uma etapa só termina quando **todos** os critérios de aceite e a Definition of Done (seção 5.3) estiverem cumpridos.
4. Legenda:
   - 🤖 o agente executa sozinho
   - 🧑 precisa do dono (hardware, carro, PC com Docker, decisões)
   - ⚠️ risco conhecido
   - 🔀 ponto de decisão (decision gate): registrar a decisão em `docs/adr/`
5. **Nunca confie nas versões de bibliotecas citadas aqui.** Elas foram observadas em novembro de 2026 e podem ter mudado. Sempre confira a versão estável mais recente e a documentação oficial antes de usar uma API.

---

## 1. Visão e escopo

### 1.1 Objetivo

Um app Android que funciona como **launcher padrão** da multimídia do carro e entrega:

- tela inicial estilo **dashboard** (mídia, clima, hora, viagem atual, mini-mapa);
- **grade de apps** e dock de favoritos;
- **mapa e navegação turn-by-turn 100% offline** para o Brasil;
- estabilidade de equipamento automotivo (liga e desliga com a ignição, sem travar).

### 1.2 Restrições definidas pelo dono

- Uso **pessoal**, em um único carro. Não será publicado em loja.
- Mapa: **somente Brasil**. Sem suporte a outras regiões.
- A navegação **não pode depender de internet** (nem de compartilhar a conexão do celular, para não drenar a bateria do celular).
- Sem contas, anúncios ou telemetria.
- Hardware-alvo: unidade 9" **TS18**, chipset **Unisoc UIS8581A** (8 núcleos), 4 GB de RAM, 64 GB de armazenamento. **Versão do Android e ABI efetiva (32 ou 64 bits) ainda são desconhecidas e serão descobertas na Etapa 0.**
- Os botões do volante já funcionam pelo sistema da unidade. O launcher **não deve interferir** neles.

### 1.3 Requisitos funcionais (RF)

| ID | Requisito |
|----|-----------|
| RF-01 | Ser selecionável como app Home padrão e permitir voltar ao launcher original com segurança |
| RF-02 | Grade de apps instalados, busca, até 4 apps favoritos na barra inferior, ocultar apps |
| RF-03 | Barra de status própria (hora, Wi-Fi/Bluetooth quando disponíveis, volume) |
| RF-04 | Card de mídia com título, artista, capa, progresso e controles de qualquer app de música |
| RF-05 | Hora e dados da viagem atual |
| RF-07 | Gravação automática de trajetos com exportação em GPX |
| RF-08 | Mapa vetorial offline do Brasil com modo claro/escuro, norte para cima e direção para cima com inclinação |
| RF-09 | Busca offline de endereços, ruas, cidades, bairros e pontos de interesse |
| RF-10 | Roteamento offline com até 3 rotas alternativas e opções (evitar pedágio, evitar estrada de terra) |
| RF-11 | Navegação turn-by-turn com voz em pt-BR, recálculo automático e limite de velocidade |
| RF-12 | Retomar a navegação após desligar e ligar a ignição |
| RF-13 | Personalização: cor de destaque, papel de parede e cards do dashboard |
| RF-14 | Card de clima sempre visível; no máximo uma campanha diária de atualização do cache (Open-Meteo + assentamentos OSM num raio de 300 km) iniciada se a primeira requisição começar nos primeiros 10 min após boot; campanha manual adicional 1x/dia; cache local reavaliado sem rede em hora, deslocamento > 5 km, transição dia/noite e inicializações |

### 1.4 Requisitos não funcionais (RNF)

- **RNF-01 Navegação offline:** mapas, busca e roteamento não dependem de rede. A única variante do app declara `INTERNET` exclusivamente para a atualização opcional do clima (campanha diária iniciada na janela de 10 min do boot ou manual); reavaliações do cache são sempre locais.
- **RNF-02 Estabilidade:** o launcher nunca pode deixar a unidade sem tela inicial. Deve existir modo de segurança (Etapa 2 e 12).
- **RNF-03 Desempenho (metas iniciais, calibrar na Etapa 0):** abertura a frio do launcher ≤ 2 s; mapa fluido (≥ 25 fps) em navegação; busca ≤ 300 ms; recálculo de rota urbana ≤ 3 s.
- **RNF-04 Segurança ao dirigir:** alvos de toque grandes (≥ 56 dp), alto contraste, nada que exija digitação em movimento.
- **RNF-05 Privacidade:** nenhum SDK de analytics, anúncios ou crash reporting remoto. Logs somente locais.
- **RNF-06 Energia:** sem wake locks fora da navegação ativa. Parar GPS e sensores quando a tela apagar.

### 1.5 Fora de escopo

Mão inglesa, múltiplas regiões, transporte público, trânsito em tempo real, Android Auto, iOS, câmera de ré/equalizador/MCU, alertas de radar, guia de faixa (lane guidance), loja ou distribuição pública.

---

## 2. Decisões técnicas

| Área | Escolha | Alternativa / fallback | Observação |
|------|---------|------------------------|------------|
| Linguagem e UI | Kotlin + Jetpack Compose (Material 3) | Views para a tela do mapa, se necessário | Landscape-first |
| SDK | `minSdk` a definir na Etapa 0 (provável 26), `compileSdk`/`targetSdk` recentes | — | A unidade pode rodar Android antigo |
| Arquitetura | MVVM + fluxo unidirecional, Coroutines/Flow, Hilt, Room, DataStore | — | Lógica pura em módulos JVM |
| Mapa | **MapLibre Native** (Android) | — | Renderiza tiles vetoriais |
| Tiles do mapa | **PMTiles** local (extrato do Brasil da base Protomaps) | Gerar `.mbtiles` com Planetiler | Arquivo único, fácil de copiar |
| Estilo do mapa | Estilo Protomaps (claro e escuro) com **fontes (glyphs) e sprites locais** | — | Sem nenhum recurso remoto |
| Roteamento | **Valhalla** via `io.github.rallista:valhalla-mobile` (Maven Central, MIT; v0.4.0 vista em nov/2026) | GraphHopper; BRouter | Ver risco R1 |
| Máquina de navegação | **Ferrostar** (SDK FOSS, núcleo em Rust, bindings Kotlin) | Máquina de estados própria | 🔀 decidir na Etapa 10 |
| Busca offline | SQLite **FTS5** gerado por pipeline a partir do OSM | Pelias/Photon (pesados demais) | Índice próprio |
| Voz | `TextToSpeech` do Android, pt-BR | Motor offline embarcado | Ver risco R3 |
| Mídia | `MediaSessionManager` + `NotificationListenerService` | — | Mesmo mecanismo do Mini AA |
| Clima | Open-Meteo (gratuita, sem chave) + assentamentos via Overpass/OSM; campanha diária na janela de 10 min do boot e manual 1x/dia | Sem atualização remota; card ainda mostra o cache | Uma campanha automática por dia; término após todos os lotes ou esgotar retentativas |
| Dados | Pipeline em PC (Docker) → `.pmtiles` + tiles Valhalla + `places.db` + `manifest.json` | — | Instalado via `adb push` ou importação USB |

**Referências de implementação para consultar (não copiar):**
- Cardinal Maps (e Foundation): usa Valhalla + Ferrostar + MapLibre + Room + Hilt em Kotlin/Compose.
- Roadstr (arquitetura em wiki no GitHub): MapLibre Native com PMTiles locais e Valhalla on-device.

---

## 3. Arquitetura

### 3.1 Módulos Gradle (enxuto de propósito)

```
:app                    # Application, Activity HOME, DI raiz, navegação entre telas
:core:model             # Data classes puras (JVM): GeoFix, Route, Maneuver, Place, MediaState...
:core:common            # Utilitários puros (JVM): normalização de texto, geo-math, Result
:core:data              # Room, DataStore, repositórios, MapPackRepository
:core:location          # LocationSource (sistema, replay, simulado), GpsStatus
:core:ui                # Tema, tokens de design, componentes grandes para carro
:feature:launcher       # Grade de apps, dock, barra de status
:feature:dashboard      # Cards, viagens e clima
:feature:media          # Listener de notificações, MediaRepository, UI do player
:feature:map            # MapLibre, estilos, câmera, puck animado
:feature:routing        # RoutingEngine (Valhalla), modelos de rota
:feature:search         # PlaceSearch (FTS5), favoritos, recentes
:feature:navigation     # Sessão de navegação, TTS, serviço em primeiro plano
:feature:settings       # Preferências, personalização, diagnóstico, sobre
tools/data-pipeline/    # Scripts (fora do Gradle): gera os pacotes de dados
docs/                   # ADRs, perfil do dispositivo, checklists, bloqueios
```

Regra: **módulos `core:model` e `core:common` não dependem de Android**, para rodar testes em JVM em segundos.

### 3.2 Contratos principais (criar primeiro, implementar depois)

```kotlin
data class GeoFix(
    val lat: Double, val lon: Double,
    val speedMps: Float?, val bearingDeg: Float?,
    val accuracyM: Float?, val altitudeM: Double?,
    val timeMs: Long,
)

enum class GpsStatus { PermissionMissing, ProviderDisabled, Acquiring, Ok, Stale }

interface LocationSource {
    val fixes: Flow<GeoFix>
    val status: Flow<GpsStatus>
}

interface RoutingEngine {
    suspend fun isReady(): Boolean
    suspend fun route(request: RouteRequest): Result<List<Route>>
}

interface PlaceSearch {
    suspend fun search(query: String, near: LatLon?, limit: Int = 20): List<Place>
    suspend fun reverse(point: LatLon): Place?
}

interface MapPackRepository {
    val state: StateFlow<MapPackState>   // Missing, Importing(progress), Ready(manifest), Corrupt(reason)
    suspend fun verify(): MapPackState
}
```

Todas as telas dependem de **interfaces**, nunca de implementações concretas. Isso permite testar com fontes de localização e rotas falsas.

### 3.3 Fluxo de dados da navegação

```
LocationSource ──► NavigationSession ◄── RoutingEngine (Valhalla)
                        │   ▲
                        │   └── PlaceSearch (destino)
                        ├──► MapScreen (rota, puck, câmera)
                        ├──► Banner de manobra + limite de velocidade
                        └──► TTS (instruções de voz, com ducking de áudio)
```

---

## 4. Regras de trabalho para o agente

> Dica ao dono: copie esta seção para o `AGENTS.md` (ou `CLAUDE.md`) na raiz do repositório.

1. **Verifique, não invente.** Antes de usar uma API ou biblioteca, leia a documentação da versão que você vai usar. Se não conseguir confirmar um nome de classe, parâmetro ou flag, escreva isso em `docs/adr/` e escolha a abordagem mais segura.
2. **Passos pequenos.** Um commit por tarefa, mensagem no padrão Conventional Commits (`feat:`, `fix:`, `test:`, `docs:`, `chore:`). Etapa concluída recebe a tag `etapa-N`.
3. **Teste antes de declarar pronto.** Rode build, lint, detekt e testes ao fim de cada tarefa. Cole o resultado resumido no relatório da etapa.
4. **Sem rede em tempo de execução**, exceto a variante `online` (clima). Proibido adicionar analytics, anúncios, Firebase Analytics, Crashlytics ou similares.
5. **Nunca fixe caminhos de arquivo.** Use `Context.getExternalFilesDir(null)` e derivados.
6. **Lógica pura fora do Android** (módulos JVM) para testar rápido.
7. **Strings de interface em `strings.xml` (pt-BR)**. Identificadores de código em inglês. Documentação em pt-BR.
8. **Se ficar bloqueado por mais de 2 tentativas**, registre em `docs/BLOQUEIOS.md` (o que tentou, logs, opções) e siga para uma tarefa independente.
9. **Tudo que exige o carro ou a unidade (🧑)** vira item em `docs/testes-no-carro.md` com passos claros. Não declare como validado o que só foi testado em emulador.
10. **O launcher nunca pode travar a unidade.** Qualquer mudança em ciclo de vida, Activity HOME ou serviços exige teste de recuperação.
11. **Licenças e atribuições:** a tela "Sobre" deve citar OpenStreetMap contributors (ODbL), Protomaps, MapLibre, Valhalla, Ferrostar (se usado) e as fontes tipográficas, cada uma com sua licença.
12. **Segurança ao dirigir:** alvos de toque ≥ 56 dp e alto contraste.
13. **Decisões em ADR curto** (`docs/adr/NNNN-titulo.md`: contexto, decisão, alternativas, consequências).

---

## 5. Qualidade (transversal a todas as etapas)

### 5.1 Ferramentas

- **ktlint** + **detekt** (formatação e análise estática), **Android Lint**.
- **JUnit** + **MockK** + **Turbine** (testes de Flow) para unidade.
- **Compose UI Test** para telas; **Robolectric** só onde compensar.
- **Kover** para cobertura: meta ≥ 80% na lógica pura (`core:*`, `RoutingEngine` mapeamentos, `NavigationSession`).
- **StrictMode** ligado em debug (detectar I/O na thread principal).
- **CI** (GitHub Actions ou equivalente): build, lint, detekt, testes de unidade em todo push.

### 5.2 Pirâmide de testes

1. **Unidade (maioria):** lógica pura, parsers, normalização de busca, máquina de navegação, ordenação de apps.
2. **Integração:** Room, FTS5 com banco de teste, `ValhallaRoutingEngine` com um mini-pacote de tiles de teste.
3. **Instrumentados/UI:** telas principais no emulador.
4. **Hardware (🧑):** checklist na unidade e no carro.

### 5.3 Definition of Done (por etapa)

- [ ] Todos os critérios de aceite da etapa cumpridos
- [ ] `./gradlew build` verde, sem warnings novos de lint/detekt
- [ ] Testes novos escritos e passando; cobertura da lógica pura não caiu
- [ ] Teste manual no emulador (perfis da 5.4) executado
- [ ] Itens 🧑 listados em `docs/testes-no-carro.md`
- [ ] Documentação e ADRs atualizados
- [ ] App instalado na unidade abre sem crash (quando houver acesso 🧑)
- [ ] Tag `etapa-N` criada

### 5.4 Matriz de dispositivos de teste

| Perfil | Uso |
|--------|-----|
| Emulador Android (API do dispositivo real), landscape 1280×720, densidade média | Desenvolvimento diário |
| Emulador landscape 1024×600 | Layout em tela menor |
| Emulador com 2 GB de RAM | Teste de pressão de memória |
| **Unidade TS18 real (🧑)** | Validação obrigatória ao fim de cada marco |

### 5.5 Observabilidade local

- Logs com Timber para arquivo rotativo (limite de tamanho), exportável pela tela de Diagnóstico.
- Tela de Diagnóstico: versão, pacote de mapas (data e checksum), status do GPS, satélites, memória, último crash, botão "exportar logs".

### 5.6 Git

- Branch `main` sempre verde. Trabalho em branches curtas por tarefa, merge por squash.
- Um arquivo `CHANGELOG.md` mantido pelo agente a cada etapa.

---

## 6. Roteiro (visão geral)

| Etapa | Nome | Resultado | Depende de | Esforço relativo |
|-------|------|-----------|------------|------------------|
| 0 | Reconhecimento e spikes de risco | Perfil do dispositivo + riscos validados | — | M |
| 1 | Fundação do projeto | Repo, módulos, CI, tema | 0 | M |
| 2 | Launcher base | Home padrão, grade de apps, dock | 1 | M |
| 3 | Mídia | Card e controles de música | 2 | M |
| 4 | Localização | GPS, replay | 1 | M |
| 5 | Dashboard e viagens | Tela inicial completa | 3, 4 | L |
| **M1** | **Marco 1: launcher + dashboard utilizável no carro** | | 0–5 | |
| 6 | Pipeline de dados (PC) | Pacote do Brasil + manifest | 0 | L |
| 7 | Mapa offline | Mapa fluido na unidade | 4, 6 | L |
| 8 | Roteamento offline | Rotas e alternativas | 6, 7 | L |
| 9 | Busca e lugares | Busca offline + favoritos | 6, 7 | L |
| 10 | Navegação turn-by-turn | Navegar de ponta a ponta | 8, 9 | XL |
| **M2** | **Marco 2: navegação offline completa** | | 6–10 | |
| 11 | Integração dashboard + mapa | Mini-mapa, split view, widgets | 5, 10 | M |
| 12 | Robustez veicular | ACC, recuperação, modo seguro | 10 | L |
| 13 | Personalização | Temas, papéis de parede, ícones | 5 | M |
| 14 | Release e campo | APK assinado, teste de 2 semanas | tudo | M |
| **M3** | **Marco 3: versão de uso diário** | | 11–14 | |

As Etapas 4, 6 e 3 podem andar em paralelo depois da Etapa 1 (a 6 é majoritariamente trabalho no PC do dono).

---

## 7. Etapas detalhadas

---

### Etapa 0 — Reconhecimento do dispositivo e spikes de risco

**Objetivo:** descobrir o que a unidade realmente é e provar, com protótipos descartáveis, que as peças mais arriscadas funcionam nela **antes** de investir no resto.

**Pré-requisitos:** 🧑 acesso ADB à unidade (opções de desenvolvedor, depuração USB ou Wi-Fi); PC com Android Studio, JDK 17 e Android SDK/NDK.

**Tarefas**

0.1 🧑 Ativar depuração ADB na unidade e conectar ao PC (`adb devices` deve listá-la).

0.2 🤖 Criar `tools/device-probe.sh` que coleta, via `adb shell`, e grava em `docs/device-profile.md`:
- Android e API: `getprop ro.build.version.release`, `getprop ro.build.version.sdk`
- ABIs: `getprop ro.product.cpu.abilist` ⚠️ muitas unidades têm userspace de **32 bits** mesmo com chip de 64 bits; isso afeta quais bibliotecas nativas serão carregadas
- Tela: `wm size`, `wm density`
- Memória e armazenamento: `head -3 /proc/meminfo`, `df -h /sdcard`
- Launcher atual: `cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME`
- Serviços do Google e TTS: `pm list packages | grep -i -E "gms|vending|tts"`, `settings get secure tts_default_synth`
- Sensores: `dumpsys sensorservice | head -80` (descobrir se há acelerômetro, giroscópio, magnetômetro, barômetro)
- GPS: `dumpsys location | head -80`
- Mídia: `dumpsys media_session | head -60`

0.3 🧑 Rodar o script e entregar a saída. Instalar um app de teste de GPS (ex.: GPS Test) e anotar: chega fix? taxa de atualização? precisa de céu aberto? A unidade usa módulo GPS externo?

0.4 🤖 Gerar `docs/device-profile.md` e **definir em ADR**: `minSdk`, ABIs que o app precisa suportar (`arm64-v8a`, e `armeabi-v7a` se necessário), resolução e densidade-alvo, quais medidores são possíveis.

0.5 🤖 **Spike S1 — launcher mínimo:** app com Activity `HOME` que mostra o perfil do dispositivo. Validar: instalar via `adb install`, definir como padrão, **voltar ao launcher original** (documentar os dois caminhos: configurações da unidade e `adb shell cmd package set-home-activity <componente>` se disponível). Registrar em `docs/recuperacao.md`.

0.6 🤖 **Spike S2 — roteamento (risco R1):** app de teste que carrega `valhalla-mobile` e calcula uma rota em uma região pequena. Para isso:
- 🧑 informar uma região de teste (cidade ou bbox onde o dono mais dirige);
- 🤖 gerar tiles Valhalla só dessa região (ver Etapa 6 para o método) e copiar com `adb push`;
- medir: tempo de inicialização, tempo de cálculo, uso de memória, se a biblioteca nativa carrega no ABI da unidade.

0.7 🤖 **Spike S3 — mapa (risco R2):** MapLibre Native desenhando um PMTiles local da mesma região, com glyphs locais. Medir fps e memória na unidade.

0.8 🤖 **Spike S4 — voz (risco R3):** falar "Siga em frente por quinhentos metros" em pt-BR com `TextToSpeech`. Verificar se há voz pt-BR instalada, latência e se o áudio sai pelo alto-falante certo e **abaixa** a música (audio focus).

0.9 🤖 **Spike S5 — mídia (risco R4):** `NotificationListenerService` + `MediaSessionManager` lendo o que toca no celular via Bluetooth e/ou em app instalado na unidade. Descobrir se a tela de "acesso às notificações" existe nesta ROM; senão, documentar `adb shell cmd notification allow_listener <pacote>/<classe>`.

0.10 🤖 **Spike S6 — localização simulada (risco R5):** confirmar se `LocationManager.addTestProvider` (app de localização simulada) funciona na unidade, para testar navegação parado na garagem. Se não, o `ReplayLocationSource` ficará só no emulador.

0.11 🤖 **Spike S7 — armazenamento:** validar que `adb push` para `/sdcard/Android/data/<pacote>/files/` funciona nesta versão de Android e medir a velocidade de cópia de um arquivo grande (≥ 1 GB).

**Entregáveis:** `docs/device-profile.md`, `docs/recuperacao.md`, `docs/riscos.md` (tabela R1–R5 com PASS/FAIL e medições), ADRs de SDK/ABI, código dos spikes em `spikes/` (descartável).

**Critérios de aceite**
- [ ] Perfil do dispositivo completo e ADR de `minSdk`/ABI escritos
- [ ] Cada spike S1–S7 marcado PASS ou FAIL com evidência (logs, números)
- [ ] 🔀 **Decision gate de roteamento:** se S2 falhar, avaliar nesta ordem e registrar ADR: (A) outra versão do `valhalla-mobile`; (B) compilar Valhalla com o NDK direto; (C) GraphHopper; (D) BRouter. Só prosseguir com o motor que passar.
- [ ] Procedimento de recuperação (voltar ao launcher original) validado na unidade

**Armadilhas**
- ABI de 32 bits: confirmar que **todas** as bibliotecas nativas (MapLibre, Valhalla, Ferrostar/Rust) têm build para a ABI da unidade.
- Algumas ROMs de unidade matam serviços em segundo plano agressivamente: anotar o comportamento.
- Não apagar nem desabilitar o launcher original da unidade.

---

### Etapa 1 — Fundação do projeto

**Objetivo:** repositório pronto, com módulos, tema, CI e qualidade automatizada, para que todas as etapas seguintes rodem em cima de uma base estável.

**Pré-requisitos:** Etapa 0 concluída (SDK e ABI definidos).

**Tarefas**
1.1 🧑 Escolher o `applicationId` (ex.: `app.meulauncher`). O agente registra em ADR e usa `{APP_ID}` nos documentos.
1.2 🤖 Criar projeto Gradle (Kotlin DSL) com **version catalog** (`gradle/libs.versions.toml`) e os módulos da seção 3.1 (vazios, compilando).
1.3 🤖 Configurar Compose, Hilt (com KSP), Room, DataStore, Coroutines, Timber, Turbine, MockK.
1.4 🤖 Criar `core:ui` com o **tema para carro**: tokens de cor (claro/escuro), tipografia grande, componentes base (`CarButton`, `CarCard`, `CarIconButton`) com alvo mínimo de 56 dp, e modo landscape-first.
1.5 🤖 Configurar ktlint, detekt, Kover, StrictMode (debug) e workflow de CI.
1.6 🤖 Declarar a única variante `online`, com `INTERNET` restrita à atualização opcional do clima durante a janela inicial do boot.
1.7 🤖 Criar `README.md`, `AGENTS.md` (com a seção 4), `CHANGELOG.md`, `docs/adr/0001-registro-de-decisoes.md`.
1.8 🤖 Interfaces da seção 3.2 em `core:model`/módulos corretos, com implementações falsas (fakes) para testes.

**Entregáveis:** repositório compilando, CI verde, app que abre uma tela "Olá" estilizada.

**Critérios de aceite**
- [ ] `./gradlew build` e CI verdes
- [ ] APK `online` instalado no emulador e na unidade (🧑) abre sem crash
- [ ] Qualquer dependência de analytics/ads falha o build (regra detekt/Gradle ou teste de dependências)

**Testes:** teste de unidade de exemplo em cada módulo; teste de manifest; screenshot ou UI test da tela inicial.

**Armadilhas:** não criar mais módulos do que os listados; não adicionar bibliotecas "por precaução".

---

### Etapa 2 — Launcher base

**Objetivo:** o app vira launcher padrão, lista e abre apps, e **nunca** deixa a unidade sem saída.

**Pré-requisitos:** Etapa 1.

**Tarefas**
2.1 🤖 `AndroidManifest`: `HomeActivity` com `intent-filter` (`MAIN`, `HOME`, `DEFAULT`), `launchMode="singleTask"`, orientação landscape, `<queries>` com intent `MAIN`/`LAUNCHER` (evita precisar de `QUERY_ALL_PACKAGES`).
2.2 🤖 `AppRepository`: lista apps lançáveis via `PackageManager`/`LauncherApps`; escuta instalação e remoção (`LauncherApps.Callback`); exclui o próprio app; carrega ícones com cache (LRU) fora da thread principal.
2.3 🤖 Grade de apps responsiva (colunas por largura), ícones grandes, busca por nome, ordenação (alfabética, mais usados, recentes).
2.4 🤖 Dock de favoritos (Room), menu de pressão longa (favoritar, ocultar, informações do app), lista de apps ocultos em Configurações.
2.5 🤖 Lançar apps com `startActivity` + `FLAG_ACTIVITY_NEW_TASK`; tratar `ActivityNotFoundException`.
2.6 🤖 Barra de status própria: hora (24h), Wi-Fi e Bluetooth quando existirem (permissões opcionais), volume com botões grandes.
2.7 🤖 Comportamento do botão Home: dentro do launcher volta ao dashboard/início; **Back não sai do launcher**.
2.8 🤖 **Modo de segurança:** contador de crashes persistido (ex.: 3 crashes em 60 s) → no próximo start, mostrar tela mínima com botão "Abrir launcher original" e desabilitar módulos opcionais. Documentar em `docs/recuperacao.md`.
2.9 🤖 Restaurar estado após morte do processo (última tela, scroll do app grid).

**Entregáveis:** launcher funcional (sem dashboard ainda), tela de configurações básica (DataStore), `docs/recuperacao.md` atualizado.

**Critérios de aceite**
- [ ] Definido como padrão na unidade (🧑) e Home leva ao launcher
- [ ] Instalar e desinstalar um app atualiza a grade sem reiniciar
- [ ] Abertura a frio ≤ 2 s na unidade (meta; registrar medição)
- [ ] Forçar crash em debug 3× aciona o modo de segurança e permite abrir o launcher original
- [ ] Nenhuma operação de I/O na thread principal (StrictMode limpo)

**Testes:** unidade (ordenação, filtro, favoritos), instrumentado (lista de apps, abrir app), manual na unidade (🧑).

**Armadilhas:** unidades podem ter apps que não aparecem no `LAUNCHER` normal (ex.: configurações do fabricante); permitir adicionar atalho manual por pacote. Nunca interceptar teclas físicas/volante.

---

### Etapa 3 — Mídia

**Objetivo:** card e tela de player que mostram e controlam o que estiver tocando em qualquer app.

**Pré-requisitos:** Etapa 2 (spike S5 da Etapa 0 em PASS).

**Tarefas**
3.1 🤖 `MediaNotificationListener : NotificationListenerService` (existe para conceder acesso; não precisa processar notificações).
3.2 🤖 `MediaRepository` com `MediaSessionManager.getActiveSessions(ComponentName)` e `OnActiveSessionsChangedListener`. Expor `StateFlow<MediaUiState>`: pacote de origem, título, artista, álbum, capa (`Bitmap` reduzido), posição, duração, estado, ações disponíveis.
3.3 🤖 Regra de escolha da sessão ativa: preferir a que está **tocando**; se nenhuma, a última que tocou; se não houver, estado vazio.
3.4 🤖 Controles via `MediaController.TransportControls` (play, pause, anterior, próximo, seek). Esconder/desabilitar botões que as `PlaybackState.getActions()` não suportam.
3.5 🤖 Progresso sem polling pesado: calcular a posição a partir de `PlaybackState.position`, `lastPositionUpdateTime` e `playbackSpeed`.
3.6 🤖 UI do card (compacto) e tela cheia do player; toque na capa abre o app de origem.
3.7 🤖 Estado "sem permissão": card explicativo com botão para `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS` e, se a tela não existir, instruções do comando `adb shell cmd notification allow_listener {APP_ID}/<classe>`.
3.8 🤖 Cuidado com memória: redimensionar capa (ex.: máx. 512 px) e liberar ao trocar de faixa.

**Entregáveis:** `feature:media` completo, card reutilizável pelo dashboard.

**Critérios de aceite**
- [ ] Reconhece Spotify/YouTube Music/players locais e música via Bluetooth (🧑, conforme disponível)
- [ ] Play/pause/próxima/anterior funcionam
- [ ] Barra de progresso correta e sem salto ao pausar/retomar
- [ ] Sem crash com metadados nulos, sessão destruída ou capa gigante

**Testes:** unidade da regra de seleção de sessão (com sessões falsas); instrumentado com `MediaSession` criada no teste; manual com 2+ apps tocando.

**Armadilhas:** a capa pode vir de `ALBUM_ART`, `ART` ou `ART_URI`; tratar as três. Alguns apps só publicam sessão depois de tocar.

---

### Etapa 4 — Localização

**Objetivo:** fonte de localização confiável, testável e substituível por replay/simulação.

**Pré-requisitos:** Etapa 1 (spikes S6 e GPS da Etapa 0 avaliados).

**Tarefas**
4.1 🤖 `SystemLocationSource` com `LocationManager` (provider GPS, intervalo de 1 s), publicando `GeoFix` e `GpsStatus` (usar `GnssStatus.Callback` para contar satélites).
4.2 🤖 `ReplayLocationSource` (lê arquivo GPX, velocidade 1×–10×) e `SimulatedRouteSource` (percorre a geometria de uma rota). Ambos selecionáveis em Diagnóstico (somente em debug ou com chave nas configurações).
4.3 🤖 Suavização: velocidade zerada abaixo de ~2 km/h; rumo (bearing) só válido acima de ~2 m/s; descarte de fixes com precisão ruim (limiar configurável).
4.4 🤖 Fluxo de permissões em Compose com telas explicativas; documentar `adb shell pm grant {APP_ID} android.permission.ACCESS_FINE_LOCATION` para ROMs com diálogo bugado.
4.5 🤖 Persistir a última posição conhecida (DataStore) para câmera inicial do mapa e cálculo do modo noturno.
4.6 🤖 `SunCalc` em Kotlin puro (algoritmo NOAA) para nascer/pôr do sol offline, usado pelo modo claro/escuro automático.
4.7 🤖 Conversões de unidade (km/h, mph, m/ft) em `core:common`.

**Critérios de aceite**
- [ ] Velocímetro estável: sem oscilação parado; atraso < 1,5 s ao acelerar
- [ ] Replay de um GPX reproduz a mesma sequência de estados em testes (determinístico)
- [ ] `GpsStatus.Stale` aparece quando fixes param por > 3 s (túnel)
- [ ] `SunCalc` confere com tabela de referência de 5 datas/locais do Brasil (tolerância de minutos)

**Testes:** unidade (suavização, SunCalc, conversões, replay), instrumentado com provider de teste, manual na unidade (🧑).

**Armadilhas:** unidades com GPS externo podem demorar a primeira fix; mostrar status claro ("Procurando satélites…") em vez de velocidade 0 enganosa.

---

### Etapa 5 — Dashboard, viagens e clima

**Objetivo:** tela inicial utilizável no carro: o **Marco M1**.

**Pré-requisitos:** Etapas 3 e 4.

**Tarefas**
5.1 🤖 Layout em grade de cards, landscape-first, usando classes de tamanho de janela (1024×600 e 1280×720 como alvos). Esboço:

```
┌──────────────────────────────────────────────────────┐
│ barra de status (hora · wi-fi · bt · volume)         │
├───────────────┬───────────────────┬──────────────────┤
│  Mídia        │  Velocidade       │  Clima/Hora      │
│  (capa +      │  (GPS, limite     │  (se disponível) │
│   controles)  │   quando houver)  │  Viagem atual    │
├───────────────┴───────────────────┴──────────────────┤
│ dock de favoritos          [grade de apps]           │
└──────────────────────────────────────────────────────┘
```

5.2 🤖 Cards: `MediaCard`, `ClockCard`, `TripCard` e `WeatherCard` sempre visível, com campanha diária de atualização do cache iniciada na janela de até dez minutos após boot.
5.4 🤖 **Gravação de trajetos:** Room (`trips`, `track_points`); início automático ao passar de ~5 km/h por N segundos; fim após ~5 min parado; gravação em lote e com decimação (por distância/tempo mínimos); lista de viagens; **exportação GPX** para pasta escolhida pelo usuário (SAF).
5.5 🤖 Editor de cards (ligar/desligar e reordenar) salvo em DataStore.
5.6 🤖 Tema claro/escuro: manual, automático por `SunCalc`, ou seguir a unidade.
5.7 🤖 Clima: Open-Meteo horário (7 dias) + cidades OSM até 300 km; campanha diária reservada antes da primeira chamada, iniciada só se a primeira requisição começar nos 10 min após boot e podendo concluir depois; falhas preservam cache anterior e não liberam nova campanha no dia.

**Entregáveis:** dashboard completo, `feature:dashboard` testado, `docs/testes-no-carro.md` com roteiro do Marco 1.

**Critérios de aceite**
- [ ] Dashboard abre em ≤ 2 s e mantém ≥ 30 fps ao rolar/animar na unidade
- [ ] Viagem gravada em um trajeto real (🧑) abre no visualizador de GPX de referência e a distância bate com o odômetro dentro de ~3%
- [ ] Variante única `online`; navegação e mapa continuam sem depender de rede

**Testes:** unidade (decimação, início/fim de viagem, formatação), Compose UI (cards), manual no carro (🧑).

**Armadilhas:** gravar ponto a cada fix enche o banco; usar decimação e transações em lote. Sensores de unidades baratas são ruidosos: filtrar (média móvel/passa-baixa).

> **🏁 Marco M1:** instalar no carro, usar uma semana como launcher e anotar problemas em `docs/testes-no-carro.md` antes de seguir.

---

### Etapa 6 — Pipeline de dados (executado no PC)

**Objetivo:** gerar, de forma **reproduzível**, o pacote offline do Brasil: mapa, tiles de roteamento, índice de busca e manifesto.

**Pré-requisitos:** Etapa 0 (versão do Valhalla do `valhalla-mobile` e ABI conhecidos). 🧑 PC Linux, macOS ou Windows com WSL2, com Docker, bastante RAM e disco (**o agente deve medir e documentar os requisitos reais**; como ponto de partida, prever dezenas de GB livres).

**Tarefas**
6.1 🤖 Criar `tools/data-pipeline/` com `Dockerfile`(s), `Makefile` (alvos `download`, `valhalla`, `map`, `search`, `manifest`, `verify`, `all`) e `README.md` com o passo a passo para o dono.
6.2 🤖 **Download do OSM:** `brazil-latest.osm.pbf` do Geofabrik (confirmar a URL atual em download.geofabrik.de/south-america/brazil.html). Gravar data do extrato.
6.3 🤖 **Tiles de roteamento (Valhalla):**
- ⚠️ **Fixar no Docker a mesma versão/commit do Valhalla usado pelo fork do `valhalla-mobile`.** Tiles gerados por versão diferente podem não carregar. Documentar a versão em `manifest.json`.
- Gerar config e tiles com as ferramentas do Valhalla (`valhalla_build_config`, `valhalla_build_tiles`; confirmar flags na documentação da versão fixada). Registrar os comandos exatos em `tools/data-pipeline/README.md`.
- 🔀 Avaliar diretório de tiles **vs.** arquivo único (`tile_extract`/tar, via `valhalla_build_extract`), conforme o que o `valhalla-mobile` suportar. Preferir arquivo único: `adb push` de milhares de arquivos é lento.
6.4 🤖 **Mapa vetorial:** gerar `brasil.pmtiles` com `pmtiles extract` a partir de uma build diária do Protomaps usando bbox aproximado do Brasil (lon −74,0 a −34,7; lat −34,0 a 5,4; o agente valida a cobertura, incluindo ilhas). Alternativa: Planetiler com o `.osm.pbf` do passo 6.2 (🔀 registrar a escolha em ADR, considerando tamanho e esquema de camadas).
6.5 🤖 **Assets do estilo:** gerar glyphs (PBF de fontes com licença livre, ex.: Noto Sans) e sprites; estilos `light.json` e `dark.json` a partir dos temas Protomaps, com **placeholders** para URLs (`{{PMTILES_URL}}`, `{{GLYPHS_URL}}`, `{{SPRITE_URL}}`).
6.6 🤖 **Índice de busca (`places.db`, SQLite + FTS5):** script (osmium/pyosmium) que extrai:
- localidades (`place=*`: cidade, vila, bairro, subúrbio) com população quando houver;
- ruas e rodovias nomeadas (agrupadas por nome + município), incluindo referências como `BR-050`, `MG-190`;
- POIs relevantes (combustível, comércio, saúde, alimentação, turismo, serviços);
- endereços com `addr:housenumber` quando existirem.
Normalizar na indexação: minúsculas, sem acentos, expansão de abreviações comuns no Brasil (`av`, `r`, `rod`, `pça`, `dr` etc.). Guardar coordenadas e uma "importância" para ranking. Medir o tamanho final e filtrar categorias se passar de ~1 GB.
6.7 🤖 **`manifest.json`:** nome da região, data do extrato OSM, versão do Valhalla, versão do esquema do índice, bbox, e para cada arquivo: caminho, tamanho e **SHA-256**.
6.8 🤖 **`verify_pack.py`:** confere checksums; roda consultas de teste no `places.db`; abre o PMTiles e valida cabeçalho e bbox; se a ferramenta do Valhalla estiver disponível, calcula uma rota de teste.
6.9 🤖 **Instalação na unidade:** script `install_to_device.sh`: `adb shell mkdir -p` e `adb push` para `/sdcard/Android/data/{APP_ID}/files/maps/brasil/`, com verificação ao final. 🧑 Alternativa: copiar para pendrive e usar a importação por pasta do app (Etapa 7).
6.10 🤖 Documentar o **procedimento de atualização** (repetir `make all` a cada 3–6 meses) e atribuição de licenças dos dados.

**Entregáveis:** pipeline reproduzível, pacote do Brasil gerado e verificado, `docs/data-pipeline.md`.

**Critérios de aceite**
- [ ] `make all` gera os arquivos do pacote a partir do zero em máquina limpa, sem passos manuais ocultos
- [ ] `verify_pack.py` passa
- [ ] Pacote instalado na unidade (🧑) com checksums conferidos
- [ ] Versão do Valhalla do pipeline == versão do `valhalla-mobile` (verificada por script)
- [ ] Tamanho total cabe com folga nos 64 GB da unidade; números reais registrados

**Testes:** `verify_pack.py` como teste; 20 consultas de busca "ouro" (arquivo `tests/golden_queries.json`) com resultados esperados; rota de teste.

**Armadilhas:** o Geofabrik muda formatos/URLs raramente, mas confira; endereços com número são **esparsos** no OSM brasileiro, então a busca precisa funcionar bem com rua + cidade. Nunca versionar os arquivos grandes no Git.

---

### Etapa 7 — Mapa offline

**Objetivo:** mapa do Brasil fluido na unidade, com puck suave, câmera de navegação e modo claro/escuro.

**Pré-requisitos:** Etapas 4 e 6 (spike S3 em PASS).

**Tarefas**
7.1 🤖 `MapPackRepository`: localiza o pacote em `getExternalFilesDir(null)/maps/brasil/`, lê `manifest.json`, valida checksums em segundo plano (com progresso) e expõe `MapPackState`. Tela "Mapas" com versão/data, espaço usado e botão **importar de pasta** (SAF) com cópia e verificação.
7.2 🤖 `MapStyleProvider`: carrega `light.json`/`dark.json`, substitui placeholders por URLs locais e entrega ao MapLibre (`pmtiles://` apontando para o arquivo; **confirmar a sintaxe e a versão mínima do MapLibre Native com suporte a PMTiles**; para glyphs/sprites, usar `asset://` ou `file://`, o que a versão aceitar).
7.3 🤖 `MapScreen` em Compose (via `AndroidView` com `MapView`, ou o wrapper oficial de MapLibre para Compose, se estável: 🔀 ADR). Gerenciar o ciclo de vida do `MapView` corretamente (`onStart/onStop/onDestroy`).
7.4 🤖 **Puck animado:** interpolar entre fixes do GPS para movimento contínuo (≈30–60 fps), com rumo suavizado. Classe `PuckAnimator` com lógica pura testável.
7.5 🤖 **Câmera:** modos *norte para cima* e *direção para cima* (inclinação ~45–60°), zoom dependente da velocidade, botão "recentrar", gesto de arrastar desliga o seguimento, retorno automático após alguns segundos.
7.6 🤖 Troca claro/escuro sem reiniciar o mapa (reaplicar estilo preservando a câmera).
7.7 🤖 Camadas auxiliares (fonte GeoJSON): rota, marcador de destino, favoritos.
7.8 🤖 Gestão de memória: limitar zoom máximo ao necessário, limpar caches ao ir para segundo plano, não manter dois `MapView` ativos.
7.9 🤖 Toque longo no mapa: selecionar ponto (para destino, Etapa 9).

**Critérios de aceite**
- [ ] Mapa abre offline em ≤ 3 s na unidade; sem requisições de rede (verificar em teste/StrictMode e na variante sem `INTERNET`)
- [ ] ≥ 25 fps ao navegar/arrastar em zoom urbano (medição registrada)
- [ ] Alterna claro/escuro sem perder posição
- [ ] Sem vazamento de memória após 20 entradas/saídas da tela do mapa (LeakCanary em debug)
- [ ] Pacote ausente/corrompido mostra tela de erro clara com instruções, nunca crash

**Testes:** unidade (`PuckAnimator`, lógica de câmera, substituição de placeholders), instrumentado (carregar estilo com pacote de teste pequeno), manual na unidade (🧑).

**Armadilhas:** o mapa não pode tentar baixar fontes/sprites da internet (tudo local). Em pacote corrompido, o erro do MapLibre pode ser silencioso: validar antes de carregar.

---

### Etapa 8 — Roteamento offline

**Objetivo:** calcular rotas (com alternativas e preferências) totalmente no aparelho.

**Pré-requisitos:** Etapas 6 e 7 (spike S2 em PASS).

**Tarefas**
8.1 🤖 `ValhallaRoutingEngine : RoutingEngine` usando `valhalla-mobile`: gerar o `valhalla.json` pelo código com caminhos derivados do `Context`, inicializar o ator **fora da thread principal** (carregamento pode ser lento) e expor `isReady()`.
8.2 🤖 Montar a requisição (conferir parâmetros na documentação da versão usada): `costing: auto`, `alternates` (até 3 rotas no total), idioma `pt-BR` nas instruções (**confirmar que o Valhalla da versão tem locale pt-BR**), unidades em quilômetros.
8.3 🤖 Opções do usuário em Configurações: **evitar pedágio** e **evitar estrada de terra** (ex.: `use_tolls`, `exclude_unpaved`; confirmar nomes na documentação). No Brasil, estrada de terra é relevante.
8.4 🤖 Parser da resposta: decodificar geometria (polyline com a precisão do Valhalla; confirmar 6 casas), manobras, distância e tempo por trecho e totais, e um id estável por alternativa. Modelos em `core:model`.
8.5 🤖 Tratamento de erros: destino fora da cobertura, sem rota, pacote ausente, falta de memória, cancelamento (coroutine cancelável), timeout. Mensagens amigáveis em pt-BR.
8.6 🤖 Tela de **planejamento de rota**: três alternativas com tempo/distância/pedágio estimado, desenhadas no mapa em cores distintas; escolher e iniciar (a navegação é a Etapa 10).
8.7 🤖 Pré-aquecimento: inicializar o motor assim que o app abre (em segundo plano) para o primeiro cálculo ser rápido.

**Critérios de aceite**
- [ ] Rota urbana calculada em ≤ 3 s e rota interestadual longa em tempo aceitável (medir e registrar; meta inicial ≤ 10 s)
- [ ] 5 rotas "ouro" (origem/destino conhecidos, referência de distância e tempo obtida pelo dono) ficam dentro de ±5% de distância e ±15% de tempo
- [ ] Alternativas realmente diferentes entre si
- [ ] Erros produzem mensagem clara e o app continua estável
- [ ] Uso de memória do processo durante cálculo longo dentro do orçamento (medir; sem OOM)

**Testes:** unidade (parser com respostas gravadas em `fixtures/`), integração (rota real com mini-pacote de teste no emulador, se a ABI permitir), manual (🧑) comparando com rotas conhecidas.

**Armadilhas:** compatibilidade de versão entre tiles e biblioteca (ver Etapa 6); rotas intermunicipais longas podem consumir bastante memória (monitorar); geometria precisa ser decodificada com a precisão correta ou a rota "voa".

---

### Etapa 9 — Busca e lugares

**Objetivo:** achar destinos offline de forma rápida e tolerante a erros de digitação e abreviações.

**Pré-requisitos:** Etapas 6 e 7.

**Tarefas**
9.1 🤖 `FtsPlaceSearch : PlaceSearch` sobre `places.db` (FTS5), abrindo o banco **somente leitura** a partir do pacote.
9.2 🤖 `QueryNormalizer` (módulo puro): minúsculas, remoção de acentos, expansão de abreviações, tokenização, detecção de número de casa ("rua x 123"), reconhecimento de rodovias ("br 050" → `BR-050`).
9.3 🤖 **Ranking:** combinação de correspondência textual (prefixo > termo inteiro > parcial), proximidade da posição atual, importância (população/tipo) e tipo de resultado. Resultados agrupados (cidades, ruas, lugares).
9.4 🤖 Endereço com número: se o OSM não tiver o número, resolver para a rua e avisar "posição aproximada".
9.5 🤖 `reverse(point)`: rua/lugar mais próximo para toque longo no mapa.
9.6 🤖 UI: campo de busca + lista, **sugestões enquanto digita (debounce curto)**, favoritos (Casa, Trabalho, outros) e recentes em Room.
9.7 🤖 Ação "Ir" leva ao planejamento de rota da Etapa 8.

**Critérios de aceite**
- [ ] Os 20 resultados ouro (`golden_queries.json`) aparecem entre os 3 primeiros
- [ ] Busca ≤ 300 ms no banco completo na unidade (medir)
- [ ] Digitar "av brasil", "avenida brasil" e "Av. Brasíl" produz resultados equivalentes
- [ ] Teclado bloqueado acima de ~10 km/h, com opção de passageiro

**Testes:** unidade do normalizador (muitos casos), integração do FTS com banco de teste, teste de desempenho em dispositivo.

**Armadilhas:** FTS5 com acentos: normalizar **no índice e na consulta** da mesma forma. Resultados duplicados (mesma rua em vários trechos): agrupar por nome + município.

---

### Etapa 10 — Navegação turn-by-turn

**Objetivo:** navegar de ponta a ponta, offline, com voz, recálculo e retomada: o núcleo do **Marco M2**.

**Pré-requisitos:** Etapas 8 e 9 (spike S4 de voz em PASS).

**Tarefas**
10.1 🔀 **Decision gate — Ferrostar vs. máquina própria.** Avaliar o Ferrostar (documentação Android e exemplos): precisa (a) compilar para o `minSdk` e a ABI da unidade, (b) aceitar **provedor de rota offline próprio**, (c) oferecer detecção de saída de rota e instruções de voz/banner. Se sim, escrever um adaptador `ValhallaMobileRouteProvider` (conferir o formato de requisição/resposta que o provedor Valhalla do Ferrostar espera, inclusive OSRM com instruções de banner/voz, e reproduzi-lo no motor local). Se não, implementar `NavigationSession` própria seguindo 10.2–10.6. Registrar ADR.
10.2 🤖 **`NavigationSession`** (lógica pura, testável): estados `Idle → Previewing → Navigating → Rerouting → Arrived`; entradas: `GeoFix` e `Route`; saídas: `NavigationState` (manobra atual, distância até a manobra, próxima manobra, distância/tempo restantes, limite de velocidade, progresso na geometria).
10.3 🤖 **Map matching leve:** projetar o fix na polilinha da rota e usar o ponto projetado como posição; avançar o índice somente para frente; tolerar ruído de GPS.
10.4 🤖 **Saída de rota:** distância > ~30–50 m por N fixes consecutivos **e** rumo divergente → `Rerouting`: recalcular da posição atual (usando o rumo para evitar retorno impossível), com debounce e aviso "recalculando".
10.5 🤖 **Instruções de voz:** gatilhos por distância dependentes da velocidade (aviso antecipado + aviso imediato), usando as frases pt-BR do Valhalla ou geradas por `NavigationPhrases` próprias. `TextToSpeech` pt-BR com **audio focus** (`USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`, `CONTENT_TYPE_SPEECH`, `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) para abaixar a música e voltar ao volume depois. Fila anti-repetição. Opção de silenciar/ajustar volume da voz.
10.6 🤖 **Chegada:** detectar chegada (≈ 30 m do destino ou fim da rota) e encerrar com aviso.
10.7 🤖 **Limite de velocidade:** descobrir (ADR) a melhor fonte no Valhalla (anotações na rota, ou atributos das arestas por map matching, se o `valhalla-mobile` expuser). Exibir placa e alerta visual de excesso (configurável). Se não houver dado, esconder, nunca inventar.
10.8 🤖 **`NavigationService`:** serviço em primeiro plano (`foregroundServiceType="location"`, permissão `FOREGROUND_SERVICE_LOCATION` conforme `targetSdk`, canal de notificação) para manter a sessão viva com o app em segundo plano. A UI apenas observa.
10.9 🤖 **UI:** banner de manobra grande (ícone, distância, rua), faixa inferior (tempo restante, distância, hora de chegada), botão de encerrar, indicador de limite de velocidade, visão geral da rota.
10.10 🤖 **Persistência e retomada:** salvar destino e rota ativa; após reinício/ciclo de ignição, perguntar "Retomar navegação para X?" (retomar automático se o intervalo for curto, configurável).
10.11 🤖 **Simulador de navegação** (`SimulatedRouteSource`): percorre a rota em 1×–10×; permite validar tudo na garagem e no emulador. Incluir cenários injetados de saída de rota.
10.12 🤖 Alinhar câmera do mapa à navegação (Etapa 7): direção para cima, zoom por velocidade, enquadramento da próxima manobra.

**Critérios de aceite**
- [ ] No simulador, uma rota de ≥ 30 km é percorrida com todas as instruções corretas e na ordem
- [ ] Saída de rota recalcula e continua sem travar; sem loop infinito de recálculo
- [ ] Voz abaixa a música e restaura o volume; sem frases repetidas ou atrasadas
- [ ] Desligar e ligar a ignição durante a navegação oferece retomada
- [ ] **Teste real (🧑):** três trajetos no carro (urbano, rodovia, estrada com trecho de terra), com log salvo e revisão de problemas
- [ ] Nenhuma requisição de rede durante a navegação (variante `offline` não tem `INTERNET`)

**Testes:** unidade pesada em `NavigationSession` (cenários: curva, rotatória, saída de rota, túnel/perda de GPS, chegada, GPS parado), instrumentado com `SimulatedRouteSource`, e roteiro de campo (🧑).

**Armadilhas:** rotatórias e entroncamentos em sequência exigem instruções agrupadas; GPS com saltos pode disparar recálculo falso (por isso N fixes consecutivos); sem motor de voz pt-BR instalado, ter plano B (detectado na Etapa 0) e mensagem orientando a instalar a voz; manter o serviço em primeiro plano para não ser morto pela ROM.

> **🏁 Marco M2:** navegação offline completa. Usar por duas semanas em trajetos reais antes de investir em acabamento.

---

### Etapa 11 — Integração dashboard + mapa

**Objetivo:** unir as duas metades do app: o dashboard passa a mostrar o mapa e a navegação, e o mapa convive com mídia e informações.

**Pré-requisitos:** Etapas 5 e 10.

**Tarefas**
11.1 🤖 **Mini-mapa** como card do dashboard: mostra posição e rota ativa, sem gestos pesados; toque abre o mapa em tela cheia. Um único `MapView` ativo por vez (reaproveitar instância ou liberar o do card ao abrir a tela cheia).
11.2 🤖 **Split view:** mapa + player compacto lado a lado; durante a navegação, o card de mídia mostra faixa atual e controles mínimos sobre o mapa.
11.3 🤖 Durante a navegação, o dashboard mostra próxima manobra, tempo restante e limite de velocidade.
11.4 🤖 🔀 **Widgets flutuantes (opcional):** velocidade/mídia/bússola sobre outros apps usando `SYSTEM_ALERT_WINDOW`. Implementar só se a unidade permitir e o dono quiser; botão de fechar sempre visível; ADR com a decisão.
11.5 🤖 🔀 **Widgets de terceiros (`AppWidgetHost`)**: fora do escopo inicial; registrar como ideia futura.

**Critérios de aceite**
- [ ] Mini-mapa fluido e sem aumentar o uso de memória acima do orçamento (medir)
- [ ] Alternar dashboard ↔ mapa não vaza memória nem recria o estilo inteiro a cada vez
- [ ] Navegação continua correta com o dashboard em primeiro plano

**Testes:** UI instrumentada das transições, teste de memória (20 alternâncias), manual na unidade (🧑).

---

### Etapa 12 — Robustez veicular

**Objetivo:** comportamento correto no ciclo real do carro: ignição liga/desliga, falta de espaço, arquivos corrompidos, falhas.

**Pré-requisitos:** Etapa 10.

**Tarefas**
12.1 🤖 **Ciclo de ignição:** observar como a unidade se comporta (suspende ou reinicia o app?) e tratar `ACTION_BOOT_COMPLETED`/retorno do suspend. Restaurar tela, mídia e navegação ativa.
12.2 🤖 **Início automático:** opção de abrir um app (música/navegação) ao ligar. Como o app é o Home, ele pode iniciar atividades ao subir; respeitar um atraso configurável.
12.3 🤖 **Energia:** nenhum wake lock fora da navegação; GPS e sensores param quando a tela apaga (`ACTION_SCREEN_OFF`) e voltam ao acender. Medir consumo com o carro desligado.
12.4 🤖 **Resiliência de dados:** checagem periódica leve do pacote de mapas (tamanho e cabeçalho; checksum completo só sob demanda), tratamento de pouco espaço, escrita atômica de preferências e viagens.
12.5 🤖 **Proteção contra loops de crash** (reforço da Etapa 2): telemetria local de falhas, modo de segurança testado com falhas injetadas em cada módulo (mapa, mídia, serviço).
12.6 🤖 **Watchdog de ANR:** StrictMode em debug; em release, monitorar tarefas longas na thread principal e registrar.
12.7 🤖 **GPS perdido / túnel:** manter a última posição projetada por alguns segundos (dead-reckoning simples pela velocidade e rumo), sem recalcular rota por causa disso.
12.8 🤖 **Áudio:** respeitar o roteamento da unidade (algumas têm canal de "mix de GPS" separado). Documentar ajustes necessários e expor nas configurações um controle de volume da voz.
12.9 🤖 **Teste de estresse automatizado** (instrumentado): 50 ciclos de abrir/fechar apps, trocar de tela e iniciar/parar navegação simulada sem crash nem aumento contínuo de memória.

**Critérios de aceite**
- [ ] 50 ciclos do teste de estresse sem crash e sem crescimento de memória acima do limite definido
- [ ] Ligar/desligar a ignição 10× (🧑) mantém o launcher saudável e oferece retomada de navegação
- [ ] Consumo com o carro desligado desprezível (sem serviços ativos; verificar com `dumpsys batterystats` e `dumpsys alarm`)
- [ ] Todas as falhas injetadas caem no modo de segurança ou degradam o módulo, sem perder a tela inicial

**Testes:** instrumentados (estresse), manuais no carro (🧑), injeção de falhas.

**Armadilhas:** unidades que apagam o armazenamento externo no desligamento são raras, mas confirme que o pacote de mapas sobrevive a ciclos de energia.

---

### Etapa 13 — Personalização

**Objetivo:** deixar o visual ao gosto do dono sem comprometer a legibilidade.

**Pré-requisitos:** Etapa 5.

**Tarefas**
13.1 🤖 **Cor de destaque:** seletor com paletas predefinidas e cor livre; gerar esquema claro/escuro derivado e **validar contraste** (mínimo WCAG AA em textos).
13.2 🤖 **Papel de parede:** escolher imagem da galeria (SAF), reduzir resolução na carga, aplicar *dim* e desfoque opcionais para manter a leitura.
13.3 🤖 **Pacotes de ícones:** suporte ao padrão de pacotes mais comum (leitura do `appfilter.xml` de pacotes compatíveis com ADW/Nova), com fallback para o ícone original quando faltar mapeamento.
13.4 🤖 Ajuste de escala de fonte e densidade dos ícones.
13.5 🤖 Editor de dashboard (da Etapa 5) com pré-visualização e botão "restaurar padrão".
13.6 🤖 Backup/restauração das configurações para arquivo JSON (exportar/importar).

**Critérios de aceite**
- [ ] Qualquer cor de destaque mantém contraste mínimo nos textos principais
- [ ] Papel de parede grande (ex.: 12 MP) não causa OOM nem lentidão na unidade
- [ ] Backup/restauração reproduz exatamente as configurações

**Testes:** unidade (cálculo de contraste, parser de `appfilter.xml`), UI (seletor), manual (🧑).

---

### Etapa 14 — Release e campo

**Objetivo:** APK assinado, otimizado e validado em uso diário.

**Pré-requisitos:** Etapas 11 a 13.

**Tarefas**
14.1 🧑 Criar e guardar com segurança o **keystore** de assinatura (fazer backup fora do repositório; nunca commitar).
14.2 🤖 Build `release` com R8/ProGuard. ⚠️ Adicionar regras *keep* para classes acessadas por JNI/UniFFI/reflexão (MapLibre, `valhalla-mobile`, Ferrostar). Testar **o APK release**, não só o debug.
14.3 🤖 Versionamento (`versionName`/`versionCode`), `CHANGELOG.md`, tela "Sobre" com versão, data do pacote de mapas e todas as atribuições de licença (item 11 da seção 4).
14.4 🤖 Script `tools/install.sh` (instala o APK, concede permissões via `pm grant`, habilita o listener de notificações, define o Home, copia os mapas). Idempotente e com mensagens claras.
14.5 🤖 `docs/manual-do-dono.md`: instalar, atualizar o app, atualizar os mapas, recuperar o launcher original, exportar logs, problemas comuns.
14.6 🧑 **Campo:** duas semanas de uso diário com o checklist da seção 9. Cada problema vira issue priorizada.
14.7 🤖 Corrigir os itens críticos; só então marcar a versão `1.0.0`.

**Critérios de aceite**
- [ ] APK release instalado na unidade funciona igual ao debug (navegação, mídia, mapa, busca)
- [ ] Zero crashes nos logs durante 2 semanas de uso, ou todos corrigidos e re-testados
- [ ] Procedimento de atualização de mapas executado com sucesso ao menos uma vez
- [ ] Documentação suficiente para recuperar a unidade sem ajuda

> **🏁 Marco M3:** versão de uso diário.

---

## 8. Matriz de riscos

| ID | Risco | Probabilidade | Impacto | Mitigação | Etapa que valida |
|----|-------|---------------|---------|-----------|------------------|
| R1 | `valhalla-mobile` não carrega/roda na ABI ou versão do Android da unidade | Média | Alto | Spike S2; fallback A→D (Etapa 0) | 0 |
| R2 | MapLibre + PMTiles lento ou instável no chip da unidade | Baixa/Média | Alto | Spike S3; reduzir zoom máx., simplificar estilo, tiles menores | 0, 7 |
| R3 | Sem voz TTS pt-BR offline na ROM | Média | Médio | Spike S4; instalar motor/voz; plano B de motor embarcado | 0, 10 |
| R4 | ROM sem tela de acesso a notificações | Média | Médio | Comando `adb shell cmd notification allow_listener …` | 0, 3 |
| R5 | Localização simulada indisponível na unidade | Média | Baixo | Simulador interno (`SimulatedRouteSource`) e emulador | 0, 4 |
| R6 | Tiles Valhalla incompatíveis com a versão embarcada | Média | Alto | Fixar mesma versão no Docker; script de verificação | 6, 8 |
| R7 | Memória insuficiente durante rotas longas | Média | Médio | Medir; limitar alternativas em rotas longas; ajustar config | 8 |
| R8 | ROM mata o serviço de navegação | Média | Alto | Serviço em primeiro plano; instruções de whitelist/autostart | 10, 12 |
| R10 | Launcher com bug deixa a unidade inutilizável | Baixa | Muito alto | Modo de segurança, procedimento de recuperação, testar antes de definir como padrão | 0, 2, 12 |
| R11 | Dados do OSM esparsos para endereços e limites de velocidade | Alta | Médio | Buscar por rua+cidade; esconder limite quando ausente | 6, 9, 10 |
| R12 | Mudança de API/versão em bibliotecas (Ferrostar, MapLibre) | Média | Médio | Fixar versões; ADR; fallback de máquina própria | 10 |
| R13 | R8/ProGuard quebra código nativo/JNI | Média | Alto | Regras *keep*; testar APK release | 14 |

---

## 9. Checklist de testes no carro (template para `docs/testes-no-carro.md`)

Para cada sessão de teste, registrar data, versão do app e do pacote de mapas, e preencher:

**Launcher**
- [ ] Liga com a ignição e abre direto no launcher
- [ ] Home sempre volta ao dashboard; Back não sai
- [ ] Instalar/desinstalar app atualiza a grade
- [ ] Voltar ao launcher original funciona (procedimento de `docs/recuperacao.md`)

**Mídia**
- [ ] Música por Bluetooth aparece no card e os controles funcionam
- [ ] App local de música aparece e responde
- [ ] Sem permissão: card explicativo correto

**GPS e dashboard**
- [ ] Primeira fix em tempo aceitável (anotar)
- [ ] Velocímetro confere com o do painel (anotar diferença em 40, 80 e 100 km/h)
- [ ] Viagem gravada confere com o odômetro (~3%)
- [ ] Medidores presentes funcionam; ausentes não aparecem

**Mapa e navegação**
- [ ] Mapa abre offline (modo avião no celular, sem compartilhar internet)
- [ ] Busca acha: 3 endereços, 3 lugares e 1 rodovia conhecidos
- [ ] Rota urbana, rodovia e estrada com trecho de terra
- [ ] Saída propositada de rota recalcula
- [ ] Voz clara, sem atraso, abaixa a música e restaura
- [ ] Limite de velocidade aparece quando há dado e some quando não há
- [ ] Desligar/ligar a ignição durante a navegação oferece retomada
- [ ] Modo claro/escuro troca no horário certo (nascer/pôr do sol)

**Estabilidade**
- [ ] 10 ciclos de ignição sem problemas
- [ ] Nenhum travamento/reinício do launcher em 1 semana (registrar ocorrências e logs exportados)

---

## 10. Referências (consultar, não copiar)

- Mini AA Pro (visão de produto): https://miniaa.com
- `valhalla-mobile` (Valhalla para Android/iOS): https://github.com/Rallista/valhalla-mobile · documentação: https://rallista.github.io/valhalla-mobile · artefato no Maven Central: `io.github.rallista:valhalla-mobile`
- Valhalla (motor de roteamento): https://github.com/valhalla/valhalla
- Ferrostar (SDK de navegação): https://github.com/stadiamaps/ferrostar · guia Android: https://stadiamaps.github.io/ferrostar/android-getting-started.html
- MapLibre Native (mapa): https://github.com/maplibre/maplibre-native
- Protomaps / PMTiles (formato e ferramenta `pmtiles extract`): https://docs.protomaps.com
- Geofabrik (extratos do OSM, Brasil): https://download.geofabrik.de/south-america/brazil.html
- Projetos de referência de arquitetura: Cardinal Maps (e Foundation) e Roadstr (wiki de arquitetura em https://github.com/roadstrapp/roadstr-app/wiki/Architecture)
- Android: `MediaSessionManager`, `NotificationListenerService`, `LocationManager`, `LauncherApps`, `TextToSpeech`/`AudioFocus`, serviços em primeiro plano com tipo `location`

---

## 11. Anexos

### A. Modelo de ADR (`docs/adr/NNNN-titulo.md`)

```markdown
# NNNN — Título curto
- Data: AAAA-MM-DD
- Status: proposta | aceita | substituída por NNNN

## Contexto
O problema e as restrições.

## Decisão
O que foi escolhido.

## Alternativas consideradas
Opção A (por que não), Opção B (por que não).

## Consequências
Ganhos, custos e riscos aceitos. Como validar.
```

### B. Prompt sugerido para iniciar cada etapa (cole no agente)

```text
Leia PLANO_DESENVOLVIMENTO_LAUNCHER.md (seções 1 a 5) e docs/device-profile.md.
Execute a ETAPA N, na ordem das tarefas. Regras:
- Siga a seção 4 (regras do agente) e a Definition of Done da seção 5.3.
- Confirme na documentação oficial as APIs e versões antes de usar.
- Faça commits pequenos e rode build, lint, detekt e testes ao fim de cada tarefa.
- Itens marcados com 🧑: não finja que foram validados; adicione-os a docs/testes-no-carro.md
  e me peça exatamente o comando ou a ação necessária.
- Se ficar bloqueado por mais de 2 tentativas, registre em docs/BLOQUEIOS.md e siga para
  uma tarefa independente.
Ao terminar, entregue um relatório curto: o que foi feito, critérios de aceite cumpridos (com
evidências), decisões (ADRs), pendências 🧑 e riscos novos. Depois pare e aguarde minha confirmação.
```

### C. Ordem mínima para um primeiro resultado no carro

Se quiser algo utilizável o quanto antes: **Etapas 0 → 1 → 2 → 3 → 4 → 5** (Marco M1). O launcher e o dashboard já servem no dia a dia enquanto a navegação (Etapas 6 a 10) é construída.
