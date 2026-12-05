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
| `pack/places.db` | pendente | em execução |

Pacote parcial: **~9,4 GB** (sem `places.db`). Requisitos: **~50 GB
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

Pipeline **gerado e em verificação** (2026-12-05): imagem Docker
compilada, `brasil.pmtiles` (6,15 GB), `brasil.valhalla.tar` (3,23 GB)
e assets de estilo prontos; `places.db` em geração. Falta
`make_manifest` + `make verify` e a instalação na unidade (🧑).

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

## Pendências 🧑

- [x] Rodar `docker-build` e gerar o pacote (pmtiles + valhalla + assets)
- [ ] `places.db` concluir sem estouro de memória/erros
- [ ] `make_manifest` + `make verify` passar (checksums + golden + header PMTiles + rota)
- [ ] `make install` na unidade e conferir checksums no app (Etapa 7)
- [ ] Medir tempo total e tamanhos reais → atualizar este documento
