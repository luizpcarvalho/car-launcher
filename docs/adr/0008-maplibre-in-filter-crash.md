# 0008 — Filtros `in` do MapLibre via `any(eq)`

- Data: 2026-12-06
- Status: aceita

## Contexto

No emulador (API 29, MapLibre Android 13.8.0), o app morria com SIGSEGV
nativo ao montar o mini-mapa: `mln::android::Layer::setFilter` dentro de
`LineLayer.withFilter`, sempre na primeira camada filtrada por `in`
(`basemap-boundaries`). O estilo JSON do pacote usa a mesma expressão
`in` sem problema — a falha só ocorre quando o filtro é montado pela API
Java (`Expression.`in`(get, literal(lista))` →
`["in",["get","kind"],["literal",[...]]]`).

## Decisão

`kindIs`/`kindDetailIs` em `MapLayers.kt` usam
`Expression.any(eq(campo, v1), eq(campo, v2), ...)` em vez de
`Expression.in`. Semanticamente equivalente para listas de strings.

## Alternativas consideradas

- Manter `in` e subir a versão do MapLibre: a 13.8.0 é a mais recente;
  não há release posterior com correção conhecida.
- `Expression("in", get, *values)`: gera a forma legada
  `["in",key,v0,...]`, mas depende de internals não documentados do SDK.

## Consequências

- Filtros geram `any` de `eq` (JSON maior, irrelevante para ~18 camadas).
- Se o bug for corrigido upstream, dá para voltar ao `in` (mais legível).
- Validado no emulador: todas as camadas sobem sem crash. Pendente 🧑:
  confirmar na unidade TS18.
