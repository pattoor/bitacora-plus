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

## Comandos

```text
docker compose run --rm android-build
docker compose run --rm android-test
docker compose run --rm android-ci
docker compose run --rm android-release
```

Los volúmenes `gradle-cache`, `android-sdk-cache` y `build-cache` evitan
descargas/recompilaciones innecesarias. `dist/` contiene sólo artefactos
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
del runner. Nunca crear una clave nueva automáticamente ni imprimir secretos.
La release incluye APK firmado, checksum SHA-256, manifest, changelog y
reporte de tests. Sólo `workflow_dispatch` puede publicar.

## Checklist físico pendiente

- Android 10+; Motorola E22 y Redmi Note 11.
- permisos concedidos y revocados durante captura.
- rotación, pantalla bloqueada, proceso terminado y poco espacio.
- hold/toggle; screenshot, micrófono, vídeo y recuperación parcial.
- avión mode: Native on-device y Vosk instalado.
- consumo, tiempo, memoria, precisión de palabras españolas, precios y moneda.
- confirmar que no existe audio interno ni tráfico obligatorio.

