#!/usr/bin/env bash
# 6.6 — Wrapper que le pipeline.env e roda o indexador places.db.
set -euo pipefail
cd "$(dirname "$0")/.."
# shellcheck disable=SC1091
source pipeline.env

PBF="work/${OSM_PBF_FILE}"
[[ -f "$PBF" ]] || { echo "ERRO: $PBF nao existe — rode 'make download'"; exit 1; }
mkdir -p "${PACK_DIR}"
python3 scripts/build_places_db.py "$PBF" "${PACK_DIR}/places.db"
