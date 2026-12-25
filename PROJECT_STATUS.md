# Estado del proyecto

## Milestone actual

**M0 — implementación Android en `dev`; quality gates CI aprobados para
`09d17d3`; checklist físico de las nuevas funciones pendiente.**

## Completado

- Repositorio Git remoto configurado: `https://github.com/pattoor/bitacora-plus.git`.
- OpenCode v2.6.7 inspeccionado.
- Modelos OpenCode Go verificados:
  - `opencode-go/gpt-5.6-luna`
  - `opencode-go/deepseek-v4.1-flash`
  - `opencode-go/glm-5.3-flash`
  - `opencode-go/mimo-v2.6-flash`
- Arquitectura, contratos, roadmap y build/release/test documentados.
- Política explícita de no implementar v0.4 sin evaluación STT local.
- Proyecto Android Kotlin/API 29+ inicializado con Gradle Wrapper 8.9.
- Paquetes de dominio, captura, almacenamiento, Room, exportación, STT,
  updater, UI y servicios multimedia presentes en `dev`.
- Workflows preparados para ejecutar tests, lint, APK y release sólo en
  GitHub Actions, sin Docker ni toolchain local.
- Permisos de micrófono comprobados explícitamente antes de crear los
  grabadores y APIs de reconocimiento/foreground service protegidas por nivel
  de API.
- El run CI `51674229520` sobre `dev` (`7190577`) completó
  `testDebugUnitTest`, `lintDebug` y `assembleDebug` correctamente.
- El commit actual `56ad4dc`, que añade el workflow manual de APK directo,
  también pasó esos gates en el run `51682391626`.
- Implementación en curso sobre `dev`: configuración persistente del botón
  flotante (tamaño, opacidad y posición arrastrable), tema sistema/claro/oscuro,
  previsualización de audio con una sola reproducción activa y diagnóstico
  visual de transcripción por registro.

## Pendiente inmediato

- Instalar el APK debug en Motorola E22 y Redmi Note 11 y ejecutar el checklist
  físico sin confundirlo con las pruebas sintéticas.
- Probar en dispositivos el APK debug nuevo con los cambios de interfaz,
  audio y transcripción.
- El run `51688154099` del commit `7bd63ac` falló en compilación Kotlin por
  el contexto de `ViewConfiguration.get`. La corrección `09d17d3` pasó
  [CI `51691049621`](https://github.com/pattoor/bitacora-plus/actions/runs/51691049621)
  y el workflow de APK debug
  [`51691070685`](https://github.com/pattoor/bitacora-plus/actions/runs/51691070685).
  El APK nuevo está disponible para QA físico, aún pendiente.
- Añadir/validar tests instrumentados y migraciones Room.
- Ejecutar checklist físico en dispositivos reales y preparar release sólo con
  autorización.

## Resultados de pruebas

No se ejecuta build local por decisión del proyecto. La validación reproducible
se hará únicamente mediante GitHub Actions; el host local no debe instalar
JDK, Android SDK, Gradle ni Docker.

Evidencia CI reproducible más reciente:

- Commit: [`7190577`](https://github.com/pattoor/bitacora-plus/commit/7190577).
- Run: [`51674229520`](https://github.com/pattoor/bitacora-plus/actions/runs/51674229520).
- `testDebugUnitTest`: 58 tests, correcto.
- `lintDebug`: 0 errores y 64 advertencias no bloqueantes.
- `assembleDebug`: correcto.
- Artefacto [`reports` / `17804092158`](https://github.com/pattoor/bitacora-plus/actions/runs/51674229520/artifacts/17804092158);
  SHA-256 del ZIP: `ca7397e94f1ef9002e027aad18094fc4d3e8b6a251e033ec9713b4d738622994`.
- APK `app/build/outputs/apk/debug/app-debug.apk`, 53 835 328 bytes;
  SHA-256: `fb3a1e033998ac31632affe1780b2e42d5fa7b1a89dc08f7750f3d8f909b41ff`.
- El run final documental
  [`51674933184`](https://github.com/pattoor/bitacora-plus/actions/runs/51674933184)
  también terminó correctamente. Su APK se publicó como pre-release debug:
  [`debug-v0.3.0-ci-1`](https://github.com/pattoor/bitacora-plus/releases/tag/debug-v0.3.0-ci-1).
- Descarga directa:
  [`app-debug.apk`](https://github.com/pattoor/bitacora-plus/releases/download/debug-v0.3.0-ci-1/app-debug.apk);
  SHA-256: `fb1774c197d124e15e38f58f829da82f8845686d63f0a7dc9514ebc0029195e2`.
- APK nuevo del commit `09d17d3`:
  [`app-debug.apk`](https://github.com/pattoor/bitacora-plus/releases/download/debug-v0.3.0-ci-51691070685/app-debug.apk);
  SHA-256 informado por GitHub:
  `508ef056a518869efcded6c645e37a7da621fb91faf97a74b01ade6017df0c02`.

## Limitaciones conocidas

- No existe validación física de MediaProjection, micrófono, reconocimiento o
  hardware de gama baja.
- El APK disponible es debug, no una release firmada ni una publicación.
- Lint aún informa 64 advertencias; no se han convertido en errores ni se han
  ocultado con un baseline.
- El runner informó que no pudo strippear `libdatastore_shared_counter.so`,
  `libjnidispatch.so` y `libvosk.so`; se empaquetaron sin strip.
- Los artifacts de GitHub Actions se descargan como ZIP por diseño; la descarga
  directa se ofrece mediante la pre-release debug y el workflow manual
  `.github/workflows/debug-release.yml`.
- No existen todavía tests instrumentados ejecutados en hardware ni evidencia
  de migración Room/backup-restore en un dispositivo.
- La previsualización valida tamaño y SHA-256 antes de entregar el asset a
  `MediaPlayer`; no valida altavoces, volumen ni latencia sin hardware real.
- La prueba visual de transcripción muestra disponibilidad y errores de Native
  Android/Vosk, pero no convierte un proveedor local no disponible en uno remoto.
- No se permite declarar v0.3.0 completado sin los gates descritos.

## Decisiones

Consultar `docs/DECISIONS.md`. El trabajo se hará en `dev`; `main` sólo recibe
documentación/release validada.

## Próxima acción

Ejecutar el checklist físico del APK nuevo en dispositivos reales y registrar
los resultados; mantener pendiente la release de producción hasta resolverlos
y obtener autorización.

