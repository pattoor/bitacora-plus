# Estado del proyecto

## Milestone actual

**M0 — documentación inicial; implementación pendiente.**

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

## Pendiente inmediato

- Crear rama `dev` después del commit documental en `main`.
- Inicializar proyecto Android Kotlin/API 29+ con wrapper y Docker.
- Implementar spike overlay, MediaProjection, micrófono y Native/Vosk.
- Añadir tests, lint, APK y checklist físico.

## Resultados de pruebas

Todavía no hay código Android ni pruebas ejecutadas. El host actual no tiene
Docker, Java ni Gradle disponibles; la validación reproducible se hará en la
imagen Docker cuando esté disponible (en CI o en un host con Docker).

## Limitaciones conocidas

- El remoto clonado está vacío.
- No existe validación física de MediaProjection, micrófono, reconocimiento o
  hardware de gama baja.
- No se permite declarar v0.3.0 completado sin los gates descritos.

## Decisiones

Consultar `docs/DECISIONS.md`. El trabajo se hará en `dev`; `main` sólo recibe
documentación/release validada.

## Próxima acción

Commit documental inicial en `main`, crear `dev` y comenzar M0.

