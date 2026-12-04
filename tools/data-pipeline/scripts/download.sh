#!/usr/bin/env bash
# 6.2 — Download do extrato OSM do Brasil (Geofabrik) + registro da data.
set -euo pipefail
cd "$(dirname "$0")/.."
# shellcheck disable=SC1091
source pipeline.env

mkdir -p work
echo "Baixando ${OSM_PBF_URL} ..."
curl -fL --retry 3 -o "work/${OSM_PBF_FILE}" "${OSM_PBF_URL}"

# Data do extrato: o Geofabrik embute no nome do arquivo "latest"; a data
# real do extrato e registrada pelo HTTP Last-Modified ou pela data do
# download (aproximacao documentada no manifest).
LAST_MOD=$(curl -fsSI "${OSM_PBF_URL}" | grep -i '^last-modified:' | cut -d' ' -f2- | tr -d '\r' || true)
{
    echo "url=${OSM_PBF_URL}"
    echo "file=${OSM_PBF_FILE}"
    echo "downloaded_at=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "last_modified=${LAST_MOD:-unknown}"
    ls -l "work/${OSM_PBF_FILE}"
    sha256sum "work/${OSM_PBF_FILE}"
} | tee "work/${OSM_PBF_FILE}.meta"
echo "OK: work/${OSM_PBF_FILE}"
