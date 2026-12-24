# Arquitectura

## Objetivo

Mantener una aplicación pequeña, testeable y reemplazable sin introducir
microservicios ni un framework de inyección. El código Android vive en el
módulo `app` y se separa por paquetes:

```text
domain/         entidades, enums y puertos
capture/        máquina de estados, overlay y MediaProjection
audio/          grabación/validación del micrófono
video/          MediaCodec/MediaMuxer y marcadores
storage/        ficheros privados y checksum
data/           Room, DataStore, repositorios y migraciones
transcription/  Transcriber, Native y Vosk
ui/             Activities, adapters y recursos XML
settings/       preferencias y permisos
categories/     categorías y campos tipados
export/         CSV/JSON/ZIP y manifest de backup
backup/         restauración validada
updater/        GitHub Releases y verificación de APK
sync/           interfaces reservadas; sin backend en v0.3
```

## Flujo de captura

`MainActivity` solicita permisos y el token MediaProjection. `OverlayService`
mantiene el botón con `WindowManager`. El gesto de pulsación envía START/STOP a
`CaptureService`, que corre como foreground service y coordina:

1. Crear un registro Room `RECORDING` con UUID y directorio privado temporal.
2. Tomar el frame de pantalla sólo si existe una proyección autorizada.
3. Grabar el micrófono externo sin capturar audio interno.
4. Al soltar, detener recursos en orden, hacer `fsync`/rename atómico y marcar
   `COMPLETED`, `PARTIAL` o `FAILED`.
5. Encolar transcripción sin bloquear ni borrar los originales.

El estado y los recursos se diseñan para interrupciones, rotación, proceso
terminado, permiso revocado y falta de espacio.

## Persistencia

Room es la fuente de verdad de metadatos. Los bytes se guardan en
`filesDir/records/<uuid>/` y nunca se guardan en una ruta pública por defecto.
Cada asset tiene mime type, tamaño, SHA-256 y estado. DataStore contiene sólo
preferencias no críticas (modo, gesto, idioma, proveedor STT y versión omitida).

Las copias de seguridad son ZIP con manifest versionado, categorías,
metadatos, originales y checksums. La restauración escribe en un directorio
temporal, valida todo y después hace commit por registro; una entrada inválida
no puede sobrescribir una existente.

## Límites deliberados

La transcripción está detrás de `Transcriber`. Native usa únicamente
reconocimiento on-device disponible; Vosk se activa sólo con un modelo
descargado y validado. La captura no importa qué motor STT esté instalado.
`StructuredExtractor` y `SyncGateway` son puertos reservados y no tienen
implementación remota en esta versión.

