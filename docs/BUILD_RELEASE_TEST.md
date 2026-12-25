# Build, release y pruebas

## Versiones fijadas

La combinación inicial fijada es:

- Gradle `8.9`
- Android Gradle Plugin `8.7.3`
- Kotlin `2.0.21`
- JDK `17`
- compile/target SDK `35`
- min SDK `29`

Si una dependencia deja de estar disponible, cambiarla mediante un commit
`build:` y registrar el motivo en `docs/DECISIONS.md`.

## Ejecución reproducible

La compilación y los quality gates se ejecutan únicamente en GitHub Actions:

- `.github/workflows/ci.yml`: `testDebugUnitTest`, `lintDebug` y
  `assembleDebug`.
- `.github/workflows/release.yml`: release firmada, checksum, manifest y
  artefactos.

Los workflows usan JDK 17, Android SDK 35 y Gradle Wrapper 8.9 en un runner
efímero. El cache de Gradle pertenece al runner y no requiere instalar ni
persistir herramientas en el equipo local. `dist/` contiene sólo artefactos
generados y está ignorado.

## Quality gates

1. `./gradlew testDebugUnitTest`
2. `./gradlew lintDebug`
3. `./gradlew assembleDebug`
4. migraciones Room, backup/restore, máquina de estados, permisos,
   interrupciones, contrato Transcriber y updater
5. inspección del APK y SHA-256
6. checklist físico documentado, sin confundirlo con tests sintéticos

## Release

La firma de producción usa un keystore persistente externo al repositorio:
`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` y `KEY_PASSWORD` son secretos
del runner. `RELEASE_CERTIFICATE_SHA256` contiene el SHA-256 de la certificación
de la clave de firma y también es obligatorio para validar futuras
actualizaciones. Nunca crear una clave nueva automáticamente ni imprimir
secretos.
La release incluye APK firmado, checksum SHA-256, manifest, changelog y
reporte de tests. Sólo `workflow_dispatch` puede publicar.

## Evidencia CI actual en `dev`

El commit `7190577` fue validado por el run
[`51674229520`](https://github.com/pattoor/bitacora-plus/actions/runs/51674229520):
`testDebugUnitTest` (58 tests), `lintDebug` (0 errores) y `assembleDebug`
terminaron correctamente. El artefacto [`reports`
`17804092158`](https://github.com/pattoor/bitacora-plus/actions/runs/51674229520/artifacts/17804092158)
contiene el APK y los reportes. Su ZIP tiene SHA-256
`ca7397e94f1ef9002e027aad18094fc4d3e8b6a251e033ec9713b4d738622994`; el APK
debug tiene SHA-256
`fb3a1e033998ac31632affe1780b2e42d5fa7b1a89dc08f7750f3d8f909b41ff`.
El lint mantiene 64 advertencias no bloqueantes y el runner empaquetó sin
strip las bibliotecas nativas de DataStore/JNA/Vosk. Esta evidencia no sustituye
el checklist físico ni valida una release firmada.

## Descarga directa del APK debug

GitHub Actions descarga sus artifacts como ZIP por diseño. Para entregar un
APK directamente se usa el workflow manual
`.github/workflows/debug-release.yml`, limitado a `dev`, que publica una
pre-release y adjunta `app-debug.apk` junto con su checksum. La pre-release
anterior es [`debug-v0.3.0-ci-1`](https://github.com/pattoor/bitacora-plus/releases/tag/debug-v0.3.0-ci-1);
el APK se descarga directamente desde
[esta URL](https://github.com/pattoor/bitacora-plus/releases/download/debug-v0.3.0-ci-1/app-debug.apk)
y tiene SHA-256
`fb1774c197d124e15e38f58f829da82f8845686d63f0a7dc9514ebc0029195e2`.
La pre-release es debug, no está firmada con el keystore de producción y no
sustituye la validación física.

APK debug más reciente para las pruebas de overlay, tema, audio y STT:
[`app-debug.apk`](https://github.com/pattoor/bitacora-plus/releases/download/debug-v0.3.0-ci-51691070685/app-debug.apk),
generado por el [run `51691070685`](https://github.com/pattoor/bitacora-plus/actions/runs/51691070685)
desde `09d17d3`. SHA-256 informado por GitHub:
`508ef056a518869efcded6c645e37a7da621fb91faf97a74b01ade6017df0c02`.
La validación física de esta versión sigue pendiente.

El workflow publica el nombre de proyecto **Bitácora Multimedia — APK de
prueba** y sólo acepta ejecuciones manuales desde `dev`. El APK de una nueva
función no se considera disponible hasta que su propio commit tenga CI
exitoso.

## Checklist físico pendiente

- Android 10+; Motorola E22 y Redmi Note 11.
- permisos concedidos y revocados durante captura.
- rotación, pantalla bloqueada, proceso terminado y poco espacio.
- hold/toggle; screenshot, micrófono, vídeo y recuperación parcial.
- tamaño, opacidad y arrastre del botón; comprobar que la posición se conserva
  tras rotación y reinicio del servicio.
- tema sistema, claro y oscuro; comprobar contraste de fondo, texto, botones y
  notificación.
- previsualización de audio por registro; reproducción, detención, asset
  ausente/corrupto y exclusión de audio interno.
- prueba visual de transcripción desde un registro; Native no disponible,
  Vosk sin modelo, fallback local, error y conservación del audio original.
- avión mode: Native on-device y Vosk instalado.
- consumo, tiempo, memoria, precisión de palabras españolas, precios y moneda.
- confirmar que no existe audio interno ni tráfico obligatorio.

