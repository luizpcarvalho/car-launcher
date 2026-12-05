# ADR 0005 — Motor de roteamento: valhalla-mobile 0.6.6 (Valhalla 3.9.2)

## Contexto

A Etapa 8 precisa calcular rotas offline com alternativas, instruções
pt-BR e opções de custo (pedágio, terra). O pacote de dados da Etapa 6
foi gerado com **Valhalla 3.9.2** (`tools/data-pipeline/pipeline.env`).

## Decisão

Usar `io.github.rallista:valhalla-mobile:0.6.6` (Maven Central), que
embarca o Valhalla **3.9.2** — mesma versão dos tiles, eliminando o
risco R6 de incompatibilidade tiles↔engine. O AAR (~130 MB com todas
as ABIs) é pesado, mas traz `libvalhalla` nativo pronto, sem build
custom.

## Alternativas consideradas

- **Valhalla via JNI próprio**: exigiria compilar o motor C++ no
  pipeline Android — semanas de trabalho, já cobertas pela lib.
- **GraphHopper/OSRM**: nenhum tem tiles compatíveis com o pipeline
  PMTiles+Valhalla já construído; exigiria novo pipeline de dados.
- **Mapbox/Valhalla hospedado**: viola RNF-01 (sem rede em runtime).

## Consequências

- Os modelos Kotlin gerados (`valhalla-models` 0.6.0) ficam **só em
  runtime** (não expostos no compile classpath da lib); declaramos
  `valhalla-models-config:0.6.0` explicitamente para o tipo
  `ValhallaConfig`.
- O spec OpenAPI da lib **não expõe** `exclude_unpaved` (existe no
  `proto/options.proto` do Valhalla 3.9.2) nem o array `alternate` da
  resposta — por isso a requisição é montada em JSON manual e enviada
  via `Valhalla.routeRaw()`; a resposta é parseada com `org.json`.
- Chamadas nativas são bloqueantes e serializadas pela lib: executamos
  em `Dispatchers.Default` com timeout de 60 s; cancelamento de
  coroutine externa propaga, mas a chamada nativa em curso não é
  interrompida (documentado em `ValhallaRoutingEngine`).
- O ator mmap o `brasil.valhalla.tar` (~3,2 GB) uma única vez, em
  segundo plano (`warmup()` no `Application.onCreate`).

## Verificação

- Compatibilidade de versões confirmada: release 0.6.6 do
  valhalla-mobile declara Valhalla 3.9.2 (badge/README e
  `docs/src/bumping-valhalla.md`).
- `pt-BR` existe em `ValhallaLanguages.ptMinusBR`; enviado
  `"language":"pt-BR"` na requisição.
- Parâmetros conferidos no fonte 3.9.2: `use_tolls`,
  `exclude_unpaved` (`proto/options.proto` + `dynamiccost.cc`).
- Validação real de rota na unidade: pendente 🧑
  (`docs/testes-no-carro.md` §Roteamento).
