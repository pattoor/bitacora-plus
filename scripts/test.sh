#!/usr/bin/env bash
# scripts/test.sh — pruebas de unidad y lint en un runner con Android SDK.
set -euo pipefail
source "$(dirname "$0")/_common.sh"

require_project
run_gradle testDebugUnitTest
run_gradle lintDebug

log "testDebugUnitTest y lintDebug OK. Reportes en app/build/reports/."
