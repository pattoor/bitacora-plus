#!/usr/bin/env bash
# Entrypoint de la imagen de build de Bitácora Multimedia.
# Bootstrap del SDK dentro del volumen android-sdk-cache montado en
# ANDROID_HOME; en ejecuciones posteriores el SDK ya existe y no se re-descarga.
set -euo pipefail

BAKED_SDK="/opt/android-sdk-baked"
: "${ANDROID_HOME:=/opt/android-sdk}"
: "${ANDROID_BUILD_TOOLS:=35.0.0}"
: "${ANDROID_PLATFORM:=android-35}"

mkdir -p "$ANDROID_HOME"

if [ ! -d "$ANDROID_HOME/cmdline-tools/latest" ]; then
  echo "[entrypoint] Copiando cmdline-tools fijados a $ANDROID_HOME ..."
  cp -r "$BAKED_SDK/cmdline-tools" "$ANDROID_HOME/"
  cp -r "$BAKED_SDK/licenses" "$ANDROID_HOME/"
fi

if [ ! -d "$ANDROID_HOME/platforms/$ANDROID_PLATFORM" ]; then
  echo "[entrypoint] Instalando platform-tools, $ANDROID_PLATFORM y build-tools $ANDROID_BUILD_TOOLS ..."
  yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
    --sdk_root="$ANDROID_HOME" \
    "platform-tools" \
    "platforms;$ANDROID_PLATFORM" \
    "build-tools;$ANDROID_BUILD_TOOLS"
fi

echo "[entrypoint] SDK listo: $ANDROID_HOME"
exec "$@"
