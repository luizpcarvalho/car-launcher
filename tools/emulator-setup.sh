#!/usr/bin/env bash
# Cria os AVDs de teste do plano (secao 5.4) e imprime os proximos passos.
#
# Perfis criados (todos Android 10 / API 29, alinhados a unidade TS18):
#   car-api29-tablet   1280x720  densidade 240  RAM 4 GB  (perfil principal)
#   car-api29-small    1024x600  densidade 160  RAM 4 GB  (tela menor)
#   car-api29-lowram   1280x720  densidade 240  RAM 2 GB  (pressao de memoria)
#
# Uso (Git Bash no Windows ou Linux/macOS):
#   ./tools/emulator-setup.sh
#
# Requisitos: Android SDK com cmdline-tools (sdkmanager/avdmanager) e
# system image "system-images;android-29;google_apis;x86_64" instalado
# (o script tenta instalar via sdkmanager se faltar).
set -euo pipefail

AVD_IMAGE="system-images;android-29;google_apis;x86_64"
API_LEVEL="29"

# --- localizar o SDK -------------------------------------------------------
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f local.properties ]; then
    SDK="$(grep -E '^sdk\.dir=' local.properties | cut -d= -f2- | tr -d '\\r' | sed 's#\\\\#/#g')"
fi
if [ -z "$SDK" ]; then
    echo "ERRO: ANDROID_HOME nao definido e sdk.dir ausente em local.properties" >&2
    exit 1
fi
# Git Bash no Windows: converte C:\... para /c/... se cygpath existir
if command -v cygpath >/dev/null 2>&1; then
    SDK="$(cygpath -u "$SDK")"
fi
SDK="${SDK%/}"

echo "SDK: $SDK"

# --- localizar as ferramentas ------------------------------------------------
find_tool() {
    local name="$1"
    for candidate in \
        "$SDK/cmdline-tools/latest/bin/$name" \
        "$SDK/cmdline-tools/bin/$name" \
        "$SDK/tools/bin/$name"; do
        [ -f "$candidate" ] && { echo "$candidate"; return 0; }
    done
    return 1
}

SDKMANAGER="$(find_tool sdkmanager || true)"
AVDMANAGER="$(find_tool avdmanager || true)"

if [ -z "$SDKMANAGER" ] || [ -z "$AVDMANAGER" ]; then
    echo "ERRO: sdkmanager/avdmanager nao encontrados." >&2
    echo "Instale 'Android SDK Command-line Tools' pelo SDK Manager do Android Studio." >&2
    exit 1
fi

# --- garantir a system image ----------------------------------------------
if ! "$SDKMANAGER" --list_installed 2>/dev/null | grep -qF "$AVD_IMAGE"; then
    echo "Baixando system image $AVD_IMAGE (pode demorar)..."
    yes | "$SDKMANAGER" --licenses >/dev/null 2>&1 || true
    "$SDKMANAGER" "$AVD_IMAGE"
fi

# --- criar/atualizar AVDs ----------------------------------------------------
# hw.lcd.* e hw.ramSize sao ajustados via config.ini apos a criacao,
# pois o avdmanager nao expoe esses parametros diretamente.
create_avd() {
    local name="$1" device="$2"
    if "$AVDMANAGER" list avd 2>/dev/null | grep -q "Name: $name"; then
        echo "AVD '$name' ja existe, pulando criacao."
    else
        echo "Criando AVD '$name' (device=$device, image=$AVD_IMAGE)..."
        echo "no" | "$AVDMANAGER" create avd \
            -n "$name" \
            -k "$AVD_IMAGE" \
            -d "$device" \
            --force
    fi
    local ini="$HOME/.android/avd/$name.avd/config.ini"
    if [ ! -f "$ini" ]; then
        echo "AVISO: config.ini de '$name' nao encontrado em $ini" >&2
        return 0
    fi
    return 0
}

patch_avd() {
    local name="$1" width="$2" height="$3" density="$4" ram="$5"
    local ini="$HOME/.android/avd/$name.avd/config.ini"
    [ -f "$ini" ] || return 0
    # remove linhas antigas e anexa as novas no fim (config.ini aceita duplicatas;
    # a ultima ocorrencia vence no emulador)
    sed -i \
        -e '/^hw\.lcd\.width=/d' \
        -e '/^hw\.lcd\.height=/d' \
        -e '/^hw\.lcd\.density=/d' \
        -e '/^hw\.ramSize=/d' \
        "$ini"
    {
        echo "hw.lcd.width=$width"
        echo "hw.lcd.height=$height"
        echo "hw.lcd.density=$density"
        echo "hw.ramSize=$ram"
        # Forca landscape como orientacao preferida do hardware
        echo "hw.keyboard=yes"
    } >> "$ini"
    echo "AVD '$name' ajustado: ${width}x${height} @${density}dpi, RAM ${ram} MB"
}

create_avd "car-api29-tablet" "pixel_tablet"
patch_avd "car-api29-tablet" 1280 720 240 4096

create_avd "car-api29-small" "pixel"
patch_avd "car-api29-small" 1024 600 160 4096

create_avd "car-api29-lowram" "pixel_tablet"
patch_avd "car-api29-lowram" 1280 720 240 2048

# --- proximos passos --------------------------------------------------------
cat <<'EOF'

Pronto. Para usar:

  1) Subir um emulador (Git Bash):
       "$ANDROID_HOME"/emulator/emulator -avd car-api29-tablet
     ou no Windows:
       "$ANDROID_HOME"\\emulator\\emulator.exe -avd car-api29-tablet

  2) Instalar a variante offline:
       ./gradlew :app:installOfflineDebug

  3) Definir como HOME e testar a recuperacao (ver docs/emulador.md):
       adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME
       adb shell cmd package set-home-activity app.carlauncher.debug/app.carlauncher.MainActivity

  4) GPS simulado: Extended Controls (Ctrl+Shift+F11 no emulador) -> Location.

Doc completa: docs/emulador.md
EOF
