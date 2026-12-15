# Plano: ajustes do card de clima

**Gerado:** 12/12/2026
**Complexidade estimada:** alta

## Visão geral

Evoluir o card de clima para mostrar condição e temperatura horárias, data, hora, cidade e fundo temático com distinção entre dia e noite. No primeiro boot elegível do dia, iniciar a campanha automática somente se a internet pública for validada nos primeiros dez minutos desde o boot da head unit. Os dez minutos limitam o início da primeira requisição, não a conclusão: se a primeira requisição começar dentro da janela, a campanha continua depois dela até processar todos os lotes ou esgotar as retentativas. Caso não haja GPS válido para iniciar a primeira requisição até o limite, consumir a reserva sem fazer chamadas e marcar a tentativa como incompleta. Salvar respostas válidas à medida que chegam e encerrar assim que todos os dados esperados estiverem persistidos; se um lote esgotar retentativas, marcar a campanha como parcial e continuar os outros lotes. Enquanto o veículo permanecer na localidade mais próxima do GPS inicial, usar a previsão desse ponto GPS; quando a localidade mais próxima mudar, usar a previsão em cache do assentamento OSM correspondente. Consultar localmente o cache usando a posição GPS atual para atualizar no card a localidade selecionada e sua condição climática: na virada de hora, quando a posição se deslocar mais de 5 km desde a última consulta, na transição entre dia e noite calculada por sunrise/sunset, e em cada inicialização do launcher após o primeiro boot online do dia. Essas consultas não fazem chamadas de rede.

O card continuará obrigatório no dashboard. O app possui uma única variante de distribuição, `online`; apenas ela declara permissão de Internet. A campanha automática começa no máximo uma vez por dia, se a internet pública for validada na janela de dez minutos do boot elegível; uma vez iniciada, pode terminar depois dessa janela. **Revisão 15/12/2025 — janela medida da entrada e não do uptime do aparelho:** o relógio monotônico de produção é o uptime do sistema; medir a janela pelo absoluto impedia qualquer campanha automática em reinício do app com a unidade ligada há mais de dez minutos (e em head units que hibernam em vez de desligar, para sempre). A janela passa a contar da entrada em `startAutoCampaignWindow` — a elegibilidade de boot se mantém na prática porque o launcher sobe no boot, e a cota diária única limita o volume de rede. A atualização manual nas Configurações inicia uma campanha fora da janela do boot e usa a posição GPS atual. **Revisão 15/12/2025 — cota manual removida a pedido do usuário:** a atualização manual não tem mais limite diário; a única restrição é a concorrência (uma campanha por vez). `manualDay`/`manualStatus` continuam persistidos apenas para o status exibido nos ajustes. O dia para o bloqueio diário usa `America/Sao_Paulo`. Um boot sem internet validada dentro da janela não consome a tentativa; o primeiro boot online reserva a tentativa mesmo que falte GPS e aguarda um fix válido. Falha, ausência de fix ou crash após a reserva não libera outra campanha automática nesse dia; falhas transitórias permitem até três retentativas por lote após a tentativa inicial. Em falhas, usar a previsão antiga da localidade afetada. Consultar o cache local com a posição GPS atual para atualizar a localidade selecionada e sua condição climática na virada de hora, após deslocamento superior a 5 km desde a última consulta, na transição dia/noite definida por sunrise/sunset e em cada inicialização do launcher que não seja o primeiro boot online do dia. Essa reavaliação nunca faz chamadas de rede.

O repositório já tem `WeatherRepository`, parser/modelos em `core:common`, UI em `feature:dashboard` e imagens em `assets/imagens-clima`. A implementação deve aproveitar essas peças, salvo decisão arquitetural aprovada pelo dono antes de mudar essa divisão.

## Regras de execução e precedência

- Este plano incorpora as decisões posteriores do dono e prevalece sobre a janela antiga de cinco minutos descrita em `docs/specs/task-car-launcher.md`; a tarefa de documentação atualiza também esse requisito mestre para dez minutos e uma campanha diária.
- O projeto tem apenas a variante `online`. “Exclusiva da variante online” significa que o acesso de rede continua limitado à feature de clima nessa única variante; não se deve criar uma variante `offline`.
- Cada tarefa de implementação é um commit Conventional Commit pequeno. Executar testes direcionados e lint aplicável por tarefa; ao fechar cada sprint, executar build, testes, `verifyNoTelemetry`, lint, ktlint e detekt. Validar recuperação do launcher e registrar qualquer verificação física em `docs/testes-no-carro.md`; AVD não comprova validação na TS18.
- Não tomar decisões arquiteturais que o plano reserva para aprovação. Se medições indicarem que o armazenamento/request atual não atende ao volume, pausar esse ponto, apresentar evidência e opções ao dono.

## Pré-requisitos e decisões antes da implementação

- **Decidido:** considerar `place=city`, `place=town` e `place=village` como cidades próximas; não incluir `place=hamlet`. No boot, usar a previsão do GPS inicial; ao mudar para outra localidade OSM, usar a previsão cacheada dessa localidade. Exibir sempre o assentamento mais próximo entre os resultados encontrados no raio de 300 km; se não houver resultado, manter a previsão GPS e usar um fallback para o nome.
- **Decidido:** processar todas as localidades válidas retornadas no raio, sem limite artificial, e deduplicar por tipo de elemento e ID OSM. Se forem necessários lotes para caber nos limites das APIs, manter todas as localidades e deixar a campanha continuar após a janela de início; não reduzir silenciosamente cobertura por causa dos dez minutos.
- **Decidido:** manter a consulta Overpass no `WeatherRepository` inicialmente; pedir aprovação antes de separar cliente/repositório caso surja uma necessidade técnica concreta. Não adicionar dependências enquanto a API HTTP e os parsers existentes forem suficientes.
- Medir quantidade de resultados, tamanho de payload, tempo de parse e tamanho do cache com respostas representativas de área urbana e rural. Se `SharedPreferences` ou o request multi-localidade não suportar o volume, propor e obter aprovação antes de mudar armazenamento ou arquitetura.
- Persistir data e estado da tentativa diária de forma que sobrevivam a morte do processo e reinício da head unit. Reservar atomicamente a tentativa quando a internet pública for validada dentro da janela de dez minutos, antes de esperar um fix GPS ou iniciar a primeira chamada; falhas, ausência de fix ou crashes após a reserva não liberam outra tentativa nesse dia. Uma inicialização offline que expire a janela não consome a tentativa, permitindo que boot posterior do mesmo dia seja elegível.
- A posição GPS inicial, a posição usada na atualização manual e coordenadas/nomes OSM são enviados a Overpass/Open-Meteo; não registrar coordenadas em logs nem em telemetria. `NET_CAPABILITY_INTERNET` sem `NET_CAPABILITY_VALIDATED` não reserva a tentativa; a conectividade validada não garante disponibilidade dos endpoints. Testar que a rede apenas configurada para Internet não consome a tentativa e que uma validação dentro da janela ainda pode fazê-lo. Não adicionar chamadas de rede fora da campanha de clima na única variante `online`.
- Manter strings visíveis em `strings.xml` pt-BR; manter `core:model` e `core:common` livres de dependência Android. Na conexão, injetar seams internos testáveis para relógio monotônico/civil, estado de conectividade e transporte HTTP; não introduzir dependências ou dividir repositórios sem aprovação.
- Não fazer chamadas reais a Overpass/Open-Meteo em testes automatizados. Usar clock, GPS, conectividade e transporte HTTP injetáveis/falsos, fixtures determinísticas e testar limites, cache local, reinício e falhas. Nenhum teste depende da hora real, GPS real ou serviço público.

## Decisões confirmadas

- **Decidido (2A):** “Próximos sete dias” significa sete dias civis retornados por `forecast_days=7`, incluindo as horas restantes de hoje.
- **Decidido (1A):** continuar processando todos os lotes após salvar um lote parcial. A janela de dez minutos limita o início da campanha automática; não interrompe campanha iniciada. A campanha termina após todos os lotes terem resultado terminal; lotes que esgotaram retentativas deixam o resultado parcial.
- Cache legado é exibido somente com os campos que realmente contém (condição, temperatura e horário), sem nome/horário por hora inventados; após atualização do novo formato, o card passa a usar os novos dados.
- **Decidido (movimento):** mudança da identidade da localidade OSM mais próxima dispara reavaliação mesmo se o deslocamento desde a última avaliação for menor ou igual a 5 km; o limite `> 5 km` também dispara reavaliação por si só.
- **Decidido (2B):** permitir uma campanha manual adicional por dia mesmo se a campanha automática já tiver sido usada; limitar a uma campanha manual por dia e impedir campanhas concorrentes.
- **Decidido:** permitir até três retentativas por lote/requisição que falhe, além da tentativa inicial (quatro tentativas totais por lote). Lotes posteriores continuam sendo processados mesmo quando outro lote esgotar as retentativas.
- **Decidido (integração Settings):** o módulo `app` conecta Settings ao `WeatherRepository` com um bridge/ViewModel de escopo apropriado, expondo estado imutável e callback para a UI. `feature:settings` e `feature:dashboard` permanecem sem dependência direta entre si; o repositório continua no módulo Dashboard.

## Sprint 1: contratos, classificação e parsing

**Objetivo:** definir dados testáveis para localidades e previsão horária sem alterar ainda a experiência visual.

**Demo/validação:** fixtures de Overpass e Open-Meteo são convertidas em modelos determinísticos; códigos climáticos e cache têm cobertura para os casos relevantes.

### Tarefa 1.1: Registrar decisões, sincronizar requisitos e medir limites de dados/cache

- **Local:** `docs/adr/`, `docs/specs/task-car-launcher.md` (RF-14/RNF-01), este plano e dados de medição em fixtures de teste
- **Descrição:** registrar as decisões confirmadas e verificar a estratégia de requests/lotes para todas as localidades; a primeira requisição automática deve começar na janela do boot, mas a campanha pode concluir depois dela. Medir resultados e payloads em cenários urbanos/rurais, inclusive o JSON cacheado. Definir estados persistidos `não iniciada`, `em andamento`, `concluída` e `parcial/falhou` para a campanha diária e status de tentativa manual. Persistir checkpoint com ID/data da campanha, centro GPS, localidades, lotes concluídos/pendentes e contador de retry por lote. Após a primeira requisição iniciada elegivelmente, morte do processo/reboot retoma a mesma campanha e somente os lotes pendentes, sem nova reserva; não resetar contador. Se a janela expirar antes da primeira requisição, não iniciar campanha depois. Definir persistência parcial por localidade e como identificar que o conjunto esperado foi concluído. A consulta Overpass permanece no `WeatherRepository`; qualquer proposta de separar clientes/repositórios, trocar o armazenamento ou relaxar a cobertura completa deve ser apresentada ao dono antes de implementar. Aplicar no máximo três retries por lote após a tentativa inicial para falhas transitórias; seguir `Retry-After` se finito e compatível com concluir a campanha, sem retry para erro permanente de parâmetro/API.
- **Dependências:** nenhuma; bloqueia as tarefas 1.2, 2.1, 2.2 e 2.4.
- **Critérios de aceite:**
  - Usar `place=city`, `place=town` e `place=village`; excluir `place=hamlet`.
  - Usar a previsão do GPS inicial enquanto o assentamento OSM mais próximo for o mesmo; ao mudar de assentamento, usar sua previsão cacheada.
  - Exibir o assentamento mais próximo entre os resultados da consulta original de 300 km, sem uma distância máxima adicional; se a lista estiver vazia, usar texto de fallback.
  - Manter inicialmente o cliente Overpass no `WeatherRepository`; uma separação exige proposta e aprovação prévias.
  - Processar todas as localidades válidas sem limite artificial e deduplicar por tipo de elemento + ID OSM.
  - A primeira requisição automática respeita a janela de início de dez minutos; lotes subsequentes e retentativas podem terminar depois. Qualquer redução de cobertura exige aprovação prévia.
  - A regra de cache parcial define: atualizar atomicamente cada localidade com resposta integral válida, preservar dados anteriores para falhas, e manter separado o marcador de conclusão do conjunto. Uma resposta parcial não fecha a campanha; continuar para outros lotes. Marcar sucesso completo somente quando todas as entradas esperadas tiverem previsão válida persistida.
  - O volume observado de dados e cache cabe na implementação atual ou tem proposta de armazenamento aprovada pelo dono.
  - Se a gravação durável da reserva diária falhar, nenhuma chamada de rede começa; o erro é observável em logs sem coordenadas e o cache continua sendo exibido.
  - Nenhuma decisão arquitetural é tomada sem a aprovação do dono.
- **Validação:** registrar ADR com decisões confirmadas e medições. Só aguardar aprovação do dono quando a evidência exigir mudança arquitetural/de armazenamento ou redução de cobertura; decisões já aprovadas não criam um bloqueio adicional.

### Tarefa 1.2: Criar modelos puros para localidades e previsões horárias

- **Local:** `core/common/src/main/kotlin/app/carlauncher/core/common/weather/WeatherModels.kt`
- **Descrição:** modelar separadamente a previsão do GPS inicial e a previsão horária de cada assentamento OSM, além da identidade/nome/tipo/coordenadas desses assentamentos. Cada previsão inclui instante, temperatura, código WMO, sunrise/sunset, timezone, coordenada solicitada versus grid retornado, origem, instante de fetch e estado de frescor. Preservar compatibilidade com os modelos diários existentes sem inventar dados horários.
- **Dependências:** Tarefa 1.1 para o contrato da localidade atual e dos resultados.
- **Critérios de aceite:**
  - Modelos são valores imutáveis Kotlin e não dependem de Android.
  - O cache permite selecionar o ponto GPS inicial ou o assentamento OSM mais próximo conforme a regra aprovada, incluindo hora e dia/noite após reinício.
  - Datas/horas e timezone não dependem implicitamente do timezone do dispositivo.
- **Validação:** testes JVM para igualdade, seleção de hora e round-trip das estruturas serializadas.

### Tarefa 1.3: Implementar parser e deduplicação de resultados Overpass

- **Local:** `core/common/src/main/kotlin/app/carlauncher/core/common/weather/` e testes correspondentes
- **Descrição:** converter a resposta JSON do Overpass em localidades aprovadas na Tarefa 1.1. Tratar nodes, ways e relations (incluindo o campo representativo para áreas), nomes ausentes, coordenadas inválidas, tipos inesperados e resultados repetidos do mesmo assentamento. A identidade é o par tipo OSM + ID; guardar separadamente o ponto de consulta/representação e a identidade do elemento.
- **Dependências:** Tarefas 1.1 e 1.2.
- **Critérios de aceite:**
  - Só localidades com identidade, nome e posição válidos chegam ao modelo.
  - Entidades repetidas não geram previsões duplicadas.
  - Resposta vazia ou JSON inválido falha de forma recuperável e não apaga dados válidos em cache.
- **Validação:** testes JVM com fixtures para node/way/relation, duplicatas, resposta vazia e erro de formato.

### Tarefa 1.4: Expandir parser e serialização Open-Meteo

- **Local:** `core/common/src/main/kotlin/app/carlauncher/core/common/weather/OpenMeteoParser.kt`, `WeatherModels.kt` e `core/common/src/test/kotlin/app/carlauncher/core/common/weather/`
- **Descrição:** ler dados `hourly` para o intervalo de sete dias definido pela API, incluindo horário, `temperature_2m` e `weather_code`, e dados `daily` `sunrise`/`sunset`, usando `timezone=America/Sao_Paulo`. Para este plano, “sete dias” significa sete dias civis retornados pela API, incluindo as horas restantes do dia corrente (`forecast_days=7`), e filtrar horas passadas para seleção atual; selecionar o último timestep válido menor ou igual à hora atual, sem escolher dado futuro como condição presente. Suportar resposta multi-localidade ou lotes aprovados na Tarefa 1.1. Usar chave/versionamento novo e separado; manter a leitura do cache legado e só remover a chave antiga depois de persistir e validar uma atualização nova. Nunca fabricar previsões horárias a partir de dados legados diários.
- **Dependências:** Tarefa 1.2 e decisão da Tarefa 1.1.
- **Critérios de aceite:**
  - O parser mantém as horas futuras solicitadas para cada localidade e identifica corretamente o timestep atual; testes cobrem a virada de meia-noite e o início do dia retornado pela API.
  - Parser aceita o objeto JSON single-location e a lista JSON multi-location documentados, e valida alinhamento entre arrays de horários, temperaturas, códigos e datas diárias; valida timezone e erros da API antes de produzir modelo.
  - Cache novo tem chave/versão separada da chave legada, mantém coordenada solicitada, identidade/nome/tipo OSM, timezone, previsão horária, sunrise/sunset e instante da resposta; não confundir coordenada solicitada com coordenada de grid devolvida pelo provedor. Cache antigo não causa crash e permanece disponível para fallback/rollback até uma migração validada.
  - Os códigos usam exatamente os grupos especificados no TXT (código desconhecido usa fallback explícito e testado): `0` céu limpo; `1,2` parcialmente nublado; `3` nublado; `45,48` nevoeiro; `51,53,55,61,80` garoa/chuva leve; `63,65,81,82` chuva moderada/forte; `95,96,99` tempestade; `56,57,66,67,71,73,75,77,85,86` neve/congelamento.
- **Validação:** testes JVM com respostas single/multi-location, arrays incompletos, cada código listado e round-trip do cache novo/antigo.

## Sprint 2: descoberta e atualização de dados

**Objetivo:** atualizar de forma segura o cache local de previsões para a posição atual e as cidades encontradas até 300 km.

**Demo/validação:** com fixtures, o pipeline produz um conjunto coerente de previsões; sem rede, com endpoint indisponível ou após os dez minutos, o cache anterior permanece utilizável. Boots/inicializações repetidos no mesmo dia não iniciam uma segunda campanha automática se a tentativa diária já foi reservada; uma campanha iniciada dentro da janela pode concluir depois dos dez minutos. Um launcher iniciado após a janela usa cache; atualização manual pode ocorrer uma vez adicional nesse mesmo dia.

### Tarefa 2.1: Consultar cidades próximas no Overpass

- **Local:** `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/` e testes de `feature:dashboard`
- **Descrição:** implementar a chamada Overpass que busca os assentamentos aprovados num raio de 300.000 m em torno do GPS inicial, usando coordenadas WGS84 e timeout explícito. Executar a consulta como parte da única atualização diária iniciada no primeiro boot elegível e persistir a lista com a coordenada central da busca. Não iniciar outra campanha automática em boots subsequentes no mesmo dia após consumir a tentativa; chamadas de retry da campanha ativa podem continuar. Fornecer seams internos para substituir relógio, estado de conectividade e transporte HTTP por fakes nos testes, sem adicionar dependência de rede. Respeitar cancelamento e não bloquear Main thread.
- **Dependências:** Tarefas 1.1 e 1.3.
- **Critérios de aceite:**
  - Consulta usa somente `place=city|town|village`, o GPS inicial e raio de 300 km; entrada inválida ou fora dos limites WGS84 não inicia requisição. Endpoint configurável por teste, sem fixar servidor espelho público.
  - Erros HTTP, timeout, indisponibilidade, rate limit e resposta inválida não interrompem o launcher nem substituem a lista válida em cache. Aplicar até três retentativas por consulta Overpass com falha transitória (quatro tentativas totais); depois usar a lista anterior e continuar a campanha de clima. Se Overpass falhar, usar a última lista válida em cache para atualizar previsões; se não houver lista anterior, consultar ao menos o GPS inicial no Open-Meteo.
  - O marcador diário impede nova campanha automática Overpass em boots subsequentes no mesmo dia; retentativas pertencem à campanha iniciada e podem ocorrer depois da janela.
  - O raio exibido no card é interpretado em relação à coordenada central da consulta de boot; o plano não pressupõe novas consultas ao Overpass quando o veículo se move.
  - Fonte, atribuição e uso dos dados OSM ficam documentados conforme ODbL.
- **Validação:** testes do cliente com servidor falso/fixtures para sucesso, 429/5xx, timeout e resposta vazia; revisão da consulta gerada.

### Tarefa 2.2: Atualizar previsões para posição e cidades próximas

- **Local:** `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt`
- **Descrição:** substituir a consulta atual por previsões horárias de sete dias (`forecast_days=7`) para o GPS inicial e todas as localidades aprovadas retornadas no Overpass ou preservadas de consulta anterior válida. Se Overpass falhar sem cache de localidades, manter o GPS inicial como único local da campanha. Usar `hourly=temperature_2m,weather_code`, `daily=sunrise,sunset` e `timezone=America/Sao_Paulo`. Implementar requests/lotes dentro de uma campanha automática diária cuja primeira requisição começa dentro da janela de dez minutos e que pode prosseguir depois dela. Permitir até três retentativas por lote que falhe por erro transitório; erros permanentes de requisição não são repetidos.
- **Dependências:** Tarefas 1.4 e 2.1.
- **Critérios de aceite:**
  - O ponto GPS inicial sempre é incluído quando há fix válido; validar finitude, faixa WGS84, idade e precisão do fix segundo limites testáveis definidos a partir do `GeoFix` existente. Sem fix válido até o limite de início de dez minutos, não iniciar requests e não iniciar outra campanha automática nesse dia; preservar cache.
  - Uma única campanha automática começa por dia somente na única variante `online`, se a conectividade for validada e sua primeira requisição começar dentro dos dez minutos desde o boot elegível; a reserva persistida precede qualquer request e falha ao persistir bloqueia a rede; não há nova campanha automática em outro boot no mesmo dia após a reserva; os lotes da campanha atual podem terminar após a janela.
  - Usar `SystemClock.elapsedRealtime()` ou relógio monotônico equivalente para verificar a janela de dez minutos desde o boot da head unit; mudança do relógio civil não estende a janela de início. Se a primeira chamada começou elegivelmente, cada timeout de conexão/leitura é finito e a campanha prossegue além da janela até todos os lotes terem sucesso ou falha terminal. Persistir resultados válidos por localidade; permitir até três retentativas por falha transitória de lote (quatro tentativas totais). Falha preserva cache anterior e não libera nova tentativa no mesmo dia.
  - Respostas multi-localidade são associadas aos pontos da requisição pela regra de correspondência confirmada na documentação/API e coberta por fixtures; não usar igualdade exata com a coordenada retornada do grid para identificar o local, nem cruzar previsões entre cidades. Limitar o tamanho de URL/payload e resposta por lote sem omitir localidades.
  - Cada resposta integral válida atualiza atomicamente as localidades correspondentes; persistir com chave nova/versionada sem apagar cache legado antes da confirmação da escrita. Uma localidade sem nova resposta mantém seu valor cacheado anterior. Se a campanha só atualizar parcialmente, exibir os dados antigos disponíveis e não declarar o conjunto concluído.
  - Um marcador separado informa se todas as localidades esperadas foram atualizadas neste fluxo diário; não marca o conjunto como completo enquanto faltar qualquer previsão válida.
- **Validação:** testes com respostas multi-location/lotes, falha parcial, falha de persistência, expiração da janela de início, campanha concluída após o limite de dez minutos, retentativas esgotadas e cache stale.

### Tarefa 2.3: Publicar estado de clima por hora e cidade

- **Local:** `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/DashboardViewModel.kt`, `DashboardUiState.kt`, `ui/DashboardCards.kt` (evento de ciclo de vida já coletado) e helpers puros em `core:common`
- **Descrição:** enquanto o GPS estiver na localidade OSM mais próxima do ponto inicial, usar a previsão desse ponto GPS; quando a localidade mais próxima mudar, selecionar a previsão cacheada daquele assentamento. O nome mostrado é sempre a localidade mais próxima da lista retornada no raio inicial, sem distância máxima adicional. Não rotular previsão de outra coordenada como sendo dessa localidade: se ela não possuir previsão em cache, manter a identidade correta e exibir estado sem previsão; se não houver lista de localidades, usar rótulo de fallback sem expor coordenadas. Consultar o cache local usando a posição GPS atual para selecionar e publicar a localidade e sua condição climática: no `onResume` da tela principal quando o launcher voltar ao primeiro plano após outro app/tela ter ocupado o primeiro plano, na virada de hora, quando a posição se deslocar mais de 5 km desde a última consulta bem-sucedida, ou quando mudar a identidade da localidade OSM mais próxima, na transição dia/noite calculada a partir de sunrise/sunset e em cada inicialização do launcher posterior ao primeiro boot online do dia. No primeiro boot online, a atualização remota diária fornece novos dados para o cache e estado exibido. Todas as reavaliações de seleção são locais e não fazem chamadas de rede. A coleta existente de GPS/viagem continua em `ON_START`/`ON_STOP`; adicionar a consulta de cache em `ON_RESUME` não deve alterar esse contrato nem fazer rede dentro do callback de ciclo de vida. Definir `isDay` comparando a hora atual em `America/Sao_Paulo` com sunrise/sunset do mesmo local (sunrise <= agora <= sunset). Ao trocar a previsão selecionada, recalcular o próximo limite dia/noite usando os valores desse local. Ausência/invalidez de sunrise/sunset usa fallback determinístico para fundo diurno neutro e não cria transição falsa.
- **Dependências:** Tarefas 1.2, 1.4 e 2.2.
- **Critérios de aceite:**
  - A condição, temperatura, data e hora representam o mesmo timestep; temperatura é formatada e arredondada de modo consistente para °C, sem truncamento acidental.
  - Virada de hora atualiza o timestep; mudança efetiva de assentamento troca para sua previsão cacheada sem rede. Usar a hora mais recente menor ou igual ao instante atual, converter timestamps de forma explícita com o timezone retornado/solicitado e manter data/hora/temperatura/condição da mesma previsão.
  - A estabilidade contra jitter usa regra testável antes de trocar o assentamento ativo; não troca localidade com fix inválido, antigo ou cuja precisão exceda o limite definido na Tarefa 1.1. O limiar de 5 km usa a distância geodésica desde a última avaliação bem-sucedida; mudança de identidade da localidade mais próxima dispara reavaliação mesmo abaixo do limiar.
  - Consulta local do cache ocorre no `onResume` da tela principal quando o launcher voltar ao primeiro plano após outro app/tela ter ocupado o primeiro plano, na virada de hora, após deslocamento superior a 5 km desde a última consulta bem-sucedida ou mudança de identidade da localidade OSM mais próxima, na transição entre dia e noite baseada em sunrise/sunset, e em cada inicialização do launcher exceto o primeiro boot online do dia. Usa a posição GPS mais recente e atualiza localidade e condição publicadas sem rede.
  - As reavaliações disparadas por eventos não fazem chamadas Overpass/Open-Meteo nem reiniciam a tentativa diária.
  - `isDay` é verdadeiro somente entre sunrise e sunset inclusivos conforme a regra definida; ausências usam fallback explícito sem crash.
  - A seleção do ponto GPS ou cidade/hora, arredondamento/formatação da temperatura, acionamento por eventos e cálculo dia/noite são lógica pura testável.
- **Validação:** testes JVM determinísticos para limites de hora e virada de hora, virada de dia, timezone, transições sunrise/sunset, coordenadas entre cidades, deslocamento GPS exatamente em 5 km e acima de 5 km desde a última consulta, inicializações subsequentes do launcher no mesmo dia, `onResume` ao voltar de outro app, mudança/retrocesso do relógio civil e troca de data/fuso, ausência de cidade e jitter; verificar que essas consultas do cache não iniciam chamadas de rede.

### Tarefa 2.4: Publicar status do cache e permitir atualização manual

- **Local:** `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/data/WeatherRepository.kt`, estado/contratos de clima e fronteira de integração via bridge/ViewModel no módulo `app` (decisão aprovada)
- **Descrição:** persistir o instante da última campanha completa bem-sucedida e publicar status derivado do cache. Expor uma ação manual que inicia a mesma campanha completa a partir do GPS atual, incluindo nova busca de localidades centrada nessa posição, fora da janela automática de boot. A atualização manual usa a mesma política de retentativas e persistência parcial. Não executar a atualização a partir da UI/composable.
- **Dependências:** Tarefas 1.1, 1.2, 2.1 e 2.2.
- **Critérios de aceite:**
  - `lastCompleteSuccessAt` muda somente quando Overpass e previsões de todas as localidades esperadas terminam com sucesso e são persistidas; campanhas parciais/falhas não renovam a validade.
  - Cache é `atualizado` com idade <= 48 horas desde o sucesso completo e `desatualizado` com idade > 48 horas; ausência de sucesso anterior é desatualizado/sem atualização. A fronteira de exatamente 48 horas é testada.
  - Ao abrir/retomar Configurações, recalcular o status com o relógio atual; se a tela permanecer aberta, atualizar o rótulo ao cruzar a fronteira de 48 horas sem consulta de rede. Se o relógio civil estiver antes do timestamp persistido, não apresentar o cache como atualizado; expor estado de horário inconsistente/desatualizado.
  - A ação manual usa GPS atual, pode ser iniciada fora dos primeiros dez minutos do boot, mostra estado em andamento e impede acionamento duplicado enquanto a campanha estiver ativa.
  - Resultado manual completo atualiza timestamp e status; resultado parcial/erro mostra estado correspondente sem apagar dados bons nem avançar timestamp. Após Overpass manual bem-sucedido, persistir novo centro de busca e lista ativa; se falhar, preservar centro/lista anteriores.
  - Permitir uma campanha manual adicional por dia além da automática, reservando-a persistentemente antes de iniciar chamadas para que crash/falha não permita duplicá-la no mesmo dia; campanhas manual e automática nunca executam concorrentemente. Rede manual continua restrita ao clima na variante `online`.
- **Validação:** testes JVM/Repository para idade de 48 horas, sucesso completo versus parcial, persistência, manual fora da janela, ausência de GPS/rede, clique duplicado e progresso/falha; testar relógio anterior ao timestamp e expiração enquanto Configurações permanece visível.

## Sprint 3: apresentação dinâmica do card

**Objetivo:** remover o título “Clima” e apresentar condição atual com texto, ícone e imagem coerentes com hora, cidade e dia/noite.

**Demo/validação:** demonstrar em estados de fixture céu limpo de dia/noite, chuva, tempestade e ausência de dados; confirmar atualização no próximo horário e ao mudar de cidade. Em Configurações, iniciar uma atualização manual e verificar data/hora da última atualização completa e estados atualizado/desatualizado.

### Tarefa 3.1: Preparar e integrar fundos climáticos

- **Local:** `assets/imagens-clima/` e `feature/dashboard/src/main/res/drawable-nodpi/` (ou pasta equivalente aprovada antes da implementação)
- **Descrição:** inventariar dimensões e tamanhos das imagens fornecidas, normalizar nomes para identificadores Android e empacotá-las como recursos locais. Associar cada classe climática às versões Dia/Noite. Escolher `ContentScale` e overlay de contraste para manter texto legível no card.
- **Dependências:** Tarefa 1.1 para a política de assets/arquitetura; Tarefa 1.2 para modelos.
- **Critérios de aceite:**
  - Existem recursos para as oito classes climáticas, dia e noite, sem chamadas de rede ou caminhos absolutos.
  - O mapeamento de recursos é exaustivo e tem fallback seguro.
  - Imagens não são carregadas em resolução integral além do necessário para o card e não encobrem o texto.
- **Validação:** build de recursos, inspeção do APK e prévia Compose nos tamanhos de card atuais.

### Tarefa 3.2: Remover título e compor informação atual

- **Local:** `feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/DashboardCards.kt`, `Cards.kt`, `DashboardUiState.kt`, `feature/dashboard/src/main/res/values/strings.xml`
- **Descrição:** renderizar o card de clima sem a label “Clima”. No canto superior esquerdo mostrar ícone e descrição curta da condição, abaixo a temperatura grande; no lado direito mostrar hora, data e nome da cidade. Aplicar o fundo da condição/hora e adicionar scrim ou tratamento de contraste se as imagens exigirem.
- **Dependências:** Tarefas 2.3 e 3.1.
- **Critérios de aceite:**
  - Card não renderiza o título “Clima”; cabeçalho interno mostra ícone e descrição curta atual.
  - Temperatura, hora, data e cidade vêm do mesmo local/timestep do estado do card.
  - Todas as strings são recursos pt-BR; conteúdo permanece legível em imagens claras e escuras.
  - O card apresenta atribuição clicável ao Open-Meteo próxima aos dados meteorológicos, incluindo link de licença CC BY 4.0 e indicação de adaptação quando aplicável; o nome da localidade tem atribuição visível/acessível a OpenStreetMap conforme ODbL. Confirmar que os créditos da tela Sobre continuam corretos. Alvos clicáveis respeitam o mínimo de 56 dp.
  - Nomes extensos de localidades não sobrepõem hora/data; ícone climático tem descrição acessível.
  - Falta de previsão usa fundo neutro do card e texto “Sem dados de clima”; falta de um asset usa imagem/fundo neutro sem quebrar o dashboard. Enquanto só houver cache legado, exibir temperatura/condição corrente e horário de atualização que ele realmente contém, sem inventar cidade ou previsão horária; usar fundo neutro e rótulo `Localização não disponível` se não houver nome de local. Se não houver nenhum dado aproveitável, mostrar “Sem dados de clima”. Não perder o cache legado até a primeira gravação nova válida. Não mostrar temperaturas/cidades de origens diferentes como se fossem o mesmo timestep/local.
- **Validação:** preparar dependências/harness de teste Compose se ainda ausentes; testar título ausente, textos/ícone/fundo por condição, e layout em tamanhos suportados; validar visualmente em AVD landscape.

### Tarefa 3.3: Adicionar atualização manual e status do cache às Configurações

- **Local:** `feature/settings/src/main/kotlin/app/carlauncher/feature/settings/ui/SettingsScreen.kt`, `SettingsViewModel.kt`/estado se aprovados, `feature/settings/src/main/res/values/strings.xml`, `app/src/main/java/app/carlauncher/ui/AppNavHost.kt` e componentes de estado/integração da Tarefa 2.4
- **Descrição:** adicionar seção de clima com botão “Atualizar agora”, data/hora da última atualização completa e status atualizado/desatualizado, mais estado em andamento, parcial ou falha da tentativa atual/mais recente. Manter strings pt-BR e alvos de toque >= 56 dp. A camada visual só dispara callback e renderiza estado; não faz HTTP.
- **Dependências:** Tarefa 2.4.
- **Critérios de aceite:**
  - Status mostra a data/hora da última atualização completa em `America/Sao_Paulo`; depois de mais de 48h mostra explicitamente `Desatualizado`. Sem sucesso anterior, mostra que nunca foi atualizado/desatualizado.
  - Tentativa parcial ou falha não altera o instante de última atualização completa e é comunicada separadamente do frescor dos dados.
  - Botão fica indisponível apenas durante campanha ativa; a cota manual diária foi removida na revisão de 15/12/2025 a pedido do usuário.
  - UI não bloqueia a thread principal, permanece utilizável sem rede e expõe estados acessíveis.
  - A integração usa o bridge/ViewModel aprovado no módulo `app`, com callback e estado imutável; `feature:settings` não depende de `feature:dashboard`.
- **Validação:** preparar harness/dependências de teste Compose se ainda ausentes; testes de UI para botão, status atualizado/desatualizado, nunca atualizado, expiração em tela aberta, horário inconsistente, progresso, falha/parcial e desabilitação enquanto ocupado; testar bridge do app com estado/callbacks falsos e verificar strings e alvo de toque.

### Tarefa 3.4: Verificar fluxo completo e recuperação

- **Local:** testes de `core:common`, `feature:dashboard`, `feature:settings`, app e `docs/testes-no-carro.md`
- **Descrição:** cobrir de forma integrada seleção da localidade, parse/cache, campanhas e retentativas, atualização manual/status, troca de hora/cidade e renderização, sem depender de SmokeTest. Registrar cenários físicos de GPS/rede e recuperação do launcher.
- **Dependências:** Tarefas 1.3–3.3.
- **Critérios de aceite:**
  - Fluxos críticos têm testes de parser/repositório/ViewModel/UI além do SmokeTest.
  - Modo offline, falha de serviço, cache antigo, campanha parcial e processo recriado mantém a home utilizável e retoma apenas a campanha elegível ainda incompleta.
  - Testes automatizados não acessam serviços públicos nem exigem GPS real.
  - Build, testes, lint, ktlint, detekt e `verifyNoTelemetry` passam; validações apenas em emulador não são declaradas como validação na TS18.
- **Validação:** testes JVM/unitários, UI Compose com fake data source, build online e checklist físico documentado.
- Se a implementação tocar caminhos quentes cobertos pelo Baseline Profile, regenerar `:app:generateOnlineReleaseBaselineProfile` conforme `docs/baseline-profile.md`.

## Estratégia de testes

- **Lógica pura:** mapa completo de códigos WMO; seleção de timestep; classificação dia/noite; seleção e estabilidade da cidade atual; parse/encode/decode de previsão e cache versionado.
- **Rede simulada:** cliente Overpass e Open-Meteo com respostas fixture, payload multi-location, timeouts, HTTP 429/5xx, JSON inválido e falha parcial.
- **ViewModel/repositório:** janela monotônica de dez minutos para iniciar, campanha que termina depois da janela, fechamento após atualização completa persistida, retentativas limitadas, uma tentativa automática iniciada por dia persistida entre boots e após crash, manual no boot fora da janela, política manual conforme decisão aprovada, boot offline seguido de boot online elegível, rede com `INTERNET` sem `VALIDATED`, cache consultado no `onResume`, na virada de hora, após deslocamento GPS superior a 5 km ou mudança da localidade mais próxima, na transição dia/noite e em boots subsequentes do launcher, para atualizar localidade e condição no card sem rede, cache legado/stale em falha/offline, processo morto antes/depois da primeira requisição, retomada de campanha além da janela sem reexecutar lotes concluídos, launcher iniciado depois da janela sem campanha ativa não cria campanha automática, e nenhuma campanha automática fora da janela de início; chamadas manuais ocorrem somente após ação explícita e conforme política diária aprovada, sempre na única variante `online`.
- **UI Compose:** ausência do título, card sempre visível apesar de preferências para ocultar outros cards, ícone/descrição/temperatura/localização, troca horária, imagens Dia/Noite e legibilidade nos perfis landscape 1024×600 e 1280×720; Configurações com refresh manual e status de frescor em 48h.
- **Attribution/UX:** confirmar link de crédito Open-Meteo junto aos dados, contraste sobre os fundos, nomes longos e descrições acessíveis.
- **Integração:** build online, `verifyNoTelemetry`, lint, ktlint, detekt e testes da feature; manter SmokeTest como verificação de wiring, não como única cobertura do fluxo.
- **Hardware:** registrar em `docs/testes-no-carro.md` conferência de GPS, rede, leitura do cache e renderização na TS18; não marcar como validado apenas por execução no AVD.

## Riscos e cuidados

- Um raio de 300 km pode retornar muitos assentamentos. Overpass documenta limites de carga e pode responder 429/504; a estratégia precisa evitar repetição agressiva e dependência frágil do serviço público. Dimensionar o payload/resposta e os lotes sem reduzir silenciosamente a lista definida pelo dono.
- OSM diferencia `city`, `town`, `village`, `hamlet` e outros `place=*`; a decisão atual inclui os três primeiros e exclui `hamlet`.
- A previsão do GPS inicial é exata apenas como coordenada de entrada; o Open-Meteo informa dados do grid meteorológico usado, que pode ficar alguns quilômetros afastado. As demais localidades usam suas coordenadas OSM.
- O raio de 300 km é centrado no GPS inicial do boot. Como não começam novas campanhas automáticas depois da janela de dez minutos (campanhas iniciadas podem concluir e a atualização manual é exceção), ao dirigir além da cobertura a localidade cacheada mais próxima pode ficar distante da posição atual; o comportamento foi definido como escolher a mais próxima entre as localidades previamente encontradas.
- Open-Meteo aceita múltiplas coordenadas numa chamada e retorna uma lista de objetos; o plano assume sete dias civis (`forecast_days=7`) e ordem/mapeamento de retorno precisa ser verificado com docs e fixtures. Tamanho de request/resposta e correspondência entre coordenadas/resultados devem ser verificados com a quantidade real aprovada. Se for necessário loteamento ou outra forma de transporte, confirmar a solução e a documentação antes da implementação.
- `America/Sao_Paulo` deve ser aplicado consistentemente ao timestep e sunrise/sunset; o timezone do emulador/unidade não deve alterar a escolha de dia/noite.
- O fundo ilustrado pode reduzir contraste. Conferir a paleta real dos oito pares e validar texto em cima das imagens.
- Os dez minutos desde o boot são uma janela para iniciar a primeira requisição automática. Uma campanha iniciada dentro dela continua além do limite até todos os lotes terminarem ou esgotarem as retentativas; timeouts individuais continuam obrigatórios. Sem GPS válido para começar a primeira requisição até o limite, consumir a tentativa sem consultar. A atualização manual é uma exceção à janela de boot.
- Definição de “uma consulta por dia”: trata-se de uma campanha automática, que pode conter consulta Overpass, vários lotes e retentativas. A reserva ocorre antes da primeira chamada; reboot/crash não inicia nova campanha automática na mesma data. A atualização manual permite uma campanha adicional por dia.
- O cache atual contém previsão corrente/diária de um ponto. Usar chave/versionamento novo; validar escrita/decodificação nova antes de marcar campanha completa, preservar chave legada e definir como o card usa os dados legados até haver cache novo. Um APK anterior deve continuar lendo sua chave antiga após rollback.
- O formato atual é um valor JSON em `SharedPreferences`; tamanho, custo de parse e memória devem ser medidos antes de adicionar centenas de localidades com cerca de 168 horas cada. Mudança para Room/arquivo exige proposta e aprovação.
- Distinguir falha de lote de localidade ausente na resposta Overpass. O cache é mesclado por localidade, mas mantém um marcador separado de conjunto completo; usar dados antigos onde a atualização falhou e concluir o conjunto somente após processar todos os lotes ou deixar falha terminal registrada após esgotar retentativas.

## Referências técnicas consultadas

- [Open-Meteo Forecast API](https://open-meteo.com/en/docs): parâmetros de latitude/longitude múltiplos, formato lista para várias localidades, previsão horária, `forecast_days`, timezone e sunrise/sunset.
- [Android — leitura do estado de conectividade](https://developer.android.com/develop/connectivity/network-ops/reading-network-state): distinguir `NET_CAPABILITY_INTERNET` de `NET_CAPABILITY_VALIDATED` ao decidir se há acesso público validado.
- [Android — ciclo de vida de Activity](https://developer.android.com/guide/components/activities/activity-lifecycle): `onResume` significa retorno ao primeiro plano; usar somente para reconsultar cache local.
- [Licença Open-Meteo](https://open-meteo.com/en/license): dados sob CC BY 4.0 e atribuição/link junto à apresentação dos dados.
- [Open-Meteo Pricing](https://open-meteo.com/en/pricing): condições da API gratuita, limites e ausência de garantia de disponibilidade.
- [Overpass QL — filtro around](https://wiki.openstreetmap.org/wiki/OverpassQL#Relative_to_other_elements_(around)): consulta por raio e coordenadas WGS84.
- [Overpass API — uso comum e limites](https://dev.overpass-api.de/overpass-doc/en/preface/commons.html): rate limiting, respostas 429/504 e recomendações de carga.
- [OpenStreetMap — tag `place=city`](https://wiki.openstreetmap.org/wiki/Tag:place%3Dcity), [tag `place=town`](https://wiki.openstreetmap.org/wiki/Tag:place%3Dtown) e [tag `place=village`](https://wiki.openstreetmap.org/wiki/Tag:place%3Dvillage): classificação de assentamentos.

## Rollback

Reverter os commits por sprint. Como o novo cache é versionado, a versão anterior do app deve ignorar formatos desconhecidos com segurança e continuar mostrando os dados antigos válidos ou o estado “Sem dados de clima”; não apagar cache anterior antes de validar e persistir uma previsão nova.


























