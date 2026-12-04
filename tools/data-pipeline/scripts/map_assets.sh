#!/usr/bin/env bash
# 6.4 + 6.5 — brasil.pmtiles (extract do Protomaps diario) + assets do
# estilo (glyphs, sprites) e estilos light/dark com placeholders.
set -euo pipefail
cd "$(dirname "$0")/.."
# shellcheck disable=SC1091
source pipeline.env

mkdir -p "${PACK_DIR}" "work/style/fonts" "work/style/sprites"
BBOX_ARG="--bbox=${BBOX}"

echo "== Extraindo ${PMTILES_FILE} do build Protomaps ${PMTILES_DATE} =="
# pmtiles extract faz range requests no arquivo remoto; a saida e um
# PMTiles novo so com o bbox pedido. Fonte: build diaria Protomaps
# (esquema compativel com os estilos basemaps — ver ADR 0004).
pmtiles extract "${PMTILES_URL}" "${PACK_DIR}/${PMTILES_FILE}" ${BBOX_ARG}

echo "== Baixando glyphs (fontstacks usados pelos estilos Protomaps) =="
GLYPH_BASE="https://protomaps.github.io/basemaps-assets/fonts"
FONTSTACKS=("Noto%20Sans%20Regular" "Noto%20Sans%20Bold" "Noto%20Sans%20Italic")
for fs in "${FONTSTACKS[@]}"; do
    mkdir -p "work/style/fonts/${fs}"
    for range in $(seq 0 255); do
        printf -v r "%03d" "$range"
        curl -fsSL -o "work/style/fonts/${fs}/${r}.pbf" \
            "${GLYPH_BASE}/${fs}/${r}.pbf" || {
            echo "aviso: glyph ${fs}/${r}.pbf ausente — seguindo" >&2
        }
    done
    # Copia para o pacote somente os ranges realmente baixados.
    mkdir -p "${PACK_DIR}/fonts/${fs}"
    cp work/style/fonts/${fs}/*.pbf "${PACK_DIR}/fonts/${fs}/" 2>/dev/null || true
done

echo "== Baixando sprites =="
# Sprites do basemap Protomaps (v4) — JSON + PNG @1x/@2x/@3x.
for scale in "" "@2x" "@3x"; do
    curl -fsSL -o "${PACK_DIR}/sprites/sprite${scale}.json" \
        "https://protomaps.github.io/basemaps-assets/sprites/v4/sprite${scale}.json"
    curl -fsSL -o "${PACK_DIR}/sprites/sprite${scale}.png" \
        "https://protomaps.github.io/basemaps-assets/sprites/v4/sprite${scale}.png"
done

echo "== Copiando estilos com placeholders =="
cp styles/light.json "${PACK_DIR}/light.json"
cp styles/dark.json "${PACK_DIR}/dark.json"

echo "OK: pacote em ${PACK_DIR}/ (pmtiles + fonts + sprites + estilos)"
