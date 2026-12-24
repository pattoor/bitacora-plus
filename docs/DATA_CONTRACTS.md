# Contratos de datos

## Identificadores y fechas

- `recordId`, `categoryId`, `fieldId` y `assetId`: UUID canónico en minúsculas.
- `createdAt`/`updatedAt`: epoch milliseconds UTC.
- `durationMs` y tamaños: enteros no negativos.
- Los nombres y textos son UTF-8 y conservan exactamente el contenido escrito.

## Record

```text
Record(
  id: UUID,
  createdAt: Long,
  updatedAt: Long,
  title: String?,
  description: String?,
  mode: CaptureMode,
  state: CaptureState,
  transcript: String?,
  transcriptProvider: String?,
  transcriptStatus: TranscriptStatus,
  favorite: Boolean,
  categoryId: UUID?,
  errorCode: String?
)
```

Estados de captura: `RECORDING`, `COMPLETED`, `PARTIAL`, `FAILED`,
`DELETED`. Un registro `RECORDING` abandonado se recupera como `PARTIAL` y no
se eliminan sus bytes automáticamente.

## Asset

```text
Asset(
  id: UUID,
  recordId: UUID,
  type: SCREENSHOT|AUDIO|VIDEO|VOICE_NOTE,
  relativePath: String,
  mimeType: String,
  sizeBytes: Long,
  sha256: String?,
  durationMs: Long?,
  state: PRESENT|PARTIAL|MISSING|CORRUPT
)
```

## Backup manifest v1

El ZIP contiene `manifest.json`, `records.json`, `categories.json` y
`assets/<recordId>/<assetId>.<ext>`. El manifest incluye `formatVersion`,
`createdAt`, conteos, la aplicación que lo creó y un array de checksum
`relativePath -> sha256`. No se acepta path absoluto, `..`, enlaces ni
duplicados.

## Compatibilidad

Room usa migraciones explícitas y destructivas sólo con aprobación documentada.
Un import no cambia el esquema actual hasta validar la versión del manifest.
Los campos desconocidos de JSON se ignoran; los campos requeridos ausentes
rechazan la entrada con un error visible.

