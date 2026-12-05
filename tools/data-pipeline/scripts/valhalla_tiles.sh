#!/usr/bin/env bash
# 6.3 — Tiles de roteamento Valhalla para o Brasil.
# Gera valhalla.json, compila os tiles e (opcional) empacota em arquivo
# unico via valhalla_build_extract — preferido para adb push (milhares de
# arquivos soltos sao lentos). Decisao registrada no README/ADR.
set -euo pipefail
cd "$(dirname "$0")/.."
# shellcheck disable=SC1091
source pipeline.env

PBF="work/${OSM_PBF_FILE}"
TILES_DIR="work/valhalla-tiles"
EXTRACT="${PACK_DIR}/brasil.valhalla.tar"

[[ -f "$PBF" ]] || { echo "ERRO: $PBF nao existe — rode 'make download'"; exit 1; }

echo "== Gerando configuracao Valhalla ${VALHALLA_VERSION} =="
mkdir -p work/valhalla-config
valhalla_build_config \
    --mjolnir-tile-dir "$TILES_DIR" \
    --mjolnir-tile-extract "" \
    --mjolnir-admin "" \
    --mjolnir-timezone "" \
    --mjolnir-traffic-extract "" \
    -o work/valhalla-config/valhalla.json

# O valhalla_build_config gera um JSON com caminhos relativos; ajustamos
# os caminhos absolutos do container (/work).
python3 - <<'PY'
import json
p = "work/valhalla-config/valhalla.json"
cfg = json.load(open(p))
# No container /work = tools/data-pipeline, entao "work/..." relativo
# resolve para /work/work/... — o tile_dir absoluto precisa refletir isso.
cfg["mjolnir"]["tile_dir"] = "/work/work/valhalla-tiles"
cfg["mjolnir"]["tile_extract"] = ""
cfg["mjolnir"]["admin"] = ""
json.dump(cfg, open(p, "w"), indent=2)
PY

echo "== Compilando tiles (lento: varias horas para o Brasil) =="
# STAGE_ARGS permite retomar de um estágio (ex.: STAGE_ARGS="-s enhance"
# após crash na etapa enhance — os tiles dos estágios anteriores ficam
# em work/valhalla-tiles).
valhalla_build_tiles \
    ${STAGE_ARGS:-} \
    -c work/valhalla-config/valhalla.json \
    "$PBF"

mkdir -p "$PACK_DIR"
echo "== Empacotando tiles em arquivo unico =="
valhalla_build_extract \
    -c work/valhalla-config/valhalla.json \
    -e "${EXTRACT}" -O -b "${BBOX}"

echo "OK: ${EXTRACT}"
