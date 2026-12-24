# Roadmap y gates

## M0 — spike técnico

**Entrada:** repositorio vacío documentado.  
**Salida:** build reproducible, APK mínimo, overlay, screenshot + micrófono,
spike Native/Vosk, checklist físico.  
**Gate:** tests, lint, APK debug y documentación de limitaciones.

## v0.1.0 — núcleo offline

Floating capture button, screenshot + audio por hold, modos individuales,
notas, historial Room, permisos/ciclo de vida y transcripción nativa
experimental. No declarar Native production-ready sin avión mode y dispositivos
reales.

## v0.2.0 — multimedia y portabilidad

Vídeo de pantalla, marcadores/voice notes, categorías/campos, STT validado o
Vosk descargable, exportación CSV/JSON/ZIP y backup/restore.

## v0.3.0 — updater y estabilización

GitHub Releases sólo opt-in, descarga con progreso, versión omitida,
confirmación, validación de package/signature/versionCode/SDK/SHA-256,
migraciones no destructivas, rendimiento, seguridad, documentación y release
pipeline.

## v0.4.0 — bloqueado

No implementar backend, sincronización, cuentas ni transcripción server-side
hasta medir Native/Vosk en Motorola E22 y Redmi Note 11, documentar resultados y
recibir aprobación del propietario.

