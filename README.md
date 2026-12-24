# Bitácora Multimedia

Bitácora Multimedia es una aplicación Android nativa para mantener un diario
multimedia local: captura de pantalla y micrófono, notas escritas y, por
etapas, vídeo de pantalla, marcadores, exportación, copias de seguridad y
transcripción offline.

## Estado actual

La implementación Android de M0 vive en `dev`; `main` conserva la
documentación y las releases validadas. Consulta [`PROJECT_STATUS.md`](PROJECT_STATUS.md)
para el estado verificable y las limitaciones actuales.

## Principios

- Offline-first: la captura funciona sin Internet, cuenta, API de IA o
  backend.
- Privacidad: originales y metadatos permanecen en almacenamiento privado y
  sólo salen mediante una exportación/backup manual iniciado por el usuario.
- APIs públicas Android: MediaProjection, micrófono externo, Room, DataStore y
  Storage Access Framework.
- Modularidad pragmática: paquetes por responsabilidad y puertos para
  transcripción, exportación, actualización y almacenamiento.

## Roadmap

- **M0:** build reproducible, APK mínimo, overlay, prueba de captura de pantalla
  + micrófono, spike de reconocimiento nativo/Vosk y checklist físico.
- **v0.1.0:** captura por pulsación, modos individuales, notas, historial,
  permisos, persistencia y transcripción nativa experimental.
- **v0.2.0:** vídeo, marcadores, categorías/campos, transcripción validada o
  Vosk descargable, CSV/JSON/ZIP y backup/restore.
- **v0.3.0:** updater de GitHub Releases, verificación de APK, migraciones,
  estabilización y pipeline de release.
- **v0.4.0:** bloqueado hasta evaluar STT local y recibir aprobación.

## Build reproducible

La ruta soportada es GitHub Actions: los workflows configuran JDK 17, Android
SDK 35 y el Gradle Wrapper en un runner efímero. No hace falta instalar Java,
Gradle, Android SDK ni Docker en el equipo local. Los quality gates se ejecutan
en [`ci.yml`](.github/workflows/ci.yml); la release firmada sólo se inicia
manualmente en [`release.yml`](.github/workflows/release.yml).

Para la validación física se necesita un dispositivo API 29+ con autorización
de depuración. Lee [`docs/BUILD_RELEASE_TEST.md`](docs/BUILD_RELEASE_TEST.md).

## Privacidad y límites

La aplicación no graba audio interno, no evade restricciones del sistema y no
automatiza TikTok, Instagram ni ninguna otra aplicación. La SpeechRecognizer
nativa sólo se usa en modo on-device cuando el dispositivo lo anuncia como
disponible; no se asume que `EXTRA_PREFER_OFFLINE` sea suficiente. Vosk requiere
un modelo instalado por el usuario.

## Licencia

Pendiente de decisión del propietario antes de publicar una release.

