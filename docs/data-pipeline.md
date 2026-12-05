# Pipeline de dados — pacote offline do Brasil

> Etapa 6 do plano. Documenta o que foi medido, como reproduzir e como
> atualizar o pacote de dados offline (mapa PMTiles, tiles Valhalla,
> `places.db`, assets de estilo, `manifest.json`).

## Medições na máquina do projeto (2026-12-04/05)

| Recurso | Valor |
|---------|-------|
| SO | Windows + WSL2 (Docker Desktop 29.2.1) |
| Disco livre (D:) | **471 GB** |
| Docker | instalado; daemon precisa ser iniciado manualmente |
| `.wslconfig` | **`memory=26GB` obrigatório** — o default (~15,5 GB) derrubou a VM no estágio `enhance` do `build_tiles` |

Resultados reais da primeira geração (2026-12-05):

| Artefato | Tamanho | Tempo aprox. |
|----------|---------|--------------|
| `work/brazil-latest.osm.pbf` | 2,11 GB | ~17 min (Geofabrik) |
| `pack/brasil.pmtiles` | **6,15 GB** | ~7 min (extract, 2ª tentativa) |
| `pack/brasil.valhalla.tar` | **3,23 GB** | ~1 h (`build_tiles` 12 threads; resume em `enhance` após crash) |
| `pack/fonts` + `pack/sprites` | ~11 MB | sparse checkout `basemaps-assets` |
| `pack/places.db` | **649 MB** (4.915.296 lugares) | ~1 h 40 (`build_places_db`, pico ~22 GiB RAM) |
| `pack/manifest.json` | — | 777 arquivos, **10,04 GB** total |

Pacote final: **~10,0 GB**. Requisitos: **~50 GB
livres** e **≥ 16 GB RAM no WSL** (build do Valhalla usa todos os
núcleos; com 15,5 GB a VM reinicia no `enhance`).

## Componentes

- `tools/data-pipeline/Dockerfile` — imagem `carlauncher-pipeline`
  (Ubuntu 24.04 + Valhalla 3.9.2 compilado com patch local + pmtiles
  CLI + osmium-tool + pyosmium).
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

Pipeline **gerado e verificado** (2026-12-05): `make verify` →
**PASS** — 777 checksums SHA-256, 20/20 consultas golden, header
PMTiles v3 OK. Rota de teste Valhalla **pulada** (`valhalla_service`
não é compilado com `ENABLE_SERVICES=OFF`) — coberta no teste na
unidade (Etapa 7). Falta `make install` (🧑).

Ajustes finos pós-geração:

- **`places.db`**: removidas 113.560 vias de classes não-navegáveis
  (`service`, `footway`, `platform`, `cycleway` etc. — ver
  `ROAD_SKIP_CLASSES` no indexador) que competiam com POIs; ranking
  de referência definido no `verify_pack.py`: `place/` primeiro,
  depois bm25, `importance` como desempate — a app deve usar a mesma
  ordenação na busca (Etapa 7).

Incidentes resolvidos durante a geração (detalhes nos commits
`3fa4df8`/`bedf446`):

- **Docker/WSL travado**: `dockerd` pendurado em `__request_module`
  (netfilter) — resolvido com `wsl --shutdown` + `.wslconfig`
  `memory=26GB`.
- **`libprime-server-dev` inexistente**: `ENABLE_SERVICES=OFF` —
  prime_server só é exigido por services; usamos só data tools.
- **`<format>` ausente**: base trocada para Ubuntu 24.04 (GCC 13).
- **Submódulos `third_party/` vazios**: `git clone --recurse-submodules`.
- **SIGSEGV no estágio `enhance`**: bug upstream (`UpdateTurnLanes`
  faz `.back()` em vetor vazio) — patch local em
  `tools/data-pipeline/patches/`.
- **CRLF nos scripts**: `.gitattributes` com `eol=lf`.
- **pyosmium 4.x**: `NodeLocationsForWays` passou a exigir um
  `LocationTable` explícito (`osmium.index.create_map`) — corrigido em
  `b1d4c51` e validado com PBF sintético. Pico de RAM ~22 GiB no índice
  de nós (estável na fase de vias); se OOMar, trocar para
  `sparse_mmap_array,<arquivo>` (file-backed) + inserts em chunks.

## Pendências 🧑

- [x] Rodar `docker-build` e gerar o pacote (pmtiles + valhalla + assets)
- [x] `places.db` concluir sem estouro de memória/erros (649 MB, 4,9 mi lugares)
- [x] `make_manifest` + `make verify` passar (checksums + golden + header PMTiles)
- [ ] `make install` na unidade e conferir checksums no app (Etapa 7)
- [x] Medir tempo total e tamanhos reais → atualizar este documento
