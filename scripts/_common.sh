# _common.sh — utilidades compartidas por los scripts de Bitácora Multimedia.
# Sourced por build.sh, test.sh, ci.sh y release.sh. No ejecutar directamente.

set -euo pipefail

# Raíz del repositorio (los scripts viven en scripts/).
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

log() { printf '[bitacora-plus] %s\n' "$*"; }
die() { printf '[bitacora-plus] ERROR: %s\n' "$*" >&2; exit 2; }

# Fallar con un mensaje explícito si falta la inicialización Android, en lugar
# de simular éxito.
require_project() {
  [ -f "./gradlew" ] || die "Falta ./gradlew (wrapper). Ejecutar 'gradle wrapper' o restaurar el wrapper."
  [ -f "./gradle/wrapper/gradle-wrapper.jar" ] || die "Falta gradle/wrapper/gradle-wrapper.jar."
  if [ ! -f "./settings.gradle.kts" ] && [ ! -f "./settings.gradle" ]; then
    die "Proyecto Android aún no inicializado (M0). Crear settings.gradle y app/ antes de compilar."
  fi
}

# El wrapper puede perder el bit de ejecución al hacer checkout; lo reparamos
# de forma idempotente en el runner de CI.
ensure_wrapper_exec() {
  [ -x "./gradlew" ] || chmod +x ./gradlew
}

run_gradle() {
  ensure_wrapper_exec
  log "gradle $*"
  ./gradlew --no-daemon "$@"
}
