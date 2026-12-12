# ADR 0011: Opções de rota do Organic Maps SDK

- **Contexto:** A tarefa RF-10 precisa evitar pedágios e estradas não pavimentadas no SDK `io.github.fred-apina:organicmaps-sdk:0.3.1`.
- **Decisão:** A inspeção local de `classes.jar` com `javap` confirmou `RoutingOptions.addOption(Router, RoadType)`, `removeOption`, `hasOption`, `supportsOption` e `getActiveRoadTypes`. `RoadType` fica em `app.organicmaps.sdk.settings` e contém `Toll` e `Dirty`, além de `Usual`, `Motorway` e `Ferry`. As opções suportadas serão aplicadas ao Router de veículo antes de `prepare`.
- **Alternativas:** Não inventar APIs; esconder qualquer opção que o SDK informe como não suportada. A API inspecionada não expõe cálculo de rotas alternativas.
- **Consequências:** Evitar pedágio e estrada de terra pode ser implementado com a versão fixada. O plano de até três rotas alternativas não pode ser garantido por esta API e requer revisão do requisito RF-10.

Verificação executada no AAR local: `javap app.organicmaps.sdk.routing.RoutingOptions`, `app.organicmaps.sdk.settings.RoadType` e `app.organicmaps.sdk.routing.RoutingController`.
