# Bitácora Multimedia — instrucciones para agentes

## Fuente de verdad y alcance

Bitácora Multimedia es una aplicación Android nativa, modular y **offline-first**
para capturar una pantalla, audio del micrófono, vídeo, notas y transcripciones
locales. `AGENTS.md` y los documentos de `docs/` son la fuente de verdad del
proyecto. Las decisiones más nuevas de este archivo prevalecen sobre planes
anteriores.

El alcance actual es M0 hasta v0.3.0. No implementar v0.4.0, cuentas,
sincronización obligatoria, backend ni transcripción remota sin evaluación
documentada del STT local y aprobación explícita del propietario.

## Roles OpenCode

Todos los roles usan OpenCode Go y sus IDs fueron comprobados en OpenCode
v2.6.7:

- **Lead:** `opencode-go/gpt-5.6-luna`. Arquitectura, decisiones complejas y
  coordinación.
- **Android Developer:** `opencode-go/deepseek-v4.1-flash`. Implementación
  Android y pruebas de unidad.
- **QA/DevOps:** `opencode-go/glm-5.3-flash`. Docker, CI/CD, automatización,
  pruebas y validación.
- **Reviewer:** `opencode-go/mimo-v2.6-flash`. Auditoría final crítica de
  seguridad, privacidad, ciclo de vida y release.

No crear agentes recursivos, no ejecutar todos los roles continuamente y no
duplicar trabajo. Los agentes deben recibir tareas acotadas y respetar la
propiedad de archivos indicada en cada tarea. GPT Plus queda reservado para
auditorías críticas que no pueda resolver OpenCode Go; si OpenCode Go alcanza
sus límites, documentar la limitación en vez de cambiar automáticamente de
plan.

La configuración del proyecto vive en `.opencode/`. El agente primario es
`lead`; los demás son subagentes.

## Reglas técnicas

- Kotlin nativo, XML Views y AndroidX ligero; API mínima 29.
- Compilación reproducible con versiones fijadas, Gradle Wrapper y GitHub
  Actions. No instalar la toolchain ni ejecutar Docker en el equipo local.
- Room/SQLite para metadatos, DataStore para preferencias y almacenamiento
  privado para multimedia.
- MediaProjection para captura de pantalla/vídeo y micrófono externo mediante
  APIs públicas. Nunca capturar audio interno ni automatizar otras apps.
- El permiso de proyección, micrófono, notificaciones y superposición debe
  gestionarse de forma explícita. No ocultar fallos de permisos.
- La captura nunca depende de transcripción, red, cuenta o backend.
- La transcripción nativa es experimental: usar sólo reconocimiento en el
  dispositivo; nunca hacer fallback silencioso a nube. Vosk es opcional, con
  modelo descargable, checksum y extracción segura.
- Procesar transcripciones guardadas asíncronamente y de una en una. Nunca
  eliminar el original si falla la transcripción.
- Usar UUID, esquemas Room versionados, migraciones no destructivas y estados
  parciales recuperables.
- No guardar secretos, tokens de OpenCode, OAuth ni contraseñas en el APK.
- El actualizador sólo comprueba versiones/releases, valida paquete, firma,
  `versionCode`, SDK y SHA-256, y solicita instalación al instalador del
  sistema. Nunca instala silenciosamente ni obliga a actualizar.
- No afirmar validación física simulando micrófono, MediaProjection o hardware.

## Flujo de trabajo

1. Leer `PROJECT_STATUS.md`, `AGENTS.md` y sólo los documentos relevantes.
2. Trabajar en `dev`; `main` contiene documentación/release validada.
3. Implementar un hito acotado y dejar los quality gates para GitHub Actions;
   no ejecutar Docker ni instalar toolchains en el equipo local.
4. Corregir la causa raíz, actualizar documentación y `PROJECT_STATUS.md`.
5. Usar commits convencionales (`feat:`, `fix:`, `test:`, `docs:`, `build:`,
   `refactor:`, `ci:`), uno por unidad validada.
6. Se permite hacer `push` a `dev` y publicar una pre-release con APK debug
   para pruebas con autorización, aunque el QA físico esté pendiente; el APK
   debe superar sus quality gates CI y señalar esa limitación. Los tags debug
   necesarios para esa pre-release están permitidos.
7. No hacer merge a `main`, publicar una release de producción ni declarar
   hitos validados hasta completar y documentar el QA físico; las acciones de
   release y merge requieren además autorización explícita. Otros tags y
   publicaciones siguen requiriendo autorización y QA físico resuelto.

## Calidad y límites

Los tests sintéticos prueban contratos y estados, no comportamiento físico.
Cada limitación del entorno (por ejemplo Docker/SDK no instalado) debe quedar
registrada. Los fallos no se solucionan debilitando assertions. Antes de
declarar v0.3.0 listo deben estar documentados el checklist físico, el APK,
checksum, reporte de tests, migraciones y pipeline de release.

