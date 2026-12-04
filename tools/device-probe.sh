#!/usr/bin/env bash
# Etapa 0, tarefa 0.2 — sonda do dispositivo TS18 via ADB.
# Uso: ./tools/device-probe.sh > saida.txt   (depois colar em docs/device-profile.md)
# Requer: adb no PATH e a unidade conectada (`adb devices`).
set -euo pipefail

if ! command -v adb >/dev/null 2>&1; then
    echo "ERRO: adb nao encontrado no PATH" >&2
    exit 1
fi

if [ "$(adb devices | awk 'NR>1 && $2=="device"' | wc -l)" -eq 0 ]; then
    echo "ERRO: nenhuma unidade autorizada. Rode 'adb devices' e aceite o prompt na unidade." >&2
    exit 1
fi

echo "===== Android / API ====="
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.build.fingerprint
adb shell getprop ro.product.model
adb shell getprop ro.product.manufacturer

echo "===== ABIs (32 vs 64 bits) ====="
adb shell getprop ro.product.cpu.abilist
adb shell getprop ro.product.cpu.abilist32
adb shell getprop ro.product.cpu.abilist64

echo "===== Tela ====="
adb shell wm size
adb shell wm density

echo "===== Memoria e armazenamento ====="
adb shell "head -3 /proc/meminfo"
adb shell "df -h /sdcard"

echo "===== Launcher atual ====="
adb shell "cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME"

echo "===== Google / TTS ====="
adb shell "pm list packages | grep -i -E 'gms|vending|tts'" || true
adb shell "settings get secure tts_default_synth" || true

echo "===== Sensores ====="
adb shell "dumpsys sensorservice | head -80"

echo "===== GPS ====="
adb shell "dumpsys location | head -80"

echo "===== Midia ====="
adb shell "dumpsys media_session | head -60"
