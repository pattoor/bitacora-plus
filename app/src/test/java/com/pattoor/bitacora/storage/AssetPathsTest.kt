package com.pattoor.bitacora.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class AssetPathsTest {

    private val recordId: UUID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
    private val assetId: UUID = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
    private val otherRecordId: UUID = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccccc")

    @Test
    fun relative_path_uses_canonical_lowercase_ids_and_normalized_extension() {
        assertEquals(
            "records/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa/bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb.png",
            AssetPaths.relativePath(recordId, assetId, ".PNG")
        )
    }

    @Test
    fun rejects_unsafe_extensions() {
        val invalidExtensions = listOf("", "  ", "../png", "png/", "p n g", "toolongextension", "png\\x")
        for (extension in invalidExtensions) {
            var threw = false
            try {
                AssetPaths.relativePath(recordId, assetId, extension)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Debe rechazar extensión '$extension'", threw)
        }
    }

    @Test
    fun validates_and_scopes_relative_paths() {
        val path = AssetPaths.relativePath(recordId, assetId, "jpg")
        assertTrue(AssetPaths.isValidRelativePath(path))
        assertTrue(AssetPaths.belongsToRecord(path, recordId))
        assertFalse(AssetPaths.belongsToRecord(path, otherRecordId))

        val unsafe = listOf(
            "/records/$recordId/$assetId.jpg",
            "records/$recordId/../$assetId.jpg",
            "records/$recordId/$assetId.jpg/extra",
            "records/${recordId.toString().uppercase()}/$assetId.jpg",
            "records/$recordId/$assetId.JPG",
            "records/$recordId/$assetId",
            "other/$recordId/$assetId.jpg",
            "",
            "records\\$recordId\\$assetId.jpg"
        )
        for (candidate in unsafe) {
            assertFalse("Debe rechazar '$candidate'", AssetPaths.isValidRelativePath(candidate))
            assertFalse("No pertenece '$candidate'", AssetPaths.belongsToRecord(candidate, recordId))
        }
    }

    @Test
    fun mime_type_mapping_is_bidirectional_for_supported_types() {
        assertEquals("png", AssetMimeTypes.extensionFor("image/png"))
        assertEquals("jpg", AssetMimeTypes.extensionFor("IMAGE/JPEG; charset=binary"))
        assertEquals("m4a", AssetMimeTypes.extensionFor("audio/mp4"))
        assertEquals("image/png", AssetMimeTypes.mimeTypeFor(".PNG"))
        assertEquals("audio/wav", AssetMimeTypes.mimeTypeFor("wav"))
        assertNull(AssetMimeTypes.extensionFor("application/octet-stream"))
        assertNull(AssetMimeTypes.mimeTypeFor("exe"))
    }

    @Test
    fun path_belongs_only_to_its_record_directory() {
        assertNotNull(AssetPaths.recordRelativeDir(recordId))
        assertEquals("records/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", AssetPaths.recordRelativeDir(recordId))
    }
}
