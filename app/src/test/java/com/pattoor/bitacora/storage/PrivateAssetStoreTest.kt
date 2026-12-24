package com.pattoor.bitacora.storage

import com.pattoor.bitacora.domain.AssetState
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID

class PrivateAssetStoreTest {

    private lateinit var root: File
    private lateinit var store: PrivateAssetStore

    private val recordId: UUID = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val assetId: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private val secondAssetId: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")

    @Before
    fun setUp() {
        root = Files.createTempDirectory("bitacora-asset-store-test").toFile()
        store = PrivateAssetStore(root)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun write_asset_persists_private_file_with_checksum_and_size() {
        val payload = "hola bitácora".toByteArray(Charsets.UTF_8)

        val stored = store.writeAsset(recordId, assetId, "txt") { output -> output.write(payload) }

        assertEquals(
            "records/11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222.txt",
            stored.relativePath
        )
        assertEquals(payload.size.toLong(), stored.sizeBytes)
        assertEquals(Checksums.sha256Hex(payload), stored.sha256)

        val file = store.resolve(stored.relativePath)
        assertNotNull(file)
        assertTrue(file!!.isFile)
        assertArrayEquals(payload, file.readBytes())
        assertTrue(file.canonicalPath.startsWith(root.canonicalPath + File.separator))
        assertEquals(AssetState.PRESENT, store.inspect(stored.relativePath, stored.sizeBytes, stored.sha256))

        val files = store.listRecordFiles(recordId)
        assertEquals(listOf("22222222-2222-4222-8222-222222222222.txt"), files.map { it.name })
        val leftovers = file.parentFile!!.listFiles()!!.filter { it.name.endsWith(".part") }
        assertTrue("No deben quedar temporales", leftovers.isEmpty())
    }

    @Test
    fun write_asset_failure_cleans_temp_and_keeps_existing_original() {
        val payload = "original".toByteArray(Charsets.UTF_8)
        val stored = store.writeAsset(recordId, assetId, "txt") { output -> output.write(payload) }
        val original = store.resolve(stored.relativePath)!!

        var failed = false
        try {
            store.writeAsset(recordId, secondAssetId, "txt") { output ->
                output.write("parcial".toByteArray(Charsets.UTF_8))
                throw IOException("fallo simulado de grabación")
            }
        } catch (_: IOException) {
            failed = true
        }

        assertTrue(failed)
        val failedTarget = store.resolve(
            AssetPaths.relativePath(recordId, secondAssetId, "txt")
        )!!
        assertFalse("Un fallo no publica el asset", failedTarget.exists())
        assertArrayEquals(payload, original.readBytes())

        val directory = original.parentFile!!
        assertEquals(
            listOf("22222222-2222-4222-8222-222222222222.txt"),
            directory.listFiles()!!.map { it.name }.sorted()
        )
    }

    @Test
    fun write_asset_never_overwrites_existing_asset() {
        val originalPayload = "versión uno".toByteArray(Charsets.UTF_8)
        val stored = store.writeAsset(recordId, assetId, "txt") { output -> output.write(originalPayload) }
        val original = store.resolve(stored.relativePath)!!
        val snapshot = original.readBytes()

        var rejected = false
        try {
            store.writeAsset(recordId, assetId, "txt") { output ->
                output.write("versión dos".toByteArray(Charsets.UTF_8))
            }
        } catch (_: IOException) {
            rejected = true
        }

        assertTrue(rejected)
        assertArrayEquals(snapshot, original.readBytes())
        assertEquals(AssetState.PRESENT, store.inspect(stored.relativePath, stored.sizeBytes, stored.sha256))
    }

    @Test
    fun inspect_detects_missing_truncated_and_corrupted_files() {
        val payload = "contenido íntegro".toByteArray(Charsets.UTF_8)
        val stored = store.writeAsset(recordId, assetId, "txt") { output -> output.write(payload) }
        val file = store.resolve(stored.relativePath)!!

        assertEquals(AssetState.PRESENT, store.inspect(stored.relativePath, stored.sizeBytes, stored.sha256))
        assertEquals(
            AssetState.PRESENT,
            store.inspect(stored.relativePath, stored.sizeBytes, expectedSha256 = null)
        )

        // Mismo tamaño, bytes distintos => CORRUPT por SHA-256.
        val tampered = ByteArray(payload.size) { 0x41 }
        file.writeBytes(tampered)
        assertEquals(AssetState.CORRUPT, store.inspect(stored.relativePath, stored.sizeBytes, stored.sha256))

        // Tamaño distinto => CORRUPT.
        file.writeBytes(payload.dropLast(1).toByteArray())
        assertEquals(AssetState.CORRUPT, store.inspect(stored.relativePath, stored.sizeBytes, stored.sha256))

        // Ausente => MISSING.
        assertTrue(file.delete())
        assertEquals(AssetState.MISSING, store.inspect(stored.relativePath, stored.sizeBytes, stored.sha256))

        // Ruta insegura => CORRUPT, nunca resuelve fuera de baseDir.
        assertEquals(AssetState.CORRUPT, store.inspect("../escape.txt", 1L, null))
        assertNull(store.resolve("../escape.txt"))
        assertNull(store.resolve("records/$recordId/../../escape.txt"))
        assertNull(store.resolve("records/$recordId/not-an-asset.txt"))
        assertNull(store.resolve(file.absolutePath))
    }

    @Test
    fun write_asset_rejects_unsafe_extension_without_touching_disk() {
        var rejected = false
        try {
            store.writeAsset(recordId, assetId, "../txt") { output -> output.write(1) }
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
        assertFalse(root.listFiles()?.any { it.isDirectory } ?: false)
    }

    @Test
    fun listing_ignores_temporaries_and_dotfiles() {
        val stored = store.writeAsset(recordId, assetId, "png") { output -> output.write(byteArrayOf(1, 2, 3)) }
        val directory = store.resolve(stored.relativePath)!!.parentFile!!
        val temp = File(directory, ".22222222-2222-4222-8222-222222222222.part")
        temp.writeBytes(byteArrayOf(9))

        val files = store.listRecordFiles(recordId)

        assertEquals(listOf("22222222-2222-4222-8222-222222222222.png"), files.map { it.name })
    }

    @Test
    fun delete_asset_and_record_directory_are_explicit() {
        val stored = store.writeAsset(recordId, assetId, "jpg") { output -> output.write(byteArrayOf(7)) }
        val file = store.resolve(stored.relativePath)!!
        val directory = file.parentFile!!

        assertTrue(store.deleteAsset(stored.relativePath))
        assertFalse(file.exists())
        assertFalse(store.deleteAsset(stored.relativePath))

        store.writeAsset(recordId, assetId, "jpg") { output -> output.write(byteArrayOf(8)) }
        assertTrue(directory.exists())
        assertTrue(store.deleteRecordDirectory(recordId))
        assertFalse(directory.exists())
        assertFalse(store.deleteRecordDirectory(recordId))
        assertTrue(root.exists())
    }
}
