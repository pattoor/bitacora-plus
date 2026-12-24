package com.pattoor.bitacora.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class DomainModelsTest {

    private val id: UUID = UUID.fromString("11111111-1111-4111-8111-111111111111")

    @Test
    fun uuids_are_serialized_canonically_in_lowercase() {
        val uuid = UUID.fromString("AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA")
        assertEquals("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", Uuids.canonical(uuid))
        assertTrue(Uuids.isCanonical(Uuids.canonical(uuid)))
        assertEquals(uuid, Uuids.parseCanonical("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))
        assertEquals(
            UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"),
            Uuids.parseCanonicalOrThrow("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        )
    }

    @Test
    fun uuid_parser_rejects_non_canonical_forms() {
        val invalid = listOf(
            "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA",
            "1-1-1-1-1",
            "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa ",
            "urn:uuid:aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            "",
            "no-es-uuid"
        )
        for (value in invalid) {
            assertFalse(value, Uuids.isCanonical(value))
            assertNull(value, Uuids.parseCanonical(value))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun uuid_parse_or_throw_fails_for_invalid_value() {
        Uuids.parseCanonicalOrThrow("not-a-uuid")
    }

    @Test
    fun capture_modes_declare_expected_assets() {
        assertEquals(setOf(AssetType.SCREENSHOT), CaptureMode.SCREENSHOT.expectedAssets)
        assertEquals(setOf(AssetType.AUDIO), CaptureMode.AUDIO.expectedAssets)
        assertEquals(
            setOf(AssetType.SCREENSHOT, AssetType.AUDIO),
            CaptureMode.SCREENSHOT_AUDIO.expectedAssets
        )
        assertEquals(setOf(AssetType.VIDEO), CaptureMode.VIDEO.expectedAssets)
        assertEquals(setOf(AssetType.VOICE_NOTE), CaptureMode.VOICE_NOTE.expectedAssets)
        assertTrue(CaptureMode.NOTE.expectedAssets.isEmpty())
    }

    @Test
    fun record_rejects_updated_at_before_created_at() {
        val error = runCatching {
            sampleRecord(createdAt = 100L, updatedAt = 99L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun asset_rejects_invalid_size_and_hash() {
        val negativeSize = runCatching {
            sampleAsset(sizeBytes = -1L)
        }.exceptionOrNull()
        assertTrue(negativeSize is IllegalArgumentException)

        val negativeDuration = runCatching {
            sampleAsset(durationMs = -5L)
        }.exceptionOrNull()
        assertTrue(negativeDuration is IllegalArgumentException)

        val uppercaseHash = runCatching {
            sampleAsset(sha256 = "A".repeat(64))
        }.exceptionOrNull()
        assertTrue(uppercaseHash is IllegalArgumentException)

        val shortHash = runCatching {
            sampleAsset(sha256 = "a".repeat(63))
        }.exceptionOrNull()
        assertTrue(shortHash is IllegalArgumentException)
    }

    @Test
    fun category_rejects_blank_name() {
        val error = runCatching {
            Category(id = id, name = "   ", createdAt = 1L, updatedAt = 1L)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    private fun sampleRecord(createdAt: Long, updatedAt: Long): Record = Record(
        id = id,
        createdAt = createdAt,
        updatedAt = updatedAt,
        title = null,
        description = null,
        mode = CaptureMode.SCREENSHOT,
        state = CaptureState.COMPLETED,
        transcript = null,
        transcriptProvider = null,
        transcriptStatus = TranscriptStatus.NONE,
        favorite = false,
        categoryId = null,
        errorCode = null
    )

    private fun sampleAsset(
        sizeBytes: Long = 10L,
        sha256: String? = "a".repeat(64),
        durationMs: Long? = null
    ): Asset = Asset(
        id = id,
        recordId = id,
        type = AssetType.AUDIO,
        relativePath = "records/$id/$id.m4a",
        mimeType = "audio/mp4",
        sizeBytes = sizeBytes,
        sha256 = sha256,
        durationMs = durationMs,
        state = AssetState.PRESENT
    )
}
