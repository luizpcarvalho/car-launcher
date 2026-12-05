# ADR 0007 — Widgets flutuantes adiados (Etapa 11, tarefa 11.4)

## Status

Aceito (adiamento) — 2026-12-06.

## Contexto

A tarefa 11.4 previa widgets flutuantes (velocidade/mídia/bússola sobre
outros apps) via `SYSTEM_ALERT_WINDOW`, marcados como **opcionais**:
"implementar só se a unidade permitir e o dono quiser".

## Decisão

**Não implementar nesta etapa.** Motivos:

- A permissão `SYSTEM_ALERT_WINDOW` exige concessão manual em
  Configurações do sistema em muitas ROMs — atrito alto para o uso
  diário inicial.
- Sobrepõe janelas de outros apps, o que pode ser percebido como
  invasivo e aumenta a superfície de bugs de ciclo de vida (janela
  precisa sumir com a tela).
- O split view da própria tela de navegação (tarefa 11.2) já cobre o
  caso de uso principal: mídia visível durante a navegação.

A tarefa 11.5 (`AppWidgetHost`, widgets de terceiros) já estava fora do
escopo inicial do spec.

## Consequências

- Nenhuma dependência nova; nenhum item em `docs/testes-no-carro.md`.
- Se o uso real mostrar necessidade (ex.: velocidade sempre visível
  sobre o Waze/Google Maps de terceiros), reabrir com um spike da ROM
  da unidade antes de implementar.
