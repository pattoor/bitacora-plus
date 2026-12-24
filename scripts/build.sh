#!/usr/bin/env bash
# scripts/build.sh — ensambla el APK debug en un runner con Android SDK.
set -euo pipefail
source "$(dirname "$0")/_common.sh"

require_project
run_gradle assembleDebug

log "assembleDebug OK. APK en app/build/outputs/apk/debug/."
