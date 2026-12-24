package com.pattoor.bitacora.export

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.runner.RunWith
import org.junit.Test
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupArchiveTest {
    @Test
    fun createsAndValidatesManifestAndAssetChecksum() {
        val root = Files.createTempDirectory("bitacora-backup-test").toFile()
        val asset = root.resolve("note.txt").apply { writeText("contenido") }
        val id = UUID.randomUUID().toString()
        val hash = sha256(asset)
        val archive = ByteArrayOutputStream()

        val manifest = BackupArchive.create(
            BackupInput(
                records = listOf(
                    ExportRecord(
                        id = id,
                        createdAt = 1,
                        updatedAt = 1,
                        title = "Nota",
                        description = null,
                        mode = "WRITTEN_NOTE",
                        state = "COMPLETED",
                        transcript = null,
                        transcriptProvider = null,
                        favorite = false,
                        categoryId = null,
                    ),
                ),
                assets = listOf(
                    ExportAsset(
                        id = UUID.randomUUID().toString(),
                        recordId = id,
                        type = "VOICE_NOTE",
                        mimeType = "text/plain",
                        sourceFile = asset,
                        sha256 = hash,
                    ),
                ),
            ),
            archive,
        )

        assertEquals(1, manifest.recordCount)
        val restored = Files.createTempDirectory("bitacora-restore-test").toFile()
        val checked = BackupArchive.validateAndExtract(
            ByteArrayInputStream(archive.toByteArray()),
            restored,
        )
        assertEquals(1, checked.assetCount)
    }

    @Test
    fun rejectsTraversalEntry() {
        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            zip.putNextEntry(ZipEntry("../outside"))
            zip.write("bad".toByteArray())
            zip.closeEntry()
        }

        assertThrows(IllegalArgumentException::class.java) {
            BackupArchive.validateAndExtract(
                ByteArrayInputStream(archive.toByteArray()),
                Files.createTempDirectory("bitacora-invalid-restore").toFile(),
            )
        }
    }

    private fun sha256(file: java.io.File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(file.readBytes())
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

