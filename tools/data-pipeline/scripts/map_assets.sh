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
# Sem resume: erros HTTP/2 transitorios (PROTOCOL_ERROR) abortam o stream,
# entao tentamos ate 3 vezes. Se o arquivo ja existe (extract concluido),
# pula — permite rodar so a parte de assets sem re-baixar 6 GB.
if [[ -f "${PACK_DIR}/${PMTILES_FILE}" ]]; then
    echo "== ${PMTILES_FILE} ja existe — pulando extract =="
else
    for attempt in 1 2 3; do
        if pmtiles extract "${PMTILES_URL}" "${PACK_DIR}/${PMTILES_FILE}" ${BBOX_ARG}; then
            break
        fi
        [[ $attempt -lt 3 ]] || { echo "ERRO: pmtiles extract falhou 3x" >&2; exit 1; }
        echo "tentativa ${attempt} falhou — repetindo em 10s" >&2
        sleep 10
    done
fi

echo "== Baixando glyphs + sprites (basemaps-assets, sparse checkout) =="
# Os glyphs do Protomaps sao arquivos por faixa de glifos (ex.: 0-255.pbf,
# 1024-1279.pbf), nao por codepoint — por isso o download e via sparse
# checkout do repo basemaps-assets. Sprites: variantes light/dark por
# estilo (@1x/@2x/@3x quando existir).
ASSETS_DIR="work/basemaps-assets"
if [[ ! -d "$ASSETS_DIR/.git" ]]; then
    git clone --depth 1 --filter=blob:none --sparse \
        https://github.com/protomaps/basemaps-assets "$ASSETS_DIR"
fi
(
    cd "$ASSETS_DIR"
    git sparse-checkout set fonts "sprites/v4"
)

# Fontstacks existentes no basemaps-assets (nao ha "Bold" — "Medium" faz
# o papel de semibold nos estilos Protomaps).
FONTSTACKS=("Noto Sans Regular" "Noto Sans Medium" "Noto Sans Italic")
for fs in "${FONTSTACKS[@]}"; do
    src="$ASSETS_DIR/fonts/$fs"
    [[ -d "$src" ]] || { echo "aviso: fontstack '$fs' ausente no repo" >&2; continue; }
    mkdir -p "${PACK_DIR}/fonts/$fs"
    cp "$src"/*.pbf "${PACK_DIR}/fonts/$fs/"
done

# Sprites por variante de estilo — inclui @2x/@3x (o glob `${variant}.*`
# nao casa `light@2x.json`, por isso usamos `${variant}*`).
for variant in light dark; do
    mkdir -p "${PACK_DIR}/sprites"
    for f in "$ASSETS_DIR"/sprites/v4/${variant}*; do
        [[ -e "$f" ]] && cp "$f" "${PACK_DIR}/sprites/"
    done
done

echo "== Copiando estilos com placeholders =="
cp styles/light.json "${PACK_DIR}/light.json"
cp styles/dark.json "${PACK_DIR}/dark.json"

echo "OK: pacote em ${PACK_DIR}/ (pmtiles + fonts + sprites + estilos)"
