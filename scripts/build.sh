#!/usr/bin/env bash
# scripts/build.sh — ensambla el APK debug (docker compose run --rm android-build).
set -euo pipefail
source "$(dirname "$0")/_common.sh"

require_project
run_gradle assembleDebug

log "assembleDebug OK. APK en app/build/outputs/apk/debug/ (volumen build-cache)."
