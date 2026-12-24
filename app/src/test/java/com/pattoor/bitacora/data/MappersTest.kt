package com.pattoor.bitacora.data

import com.pattoor.bitacora.domain.Asset
import com.pattoor.bitacora.domain.AssetState
import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import com.pattoor.bitacora.domain.Category
import com.pattoor.bitacora.domain.Record
import com.pattoor.bitacora.domain.TranscriptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class MappersTest {

    private val recordId: UUID = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val assetId: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private val categoryId: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")

    @Test
    fun record_entity_roundtrip_preserves_all_fields_and_canonical_ids() {
        val record = Record(
            id = recordId,
            createdAt = 10L,
            updatedAt = 20L,
            title = "Título exacto",
            description = "Descripción con ñ",
            mode = CaptureMode.SCREENSHOT_AUDIO,
            state = CaptureState.PARTIAL,
            transcript = "texto",
            transcriptProvider = "native",
            transcriptStatus = TranscriptStatus.FAILED,
            favorite = true,
            categoryId = categoryId,
            errorCode = "MIC_DENIED"
        )

        val entity = record.toEntity()

        assertEquals("11111111-1111-4111-8111-111111111111", entity.id)
        assertEquals("33333333-3333-4333-8333-333333333333", entity.categoryId)
        assertEquals("SCREENSHOT_AUDIO", entity.mode)
        assertEquals("PARTIAL", entity.state)
        assertEquals("FAILED", entity.transcriptStatus)
        assertEquals(record, entity.toDomain())
    }

    @Test
    fun record_entity_roundtrip_supports_null_optional_fields() {
        val record = Record(
            id = recordId,
            createdAt = 0L,
            updatedAt = 0L,
            title = null,
            description = null,
            mode = CaptureMode.NOTE,
            state = CaptureState.COMPLETED,
            transcript = null,
            transcriptProvider = null,
            transcriptStatus = TranscriptStatus.NONE,
            favorite = false,
            categoryId = null,
            errorCode = null
        )

        val entity = record.toEntity()
        assertNull(entity.categoryId)
        assertEquals(record, entity.toDomain())
    }

    @Test
    fun asset_entity_roundtrip_preserves_all_fields() {
        val hash = "ab".repeat(32)
        val asset = Asset(
            id = assetId,
            recordId = recordId,
            type = AssetType.AUDIO,
            relativePath = "records/11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.m4a",
            mimeType = "audio/mp4",
            sizeBytes = 4_096L,
            sha256 = hash,
            durationMs = 2_500L,
            state = AssetState.PARTIAL
        )

        val entity = asset.toEntity()

        assertEquals("AUDIO", entity.type)
        assertEquals("PARTIAL", entity.state)
        assertEquals(hash, entity.sha256)
        assertEquals(asset, entity.toDomain())
    }

    @Test
    fun asset_entity_roundtrip_supports_null_hash_and_duration() {
        val asset = Asset(
            id = assetId,
            recordId = recordId,
            type = AssetType.VIDEO,
            relativePath = "records/11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.mp4",
            mimeType = "video/mp4",
            sizeBytes = 0L,
            sha256 = null,
            durationMs = null,
            state = AssetState.MISSING
        )

        val entity = asset.toEntity()
        assertNull(entity.sha256)
        assertNull(entity.durationMs)
        assertEquals(asset, entity.toDomain())
    }

    @Test
    fun category_entity_roundtrip_preserves_all_fields() {
        val category = Category(
            id = categoryId,
            name = "Trabajo",
            createdAt = 100L,
            updatedAt = 200L
        )

        val entity = category.toEntity()

        assertEquals("33333333-3333-4333-8333-333333333333", entity.id)
        assertEquals(category, entity.toDomain())
    }

    @Test
    fun mapper_rejects_non_canonical_ids_from_storage() {
        val entity = RecordEntity(
            id = "11111111-1111-4111-8111-11111111111A",
            createdAt = 0L,
            updatedAt = 0L,
            title = null,
            description = null,
            mode = "SCREENSHOT",
            state = "COMPLETED",
            transcript = null,
            transcriptProvider = null,
            transcriptStatus = "NONE",
            favorite = false,
            categoryId = null,
            errorCode = null
        )

        val error = runCatching { entity.toDomain() }.exceptionOrNull()
        assertNotNull(error)
    }
}
