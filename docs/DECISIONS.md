# Decisiones técnicas

## ADR-001 — paquete único inicialmente

Se usa un módulo Android `app` con paquetes por responsabilidad. Separar en
múltiples módulos sólo cuando una frontera reduzca acoplamiento real; el
producto es ligero y no necesita coste de Gradle adicional.

## ADR-002 — Room + ficheros privados

Room guarda contratos y estados; los assets grandes permanecen como ficheros
privados con checksum. Evita blobs SQLite grandes y mantiene export/restore
portable.

## ADR-003 — captura independiente de STT

La captura confirma el original antes de encolar STT. Un motor ausente,
incompatible o fallido deja audio y notas intactos.

## ADR-004 — Native no implica offline

`EXTRA_PREFER_OFFLINE` no prueba operación local. El proveedor Native sólo se
considera disponible si la API 31+ anuncia reconocimiento on-device y el
dispositivo acepta el origen de audio experimental. Nunca se usa nube
silenciosa.

## ADR-005 — Vosk fuera del APK por defecto

La librería puede estar en el APK, pero el modelo de idioma no. Se descarga o
importa como paquete versionado, se valida con SHA-256 y se extrae con paths
seguros; se descarga uno a uno y se descarga de memoria al terminar.

## ADR-006 — updater no forzoso

GitHub Releases es sólo un canal opcional. Se valida antes de entregar el APK
al instalador Android, que mantiene la decisión final del usuario.

## ADR-007 — OpenCode Go

El trabajo normal usa OpenCode Go con los modelos y roles definidos en
`AGENTS.md`. GPT Plus sólo se reserva para una auditoría crítica explícitamente
autorizada.

## ADR-008 — Build sólo en GitHub Actions

Para no instalar ni dejar toolchains en los equipos de desarrollo, los quality
gates y la release se ejecutan únicamente en GitHub Actions con JDK 17, Android
SDK 35 y el Gradle Wrapper 8.9. Los runners son efímeros y el cache de Gradle
es administrado por Actions. Docker queda fuera del camino soportado y no se
invoca desde los workflows.

## ADR-009 — Overlay configurable y preview local

El botón flotante conserva tamaño, opacidad y coordenadas en DataStore. El
servicio limita las coordenadas al display actual y guarda la posición al
terminar el arrastre; nunca usa una ruta pública ni requiere red. La
previsualización abre sólo assets privados que pasan tamaño y SHA-256, mantiene
un único `MediaPlayer` activo y libera el reproductor al detenerse la
actividad.

## ADR-010 — Diagnóstico visible de STT

La prueba manual de transcripción se puede abrir desde cada registro con audio.
Muestra disponibilidad de Native Android y Vosk, proveedor efectivo, tiempo y
el error concreto; el fallback sólo intenta proveedores locales explícitos.
Un fallo de diagnóstico no cambia ni elimina el audio original.

