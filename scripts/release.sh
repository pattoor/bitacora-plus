#!/usr/bin/env bash
# scripts/release.sh — release reproducible (docker compose run --rm android-release).
#
# Requiere secretos del entorno (nunca embebidos en el repositorio):
#   KEYSTORE_PATH      ruta dentro de /work al keystore persistente externo
#   KEYSTORE_PASSWORD  contraseña del keystore
#   KEY_ALIAS          alias de la clave de firma
#   KEY_PASSWORD       contraseña de la clave
#
# Nunca imprime los valores de estos secretos. Nunca instala silenciosamente.
# No crea versiones omitidas: la versión se define en el build del proyecto.
set -euo pipefail
source "$(dirname "$0")/_common.sh"

require_project

# ---------- Validación de secretos (sin eco de valores) ----------
for var in KEYSTORE_PATH KEYSTORE_PASSWORD KEY_ALIAS KEY_PASSWORD; do
  [ -n "${!var:-}" ] || die "Variable de entorno $var no definida. Proveerla vía .env local o secretos del runner."
done

# KEYSTORE_PATH debe ser relativo a /work o absoluto dentro de /work.
case "$KEYSTORE_PATH" in
  /work/*) KEYSTORE_FILE="$KEYSTORE_PATH" ;;
  /*) die "KEYSTORE_PATH debe apuntar dentro del proyecto montado en /work (montaje del runner), no a una ruta del host." ;;
  *) KEYSTORE_FILE="/work/$KEYSTORE_PATH" ;;
esac

[ -f "$KEYSTORE_FILE" ] || die "Keystore no encontrado en $KEYSTORE_FILE (no imprimir contenido)."

# ---------- Construcción de la release firmada ----------
run_gradle assembleRelease

APK_DIR="./app/build/outputs/apk/release"
[ -d "$APK_DIR" ] || die "No se encontró $APK_DIR tras assembleRelease."

mkdir -p ./dist
MANIFEST="./dist/release-manifest.txt"

{
  echo "Bitácora Multimedia — manifest de release"
  echo "Fecha UTC        : $(date -u '+%Y-%m-%dT%H:%M:%SZ')"
  echo "Keystore         : $KEYSTORE_PATH (no se imprime el fichero)"
  echo "SDK              : compile/target 35, min 29, build-tools ${ANDROID_BUILD_TOOLS:-35.0.0}"
  echo "Gradle           : 8.9 (wrapper con distributionSha256Sum)"
  echo
  echo "## Checksums SHA-256"
} > "$MANIFEST"

APK_COPIED=0
for apk in "$APK_DIR"/*.apk; do
  [ -e "$apk" ] || continue
  base="$(basename "$apk")"
  cp "$apk" "./dist/$base"
  sum="$(sha256sum "./dist/$base" | awk '{print $1}')"
  echo "dist/$base  sha256=$sum" >> "$MANIFEST"
  log "APK copiado: dist/$base (sha256=$sum)"
  APK_COPIED=1
done
[ "$APK_COPIED" -eq 1 ] || die "assembleRelease no produjo ningún APK; no declarar release."

# ---------- Changelog y reporte de tests ----------
if [ -f ./CHANGELOG.md ]; then
  cp ./CHANGELOG.md ./dist/CHANGELOG.md
fi
if [ -d ./app/build/reports/tests ]; then
  mkdir -p ./dist/test-reports
  cp -r ./app/build/reports/tests/. ./dist/test-reports/
fi

log "Release preparada en dist/. Publicación: sólo con autorización y workflow_dispatch."
log "Pendiente: checklist físico en dispositivos reales antes de declarar v0.3.0."
