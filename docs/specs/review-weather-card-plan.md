# Review: ajustes do card de clima (plano + implementacao inicial)

**Plano:** `docs/specs/task-weather-card-adjustments-plan.md`
**Data da revisao:** 13/12/2026
**Escopo revisado:** partes de clima do commit `89a2fcb` (`WeatherRepository`, `OpenMeteoParser`, `WeatherModels`, `WeatherContent`, migracao SPEED->WEATHER) e assets de `0cae79f` (`assets/imagens-clima/`).

## Hints for a reviewer

O plano pede um card de clima completo: previsao horaria de 7 dias, descobrida Overpass de cidades num raio de 300 km, campanha diaria com janela de inicio de 10 minutos, fundos dia/noite e atualizacao manual nas Configuracoes. O que existe hoje e um primeiro incremento: previsao diaria simples via Open-Meteo, cache em SharedPreferences, card de texto e as 16 imagens fonte em `assets/` (ainda fora do APK). O foco da revisao e o que ja diverge do plano e os bugs concretos.

## General

O card SPEED foi substituido por WEATHER (`DashboardCardId`, migracao de prefs, `SpeedContent` removido). O plano nao pede a remocao do card de velocidade — se a decisao foi tirar a velocidade do dashboard, vale registrar num ADR ou no plano, porque usuarios que desativaram SPEED teriam o slot migrado silenciosamente. Alem disso, a implementacao esta bem aquem do contrato do plano (previsao horaria, Overpass/multi-localidade, janela de 10 min, sunrise/sunset, fundo tematico, atribuicao Open-Meteo/OSM, status em Configuracoes, seeds de teste). Assumo que seja trabalho incremental, mas os pontos abaixo sao desvios que ja valem correcao agora — alguns ficam mais caros depois (formato do cache, chave de reserva diaria).

Sem testes para `WeatherRepository` e sem os seams de relogio/conectividade/transporte que o plano exige (Tarefa 2.1/2.2). Toda a politica de janela, retentativa e reserva hoje e intestavel. Tambem notei que `assets/imagens-clima/` esta na raiz do repo, fora de qualquer `src/main/assets` ou `res/` — as imagens ainda nao entram no APK, e os nomes tem espacos, parenteses e acentos (`Céu Limpo (Dia).jpg`), que precisam ser normalizados para `[a-z0-9_]` antes de copiar para `drawable-nodpi`, senao o build de recursos quebra.

## Comments

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:127` — `UPDATE_WINDOW_MS` esta em 5 minutos, mas o plano (secao "Visao geral" e Tarefa 2.2) fixa 10 minutos desde o boot para o inicio da primeira requisicao. Trocar para `10 * 60 * 1000L`.

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:48` — a reserva diaria (`KEY_UPDATED_BOOT`) so e gravada junto com o cache em caso de sucesso. O plano exige reservar a tentativa antes da primeira chamada, de forma que falha, ausencia de GPS ou crash nao liberem nova campanha automatica no mesmo dia. Hoje, se `fetch` falhar, o proximo `loadCacheAndRefresh` no mesmo boot tenta de novo — o que pode ser desejavel dentro da janela, mas apos morte do processo uma nova tentativa acontece sem respeitar "uma campanha por dia". Sugiro gravar um marcador de "campanha reservada/em andamento" no inicio (com checkpoint, como a Tarefa 1.1 pede) e so marcar `concluida` no sucesso.

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:89` — a URL pede `forecast_days=16` e `timezone=auto`; o plano define `forecast_days=7` (sete dias civis) e `timezone=America/Sao_Paulo`, alem de `hourly=temperature_2m,weather_code` e `daily=sunrise,sunset`. Sem sunrise/sunset nao da para calcular `isDay` nem a transicao dia/noite da Tarefa 2.3, e `timezone=auto` faz a data civil depender do fuso do aparelho em vez do fuso fixado no plano.

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:64` — `toInt()` trunca a temperatura (`20.9` -> `20`, `-3.5` -> `-3`, errando para o lado quente). O criterio da Tarefa 3.2 pede formatacao consistente sem truncamento acidental: usar `roundToInt()` ou `String.format("%.0f")`. Mesmo problema nas linhas 65 e 94 (min/max diarios).

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:60` — o cabecalho usa `forecast.days.firstOrNull()` sem filtrar pelo dia atual. Com cache velho (ex.: fetch de ontem), o card mostra min/max de ontem como se fossem de hoje enquanto `visibleDays` (linha 84) pode retornar vazio. Sugiro derivar o "hoje" da mesma forma que a lista — primeiro item de `visibleDays` — e cair em `weather_no_data` quando a lista estiver vazia.

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:78` — `ZoneId.systemDefault()` e `LocalDate.now()` (linha 84) usam o fuso do dispositivo; o plano fixa `America/Sao_Paulo` para data/hora e frescor. Vale extrair uma constante `SAO_PAULO_ZONE` compartilhada (repositório/UI) em vez de repetir literais.

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:51` — ainda nao ha fundo tematico por condicao/dia-noite, icone da condicao, cidade, atribuicao Open-Meteo/OSM nem remocao do titulo "Clima" (Tarefas 3.1/3.2). Se esta for uma entrega intermediaria, ok; caso contrario, faltam varios criterios de aceite.

`feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:27` — falta cobertura de teste do repositorio: nao ha como injetar relogio, conectividade ou HTTP, entao janela de boot, falha de rede e persistencia do cache nao sao testaveis. O plano (pre-requisitos e estrategia de testes) pede explicitamente seams internos injetaveis e proibe testes que dependam de rede/relógio reais.

## Issue Summary

1. High / P2 / Plan deviation
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:127`
   Janela de inicio da campanha automatica e 5 min; o plano exige 10 min desde o boot.

2. High / P2 / Persistence / contract
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:48`
   Reserva diaria so e persistida no sucesso; falha/crash nao consome a tentativa como o plano determina, permitindo nova campanha automatica no mesmo dia.

3. High / P2 / Plan deviation
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:89`
   Request usa `forecast_days=16` e `timezone=auto`, sem `hourly` nem `sunrise/sunset`; plano pede `forecast_days=7`, `timezone=America/Sao_Paulo` e campos horarios.

4. Medium / P2 / Bug
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:64`
   `toInt()` trunca temperaturas (e erra sinal em negativos); usar `roundToInt()`/formatacao com arredondamento.

5. Medium / P2 / Bug / edge case
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:60`
   Cabecalho usa `days.firstOrNull()` sem filtrar por hoje; cache expirado exibe min/max do dia errado como atual.

6. Medium / P3 / Plan deviation
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:78`
   Data/hora usam fuso do dispositivo; plano fixa `America/Sao_Paulo`.

7. Medium / P3 / Missing tests
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt:27`
   Sem seams injetaveis nem testes do repositorio; janela, retentativa e reserva diaria nao sao cobertos.

8. Low / P3 / Plan deviation / scope
   Location: `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:51` e `assets/imagens-clima/`
   Fundo tematico, icone, cidade, atribuicao e remocao do titulo "Clima" ainda nao implementados; imagens fonte fora do APK e com nomes invalidos para `res/`.
