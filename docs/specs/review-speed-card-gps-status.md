# Review: card de velocidade + ícone de GPS na barra de status

- Plano: não há arquivo de plano dedicado em `docs/specs/` — mudança pedida
  diretamente (remover texto de status do card de velocidade, ampliar o
  número, mover o status do GPS para a barra inferior).
- Commits revisados: `d25b2b1` (feat), `bcdf228` (fix de centralização),
  `92867e0` (checklist).
- Data: 2026-12-08

## Hints for a reviewer

O card de velocidade perdeu a linha de texto com o status do GPS e o número
passou a usar `BasicText` com `TextAutoSize` para preencher o card. O status
do GPS virou um ícone `LocationOn`/`LocationOff` na `StatusBar`, lido do
provider do sistema (não do pipeline de fixes do dashboard, que só roda com
a home visível).

## General

Escopo pequeno e bem contido. A decisão de ler o estado do GPS do sistema em
vez do `GnssLocationSource.status` está correta e bem documentada no KDoc —
`SystemLocationSource.stop()` força `ProviderDisabled`, então reusar esse flow
mostraria "GPS inativo" na gaveta de apps mesmo com o GPS ligado. O polling de
5 s segue o padrão já estabelecido do `BluetoothStatus`, e `produceState`
cancela a coroutine no dispose, sem vazamento.

Dois pontos fora das linhas: (1) o campo `satellites` do
`DashboardUiState` ficou sem nenhum leitor de UI depois que a linha "N
satélites" saiu do card — o pipeline inteiro (callback GNSS → StateFlow →
combine → state) continua rodando para alimentar um dado que ninguém exibe;
vale remover ou justificar. (2) O placeholder "—" agora renderiza no tamanho
máximo do auto-size, o que muda bastante o visual do card quando não há fix.

## Comments

### feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/DashboardViewModel.kt:45
`satellites` entrou no `LocationSlice`/`DashboardUiState` só para o texto que
acabou de sair do card. Nada mais lê `state.satellites` — quer remover o campo
do state e o `locationSource.satelliteCount` do `combine`? O
`GnssLocationSource.satelliteCount` continua disponível na interface para uso
futuro (diagnóstico), então a remoção aqui é segura e elimina trabalho morto.
Se a ideia for manter para um uso futuro próximo, um comentário no state
ajudaria.

### feature/dashboard/src/main/kotlin/app/carlauncher/feature/dashboard/ui/Cards.kt:68
Quando `speedKmh` é null o texto "—" é renderizado pelo auto-size e pode chegar
a ~64sp, preenchendo o card inteiro — visual bem diferente do headlineLarge
anterior. Sugiro ou limitar (ex.: `"-- km/h"` no mesmo estilo, ou um `fontSize`
fixo menor para o placeholder) ou confirmar que o dash gigante é o desejado.

### feature/launcher/src/main/kotlin/app/carlauncher/feature/launcher/ui/StatusBar.kt:169
O composable privado `GpsStatus` tem o mesmo nome do enum
`app.carlauncher.core.model.GpsStatus`. Não gera conflito hoje (packages
diferentes, sem import), mas `GpsStatusIcon` deixaria a intenção mais clara e
evitaria confusão futura se alguém importar o enum aqui.

## Issue Summary

1. Medium / P3 / Dead code
   Location: `feature/dashboard/.../DashboardViewModel.kt:45`
   `satellites` ficou write-only no `DashboardUiState` após a remoção do texto
   de status; pipeline GNSS→StateFlow→combine alimenta dado sem leitor.

2. Low / P3 / UX / Edge case
   Location: `feature/dashboard/.../ui/Cards.kt:68`
   Placeholder "—" renderiza no auto-size máximo (~64sp) quando não há fix,
   visualmente bem mais pesado que antes.

3. Low / P3 / Readability
   Location: `feature/launcher/.../ui/StatusBar.kt:169`
   Composable privado `GpsStatus` colide nominalmente com o enum
   `core.model.GpsStatus`; `GpsStatusIcon` evitaria ambiguidade.
