# Pipeline de dados — pacote offline do Brasil

> Etapa 6 do plano. Documenta o que foi medido, como reproduzir e como
> atualizar o pacote de dados offline (mapa PMTiles, tiles Valhalla,
> `places.db`, assets de estilo, `manifest.json`).

## Medições na máquina do projeto (2026-12-04)

| Recurso | Valor |
|---------|-------|
| SO | Windows + WSL2 (Docker Desktop 29.2.1) |
| Disco livre (D:) | **471 GB** |
| Docker | instalado; daemon precisa ser iniciado manualmente |

Requisitos estimados para gerar o pacote: **~50 GB livres** e
**≥ 16 GB RAM** (build do Valhalla usa todos os núcleos). Tempo
estimado da primeira geração: **~3–8 h** (dominada por
`valhalla_build_tiles` e `build_places_db.py`).

## Componentes

- `tools/data-pipeline/Dockerfile` — imagem `carlauncher-pipeline`
  (Debian bookworm + Valhalla 3.9.2 compilado + pmtiles CLI +
  osmium-tool + pyosmium).
- `tools/data-pipeline/pipeline.env` — versões/URLs fixadas.
- `tools/data-pipeline/scripts/` — download, tiles Valhalla, assets,
  índice places.db, manifest, verificação.
- `tools/data-pipeline/styles/` — `light.json`/`dark.json` com
  placeholders `{{PMTILES_URL}}`, `{{GLYPHS_URL}}`, `{{SPRITE_URL}}`.
- `tools/data-pipeline/tests/golden_queries.json` — 20 consultas ouro.
- `tools/data-pipeline/install_to_device.sh` — `adb push` do pacote.

## Decisões

- **PMTiles via `pmtiles extract` do build diário Protomaps** (não
  Planetiler) — ADR 0004.
- **Valhalla 3.9.2** = submodule do `valhalla-mobile` 0.6.6 (R6).
- **Tiles Valhalla em arquivo único `.tar`** (`valhalla_build_extract`)
  para `adb push` rápido — ADR 0004.
- **`places.db` FTS5** com `unicode61 remove_diacritics 2` +
  normalização de abreviaturas pt-BR; coluna `importance` para
  ranking — compensa endereços esparsos (R11).

## Estado da execução

O pipeline está **implementado e reproduzível**, mas a geração
completa do pacote (horas de CPU + downloads de ~2 GB de OSM) fica a
cargo do dono do PC — ver `tools/data-pipeline/README.md` para os
comandos exatos (`make docker-build && make all && make install`).
O `verify_pack.py` deve passar antes de instalar na unidade (🧑).

## Pendências 🧑

- [ ] Rodar `make docker-build` e `make all` na máquina do projeto
- [ ] `make verify` passar (checksums + golden + header PMTiles + rota)
- [ ] `make install` na unidade e conferir checksums no app (Etapa 7)
- [ ] Medir tempo total e tamanhos reais → atualizar este documento
