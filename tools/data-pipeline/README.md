# Data pipeline — pacote offline do Brasil

> Escopo: Etapa 6 do plano. Gera de forma **reproduzível** o pacote de
> dados offline instalado na unidade: mapa vetorial PMTiles, tiles de
> roteamento Valhalla, índice de busca `places.db` (SQLite+FTS5),
> assets de estilo e `manifest.json` com SHA-256.

## O que o pacote contém (`pack/`)

| Arquivo | Origem | Tamanho estimado |
|---------|--------|------------------|
| `brasil.pmtiles` | `pmtiles extract` do build diário Protomaps (bbox Brasil) | ~2–5 GB |
| `brasil.valhalla.tar` | `valhalla_build_tiles` + `valhalla_build_extract` sobre o `brazil-latest.osm.pbf` | ~10–20 GB |
| `places.db` | `build_places_db.py` (osmium → SQLite FTS5) | ~0,5–1 GB |
| `fonts/` | glyphs PBF (Noto Sans Regular/Bold/Italic, faixas 0–255) | ~100 MB |
| `sprites/` | sprite JSON+PNG @1x/@2x/@3x do basemap Protomaps | ~5 MB |
| `light.json` / `dark.json` | estilos com placeholders `{{PMTILES_URL}}` etc. | KB |
| `manifest.json` | gerado por `make_manifest.py` | KB |

**Total estimado: ~15–25 GB** — cabe com folga nos 64 GB da unidade
(medido na máquina do projeto: 471 GB livres em D:; ver
`docs/data-pipeline.md`).

## Versões fixadas (risco R6)

- **Valhalla 3.9.2** — mesma versão do submodule do
  `valhalla-mobile` **0.6.6** (`io.github.rallista`). Tiles gerados por
  versão diferente podem não carregar no app. Se a versão do app mudar,
  atualizar `VALHALLA_VERSION` em `pipeline.env` e **regerar os tiles**.
- `pipeline.env` concentra URLs/datas — não usar `latest` implícito.

## Pré-requisitos (🧑)

- Docker Desktop (Linux engine) — validado: Docker 29.2.1 + WSL2.
- ~50 GB livres em disco (OSM ~1–2 GB + tiles ~10–20 GB + pmtiles
  ~2–5 GB + places.db ~1 GB + imagens Docker).
- RAM: o build do Valhalla usa todos os núcleos; ≥ 16 GB recomendados.
- ~3–8 h de processamento na primeira geração (maior parte: tiles
  Valhalla + índice FTS5).

## Uso

> `make` não existe no Git Bash do Windows — rode dentro do **WSL2**
> (onde o Docker Desktop também está disponível) ou chame o `docker
> run` diretamente (ver alternativa abaixo).

```sh
cd tools/data-pipeline
make docker-build   # uma vez: compila Valhalla 3.9.2 + pmtiles + osmium
make download       # brazil-latest.osm.pbf do Geofabrik + .meta
make valhalla       # valhalla_build_config → build_tiles → build_extract
make map            # pmtiles extract + glyphs + sprites + estilos
make search         # places.db (FTS5)
make manifest       # manifest.json com SHA-256
make verify         # verify_pack.py (checksums + golden + pmtiles header + rota)
make all            # tudo acima em sequência
make install        # adb push para /sdcard/Android/data/{APP_ID}/files/maps/brasil/
```

Alternativa: `docker run --rm -v "$PWD:/work" -w /work carlauncher-pipeline <script>`.

## Atualização (a cada 3–6 meses)

1. Editar `pipeline.env`: nova `PMTILES_DATE` (build.protomaps.com) —
   o `brazil-latest.osm.pbf` já aponta para o extrato mais recente.
2. `make all` do zero (ou reutilizar `work/` para etapas baratas).
3. `make install` na unidade; o app valida checksums do `manifest.json`.

## Licenças dos dados

- **OSM** (extrato Geofabrik): © OpenStreetMap contributors, **ODbL** —
  atribuição obrigatória no app (tela Sobre, regra 11 do AGENTS.md).
- **Protomaps**: build diária derivada de OSM, mesma ODbL + crédito
  Protomaps; estilos/glyphs/sprites do basemap (Noto Sans = SIL OFL 1.1).
- **Valhalla**: MIT (tiles gerados localmente, sem serviço remoto).

## Validação

`verify_pack.py` confere: SHA-256 de todos os arquivos do manifest,
20 consultas "ouro" (`tests/golden_queries.json`) em `places.db`,
cabeçalho PMTiles e — com `--valhalla` — uma rota de teste
(BH → Contagem) via `valhalla_service`.
