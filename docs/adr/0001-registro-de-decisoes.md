# ADR 0001 — Registro de decisões

- Data: 2026-12-04
- Status: aceita

## Contexto

O projeto precisa de um local padronizado para registrar decisões de arquitetura,
conforme regra 13 da seção 4 do plano de desenvolvimento.

## Decisão

ADRs ficam em `docs/adr/NNNN-titulo.md`, no formato do Anexo A do plano
(contexto, decisão, alternativas, consequências). O primeiro ADR (0001) é este
registro; decisões de SDK/ABI estão em 0002 e a de applicationId também.

## Alternativas consideradas

- Manter decisões apenas no Git: rejeitado, perde contexto e motivação.

## Consequências

Toda decisão relevante ganha um arquivo; o CHANGELOG resume o efeito.
