# Review: velocidade inteira e teto de fonte no card

- Plano: não há arquivo de plano dedicado em `docs/specs/` — ajuste pedido
  diretamente (remover casa decimal e limitar o auto-size para "300 km/h"
  caber em tamanho quase cheio).
- Commit revisado: `711d86a`.
- Data: 2026-12-08

## Hints for a reviewer

`speedKmh` mudou de `Float?` para `Int?` em todo o pipeline
(`LocationSlice` → `DashboardUiState` → texto do card), com o round
`mps * 3.6` direto para inteiro. O `maxFontSize` do `TextAutoSize` caiu de
64sp para 52sp, valor estimado para "300 km/h" (8 glifos) caber na coluna
estreita do dashboard.

## General

Diff pequeno e coerente: o tipo mudou em todos os pontos do pipeline e não
há outros consumidores de `speedKmh` (conferido via grep — só o card usa).
A mudança de tipo é interna ao `DashboardUiState`, sem persistência, então
não há risco de compatibilidade. O comentário explicando o 52sp é útil.

Única observação de comportamento, não bloqueante: velocidades abaixo de
0.5 km/h agora arredondam para "0 km/h" (antes mostrava "0.3 km/h" etc.).
Para um velocímetro de carro isso é irrelevante na prática.

## Comments

(nenhum)

## Issue Summary

Sem issues.
