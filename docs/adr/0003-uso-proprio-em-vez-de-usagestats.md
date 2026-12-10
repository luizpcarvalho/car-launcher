# ADR 0003 — Estatísticas de uso próprias em vez de UsageStatsManager

- Data: 2026-12-04
- Status: aceita

## Contexto

A ordenação "mais usados" e "recentes" da grade (tarefa 2.3) poderia usar
`UsageStatsManager`, que exige a permissão especial
`PACKAGE_USAGE_STATS` (concedida só pelos ajustes do sistema, sem diálogo de
permissão padrão). Na unidade TS18 essa tela pode não existir ou ter fluxo
diferente por ROM (ver spike S5 da Etapa 0 para telas de permissão ausentes).

## Decisão

O próprio launcher registra os lançamentos: `AppUsageDao.recordLaunch()`
incrementa `app_usage` (contagem + timestamp) a cada abertura bem-sucedida
de app. Como a TS18 roda SQLite antigo sem suporte a `ON CONFLICT ...
DO UPDATE` (upsert exige SQLite >= 3.24), o DAO faz UPDATE e, se 0 linhas,
INSERT. As ordenações `MOST_USED`/`RECENT` leem essa tabela via
`AppListSorter` (em `core:common`, testável em JVM).

## Alternativas consideradas

- `UsageStatsManager`: dados de todos os apps mesmo os abertos por outros
  launchers, mas depende de permissão especial e de consentimento do usuário;
  descartado pela fragilidade em ROMs de unidade.
- Só ordenar por "últimos usados nesta sessão": mais simples, mas perde o
  histórico entre reinícios do carro (que desligam o app com frequência).

## Consequências

- Ordenação reflete apenas o uso dentro do Car Launcher — aceitável, pois ele
  será o launcher padrão.
- Tabela pequena (um registro por pacote); sem custo relevante.
- Se no futuro houver necessidade de uso global, reabrir a decisão.
