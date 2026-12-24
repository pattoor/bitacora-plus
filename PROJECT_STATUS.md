# Estado del proyecto

## Milestone actual

**M0 — implementación Android en `dev`; validación CI pendiente.**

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

## Pendiente inmediato

- Ejecutar `.github/workflows/ci.yml` en GitHub y corregir los fallos reales de
  compilación/lint que reporte el runner.
- Añadir/validar tests instrumentados y migraciones Room.
- Ejecutar checklist físico en dispositivos reales y preparar release sólo con
  autorización.

## Resultados de pruebas

No se ejecuta build local por decisión del proyecto. La validación reproducible
se hará únicamente mediante GitHub Actions; el host local no debe instalar
JDK, Android SDK, Gradle ni Docker.

## Limitaciones conocidas

- El APK, lint y tests completos aún no están validados por GitHub Actions.
- No existe validación física de MediaProjection, micrófono, reconocimiento o
  hardware de gama baja.
- No se permite declarar v0.3.0 completado sin los gates descritos.

## Decisiones

Consultar `docs/DECISIONS.md`. El trabajo se hará en `dev`; `main` sólo recibe
documentación/release validada.

## Próxima acción

Ejecutar el workflow CI en GitHub sobre `dev`, corregir sus resultados y
actualizar este estado con evidencia real.

