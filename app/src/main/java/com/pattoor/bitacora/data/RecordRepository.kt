package com.pattoor.bitacora.data

import androidx.room.withTransaction
import com.pattoor.bitacora.capture.CaptureRecovery
import com.pattoor.bitacora.domain.Asset
import com.pattoor.bitacora.domain.AssetState
import com.pattoor.bitacora.domain.AssetStore
import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import com.pattoor.bitacora.domain.Category
import com.pattoor.bitacora.domain.Record
import com.pattoor.bitacora.domain.SystemTimeProvider
import com.pattoor.bitacora.domain.TimeProvider
import com.pattoor.bitacora.domain.TranscriptStatus
import com.pattoor.bitacora.domain.Uuids
import com.pattoor.bitacora.storage.AssetPaths
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Repositorio de metadatos. Room es la fuente de verdad; los bytes viven en
 * [AssetStore] y nunca se borran automáticamente al fallar la transcripción,
 * al recuperar un registro abandonado o al marcar un registro como DELETED.
 */
class RecordRepository(
    private val database: BitacoraDatabase,
    private val assetStore: AssetStore,
    private val timeProvider: TimeProvider = SystemTimeProvider
) {
    private val records = database.recordDao()
    private val assets = database.assetDao()
    private val categories = database.categoryDao()

    // --- Observación / lectura ---

    fun observeHistory(): Flow<List<Record>> =
        records.observeActive().map { entities -> entities.map { it.toDomain() } }

    fun observeRecord(recordId: UUID): Flow<Record?> =
        records.observeById(Uuids.canonical(recordId)).map { entities ->
            entities.firstOrNull()?.toDomain()
        }

    fun observeAssets(recordId: UUID): Flow<List<Asset>> =
        assets.observeByRecord(Uuids.canonical(recordId)).map { entities ->
            entities.map { it.toDomain() }
        }

    fun observeCategories(): Flow<List<Category>> =
        categories.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun getRecord(recordId: UUID): Record? =
        records.getById(Uuids.canonical(recordId))?.toDomain()

    suspend fun getAssets(recordId: UUID): List<Asset> =
        assets.getByRecord(Uuids.canonical(recordId)).map { it.toDomain() }

    suspend fun listCategories(): List<Category> =
        categories.getAll().map { it.toDomain() }

    // --- Captura ---

    suspend fun createRecordingRecord(
        mode: CaptureMode,
        recordId: UUID = UUID.randomUUID(),
        atMillis: Long = timeProvider.nowMillis()
    ): Record {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val record = Record(
            id = recordId,
            createdAt = atMillis,
            updatedAt = atMillis,
            title = null,
            description = null,
            mode = mode,
            state = CaptureState.RECORDING,
            transcript = null,
            transcriptProvider = null,
            transcriptStatus = TranscriptStatus.NONE,
            favorite = false,
            categoryId = null,
            errorCode = null
        )
        records.insert(record.toEntity())
        return record
    }

    /**
     * Registra un asset ya presente en el almacén privado. La ruta debe ser
     * canónica y pertenecer al registro; no se aceptan rutas externas.
     */
    suspend fun addAsset(
        recordId: UUID,
        type: AssetType,
        relativePath: String,
        mimeType: String,
        sizeBytes: Long,
        sha256: String?,
        durationMs: Long?,
        state: AssetState = AssetState.PRESENT,
        assetId: UUID = UUID.randomUUID()
    ): Asset {
        require(AssetPaths.belongsToRecord(relativePath, recordId)) {
            "El asset no pertenece al directorio privado del registro"
        }
        require(assetStore.resolve(relativePath) != null) {
            "La ruta del asset no es segura"
        }
        val recordKey = Uuids.canonical(recordId)
        val asset = Asset(
            id = assetId,
            recordId = recordId,
            type = type,
            relativePath = relativePath,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            sha256 = sha256,
            durationMs = durationMs,
            state = state
        )
        return database.withTransaction {
            val record = records.getById(recordKey)
                ?: throw IllegalArgumentException("Registro inexistente: $recordKey")
            require(record.state != CaptureState.DELETED.name) {
                "No se pueden añadir assets a un registro DELETED"
            }
            assets.insert(asset.toEntity())
            asset
        }
    }

    /**
     * Aplica el estado final de una captura sólo si el registro sigue en
     * `RECORDING`. `transcriptPending` únicamente encola STT (estado PENDING)
     * cuando hay un original de audio capturado; la captura no espera a STT.
     */
    suspend fun finalizeCapture(
        recordId: UUID,
        state: CaptureState,
        errorCode: String?,
        transcriptPending: Boolean,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(
            state == CaptureState.COMPLETED ||
                state == CaptureState.PARTIAL ||
                state == CaptureState.FAILED
        ) { "Estado final de captura inválido: $state" }
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val key = Uuids.canonical(recordId)
        return database.withTransaction {
            val existing = records.getById(key) ?: return@withTransaction false
            if (existing.state != CaptureState.RECORDING.name) {
                return@withTransaction false
            }
            val currentStatus = TranscriptStatus.valueOf(existing.transcriptStatus)
            val shouldQueue = transcriptPending &&
                state != CaptureState.FAILED &&
                currentStatus == TranscriptStatus.NONE
            val nextStatus = if (shouldQueue) TranscriptStatus.PENDING else currentStatus
            val updated = records.finalizeRecording(
                id = key,
                state = state.name,
                errorCode = errorCode?.trim(),
                updatedAt = maxOf(atMillis, existing.updatedAt),
                transcriptStatus = nextStatus.name
            )
            updated > 0
        }
    }

    /**
     * Recupera registros que quedaron en `RECORDING` (proceso terminado,
     * reinicio, etc.) como `PARTIAL`. No toca assets ni ficheros.
     */
    suspend fun recoverAbandonedRecordings(
        atMillis: Long = timeProvider.nowMillis(),
        reasonCode: String = CaptureRecovery.ERROR_ABANDONED
    ): List<UUID> {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        require(reasonCode.isNotBlank()) { "reasonCode no puede estar vacío" }
        return database.withTransaction {
            val recoveredIds = ArrayList<UUID>()
            for (entity in records.getRecording()) {
                val record = entity.toDomain()
                val recovered = CaptureRecovery.recoverAbandoned(
                    record = record,
                    nowMillis = maxOf(atMillis, record.createdAt),
                    reasonCode = reasonCode
                ) ?: continue
                val updated = records.recoverRecording(
                    id = Uuids.canonical(recovered.id),
                    state = recovered.state.name,
                    errorCode = recovered.errorCode,
                    updatedAt = recovered.updatedAt
                )
                if (updated > 0) recoveredIds.add(recovered.id)
            }
            recoveredIds
        }
    }

    // --- Notas / metadatos / borrado lógico ---

    suspend fun updateDetails(
        recordId: UUID,
        title: String?,
        description: String?,
        favorite: Boolean,
        categoryId: UUID?,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val key = Uuids.canonical(recordId)
        val categoryKey = categoryId?.let(Uuids::canonical)
        return database.withTransaction {
            val existing = records.getById(key) ?: return@withTransaction false
            if (existing.state == CaptureState.DELETED.name) return@withTransaction false
            if (categoryKey != null && categories.getById(categoryKey) == null) {
                return@withTransaction false
            }
            records.updateDetails(
                id = key,
                title = title,
                description = description,
                favorite = favorite,
                categoryId = categoryKey,
                updatedAt = maxOf(atMillis, existing.updatedAt)
            ) > 0
        }
    }

    /**
     * Borrado lógico. Los assets y ficheros permanecen intactos; una purga
     * física sólo puede hacerse mediante una acción explícita posterior.
     */
    suspend fun markDeleted(
        recordId: UUID,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val key = Uuids.canonical(recordId)
        return database.withTransaction {
            val existing = records.getById(key) ?: return@withTransaction false
            if (existing.state == CaptureState.DELETED.name) return@withTransaction false
            records.markDeleted(key, maxOf(atMillis, existing.updatedAt)) > 0
        }
    }

    // --- Categorías ---

    suspend fun createCategory(
        name: String,
        categoryId: UUID = UUID.randomUUID(),
        atMillis: Long = timeProvider.nowMillis()
    ): Category {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val category = Category(
            id = categoryId,
            name = name,
            createdAt = atMillis,
            updatedAt = atMillis
        )
        categories.insert(category.toEntity())
        return category
    }

    suspend fun renameCategory(
        categoryId: UUID,
        name: String,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        require(name.isNotBlank()) { "El nombre de la categoría no puede estar vacío" }
        val key = Uuids.canonical(categoryId)
        return database.withTransaction {
            val existing = categories.getById(key) ?: return@withTransaction false
            categories.rename(
                id = key,
                name = name,
                updatedAt = maxOf(atMillis, existing.updatedAt)
            ) > 0
        }
    }

    suspend fun deleteCategory(
        categoryId: UUID,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val key = Uuids.canonical(categoryId)
        return database.withTransaction {
            val existing = categories.getById(key) ?: return@withTransaction false
            records.clearCategory(key, maxOf(atMillis, existing.updatedAt))
            categories.deleteById(key) > 0
        }
    }

    // --- Transcripción local (asíncrona, una cada vez) ---

    /**
     * Toma el siguiente registro PENDING con audio transcribible y lo marca
     * PROCESSING en una transacción. Al ser la única puerta de reclamo, dos
     * workers no procesan el mismo registro.
     */
    suspend fun claimNextTranscription(
        atMillis: Long = timeProvider.nowMillis()
    ): Record? {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        return database.withTransaction {
            val candidate = records.findNextTranscription() ?: return@withTransaction null
            val claimed = records.markTranscriptionProcessing(
                id = candidate.id,
                updatedAt = maxOf(atMillis, candidate.updatedAt)
            )
            if (claimed > 0) records.getById(candidate.id)?.toDomain() else null
        }
    }

    /**
     * Devuelve a PENDING las transcripciones que quedaron PROCESSING tras un
     * cierre inesperado. Los originales no se modifican.
     */
    suspend fun resetInterruptedTranscriptions(
        atMillis: Long = timeProvider.nowMillis()
    ): Int {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        return records.resetProcessingTranscriptions(atMillis)
    }

    suspend fun completeTranscription(
        recordId: UUID,
        provider: String,
        transcript: String,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(provider.isNotBlank()) { "provider no puede estar vacío" }
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val key = Uuids.canonical(recordId)
        return database.withTransaction {
            val existing = records.getById(key) ?: return@withTransaction false
            records.completeTranscription(
                id = key,
                provider = provider,
                transcript = transcript,
                updatedAt = maxOf(atMillis, existing.updatedAt)
            ) > 0
        }
    }

    /**
     * Marca fallo de STT sin borrar el transcript previo ni el audio original.
     */
    suspend fun failTranscription(
        recordId: UUID,
        provider: String?,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(provider == null || provider.isNotBlank()) { "provider vacío" }
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val key = Uuids.canonical(recordId)
        return database.withTransaction {
            val existing = records.getById(key) ?: return@withTransaction false
            records.failTranscription(
                id = key,
                provider = provider,
                updatedAt = maxOf(atMillis, existing.updatedAt)
            ) > 0
        }
    }

    suspend fun retryTranscription(
        recordId: UUID,
        atMillis: Long = timeProvider.nowMillis()
    ): Boolean {
        require(atMillis >= 0) { "atMillis debe ser no negativo" }
        val key = Uuids.canonical(recordId)
        return database.withTransaction {
            val existing = records.getById(key) ?: return@withTransaction false
            records.requeueTranscription(
                id = key,
                updatedAt = maxOf(atMillis, existing.updatedAt)
            ) > 0
        }
    }

    // --- Integridad de assets ---

    /**
     * Comprueba el fichero privado contra tamaño y SHA-256 registrados y
     * actualiza el estado del asset si cambió. Devuelve el estado observado.
     */
    suspend fun refreshAssetIntegrity(assetId: UUID): AssetState? {
        val key = Uuids.canonical(assetId)
        return database.withTransaction {
            val entity = assets.getById(key) ?: return@withTransaction null
            val asset = entity.toDomain()
            val observed = assetStore.inspect(
                relativePath = asset.relativePath,
                expectedSizeBytes = asset.sizeBytes,
                expectedSha256 = asset.sha256
            )
            if (observed != asset.state) {
                assets.updateIntegrity(
                    id = key,
                    state = observed.name,
                    sizeBytes = asset.sizeBytes,
                    sha256 = asset.sha256
                )
            }
            observed
        }
    }
}
