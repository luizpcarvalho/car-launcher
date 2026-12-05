#!/usr/bin/env bash
# tools/install.sh — instala/atualiza o Car Launcher na unidade (Etapa 14, 14.4).
#
# Idempotente: pode rodar quantas vezes precisar. Passos:
#   1. build do APK release (variante offline, sem INTERNET) — pulável com --apk
#   2. adb install -r (atualiza sem perder dados)
#   3. pm grant das permissoes de runtime
#   4. habilita o NotificationListener de midia (se ainda nao estiver)
#   5. define o app como HOME (Android 10+: role manager)
#   6. --with-maps: copia o pacote de mapas via tools/data-pipeline/install_to_device.sh
#
# Uso:
#   ./tools/install.sh [--apk caminho.apk] [--skip-build] [--with-maps] [--serial S]
#
# Keystore: o release sai assinado se houver `keystore.properties` na raiz
# (ver docs/manual-do-dono.md). Sem ele, use --apk apontando para um APK ja
# assinado ou aceite instalar o unsigned apenas em depuracao.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

APK=""
SKIP_BUILD=0
WITH_MAPS=0
SERIAL="${ANDROID_SERIAL:-}"

while [ $# -gt 0 ]; do
    case "$1" in
        --apk) APK="$2"; shift 2 ;;
        --skip-build) SKIP_BUILD=1; shift ;;
        --with-maps) WITH_MAPS=1; shift ;;
        --serial) SERIAL="$2"; shift 2 ;;
        -h|--help) sed -n '2,20p' "$0"; exit 0 ;;
        *) echo "argumento desconhecido: $1" >&2; exit 2 ;;
    esac
done

ADB="adb"
[ -n "$SERIAL" ] && ADB="adb -s $SERIAL"

say() { printf '\033[1m==>\033[0m %s\n' "$*"; }
fail() { printf '\033[31mERRO:\033[0m %s\n' "$*" >&2; exit 1; }

# --- pre-requisitos -------------------------------------------------------
command -v adb >/dev/null || fail "adb nao encontrado (instale platform-tools)"
$ADB get-state >/dev/null 2>&1 || fail "nenhum dispositivo/emulador — verifique USB/debug"
PKG="app.carlauncher"

# --- 1/2. APK ----------------------------------------------------------------
if [ -z "$APK" ]; then
    if [ "$SKIP_BUILD" -eq 1 ]; then
        APK="app/build/outputs/apk/offline/release/app-offline-release.apk"
    else
        say "compilando release offline…"
        ./gradlew :app:assembleOfflineRelease -q
        APK="app/build/outputs/apk/offline/release/app-offline-release.apk"
        # Se nao ha keystore configurado o arquivo sai como -unsigned.apk
        if [ ! -f "$APK" ] && [ -f "${APK%.apk}-unsigned.apk" ]; then
            APK="${APK%.apk}-unsigned.apk"
        fi
    fi
fi
[ -f "$APK" ] || fail "APK nao encontrado: $APK"

if [[ "$APK" == *unsigned* ]]; then
    say "AVISO: APK sem assinatura — so instalara se o app ja estiver assinado igual"
    say "       ou em dispositivo de depuracao. Configure keystore.properties (ver manual)."
fi

say "instalando $APK"
$ADB install -r "$APK"

# --- 3. permissoes de runtime ----------------------------------------------
say "concedendo permissoes"
for perm in \
    android.permission.ACCESS_FINE_LOCATION \
    android.permission.ACCESS_COARSE_LOCATION \
    android.permission.POST_NOTIFICATIONS \
    android.permission.BLUETOOTH_CONNECT \
    android.permission.ACCESS_WIFI_STATE \
    android.permission.ACCESS_NETWORK_STATE ; do
    $ADB shell pm grant "$PKG" "$perm" 2>/dev/null || true   # algumas falham em ROMs antigas — ok
done

# --- 4. listener de notificacoes (midia) ------------------------------------
NL_COMPONENT="$PKG/app.carlauncher.feature.media.data.MediaNotificationListener"
say "verificando NotificationListener ($NL_COMPONENT)"
CURRENT="$($ADB shell settings get secure enabled_notification_listeners 2>/dev/null | tr -d '\r')"
if ! echo "$CURRENT" | grep -q "$NL_COMPONENT"; then
    NEW="${CURRENT#:}${CURRENT:+:}$NL_COMPONENT"
    $ADB shell settings put secure enabled_notification_listeners "$NEW"
    say "listener habilitado (se pedir confirmacao na tela, aprove)"
else
    say "listener ja habilitado"
fi

# --- 5. HOME ------------------------------------------------------------------
say "definindo como launcher padrao"
if $ADB shell cmd role get-role-holders android.app.role.HOME 2>/dev/null | grep -q "$PKG"; then
    say "ja e o HOME"
else
    $ADB shell cmd role add-role-holder android.app.role.HOME "$PKG" 2>/dev/null \
        || say "role manager indisponivel — abra o app e escolha 'sempre' ao perguntar o launcher"
fi

# --- 6. mapas -----------------------------------------------------------------
if [ "$WITH_MAPS" -eq 1 ]; then
    say "copiando pacote de mapas (~10 GB — pode demorar)"
    tools/data-pipeline/install_to_device.sh
fi

say "pronto. Abra o app e confira Configuracoes → Sobre."
