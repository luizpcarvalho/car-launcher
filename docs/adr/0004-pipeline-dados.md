# ADR 0004 — Pipeline de dados: PMTiles extract e tiles Valhalla empacotados

- **Status:** aceito
- **Data:** 2026-12-04
- **Etapa:** 6

## Contexto

O pacote offline precisa de (a) mapa vetorial, (b) tiles de roteamento
Valhalla compatíveis com o `valhalla-mobile` embarcado no app, e
(c) um índice de busca. O plano pedia decidir entre PMTiles extraído do
Protomaps vs. Planetiler próprio, e entre diretório de tiles vs.
arquivo único para o Valhalla.

## Decisão

1. **Mapa: `pmtiles extract` do build diário do Protomaps** (e não
   Planetiler sobre o `.osm.pbf`). Motivos: o build diário já usa o
   esquema de camadas dos estilos Protomaps que adotamos (ADR pendente
   na Etapa 7), o extract por bbox é uma operação de range requests
   rápida e reproduzível, e evita manter um pipeline Planetiler
   (Java + perfil próprio). Custo: dependência da disponibilidade do
   build diário — mitigado fixando `PMTILES_DATE` no `pipeline.env`.
2. **Valhalla: arquivo único `brasil.valhalla.tar`** via
   `valhalla_build_extract`. Motivos: `adb push` de dezenas de
   milhares de arquivos é lento e frágil; o app pode apontar o
   `tile_extract` para o tar. Versão fixada em **3.9.2** (submodule do
   `valhalla-mobile` 0.6.6 — risco R6).
3. **Busca: `places.db` SQLite FTS5** gerado por pyosmium no mesmo
   container, com normalização pt-BR e coluna `importance` para
   ranking (rua+cidade funciona mesmo com endereços esparsos — R11).

## Consequências

- Pipeline inteiro roda em uma imagem Docker (`carlauncher-pipeline`);
  `make all` reproduz o pacote do zero.
- Se o app adotar versão diferente do `valhalla-mobile`, os tiles
  precisam ser regerados com a versão correspondente (verificar por
  script em `verify_pack.py`/`manifest.json`).
- O `places.db` cobre somente o que o OSM tem; endereços com número
  são esparsos no Brasil — a busca deve priorizar rua + município.
