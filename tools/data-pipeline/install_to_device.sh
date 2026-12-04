#!/usr/bin/env bash
# 6.9 — Instala o pacote na unidade via adb push.
# Uso: ./install_to_device.sh [serial]   (serial opcional; senao o unico device)
set -euo pipefail
cd "$(dirname "$0")"

APP_ID="${APP_ID:-app.carlauncher}"
# Em debug o applicationId ganha sufixo .debug — ajustar se necessario.
REMOTE="/sdcard/Android/data/${APP_ID}/files/maps/brasil"
PACK="pack"

ADB="adb"
if [[ -n "${1:-}" ]]; then ADB="adb -s $1"; fi

[[ -d "$PACK" ]] || { echo "ERRO: $PACK/ nao existe — gere o pacote antes"; exit 1; }
[[ -f "$PACK/manifest.json" ]] || { echo "ERRO: manifest.json ausente"; exit 1; }

echo "== Criando diretorio remoto =="
$ADB shell "mkdir -p '$REMOTE'"

echo "== Enviando pacote (pode demorar: varios GB) =="
# Um push por arquivo de topo para nao depender de recursao do adb push.
$ADB push "$PACK/." "$REMOTE/"

echo "== Verificando tamanhos remotos =="
$ADB shell "du -sh '$REMOTE'"
$ADB shell "ls -lh '$REMOTE'"

echo "Concluido. Confira manifest.json no app (Etapa 7) para validacao"
echo "de checksums dentro do dispositivo."
