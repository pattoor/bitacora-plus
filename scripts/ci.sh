#!/usr/bin/env bash
# scripts/ci.sh — quality gates reproducibles (docker compose run --rm android-ci).
#
# Gates automatizados aquí:
#   1. testDebugUnitTest
#   2. lintDebug
#   3. assembleDebug
#
# Gates pendientes hasta que exista el código Android (M0/v0.x), documentados
# en docs/BUILD_RELEASE_TEST.md y PROJECT_STATUS.md:
#   4. migraciones Room, backup/restore, máquina de estados, permisos,
#      interrupciones, contrato Transcriber y updater
#   5. inspección del APK y SHA-256 (se hace en release.sh para la release)
#   6. checklist físico en dispositivos reales (no simulable)
set -euo pipefail
source "$(dirname "$0")/_common.sh"

require_project

run_gradle testDebugUnitTest
run_gradle lintDebug
run_gradle assembleDebug

# Los reportes viven en el volumen build-cache (/work/app/build); copiarlos al
# bind-mount del proyecto para que el host/CI pueda subirlos como artefactos.
if [ -d ./app/build/reports ]; then
  mkdir -p ./reports-ci
  cp -r ./app/build/reports/. ./reports-ci/
  log "Reportes copiados a reports-ci/ en el host."
fi

log "CI OK: tests, lint y assembleDebug en verde."
log "Pendientes de gates 4-6 según docs/BUILD_RELEASE_TEST.md (no simulados)."
