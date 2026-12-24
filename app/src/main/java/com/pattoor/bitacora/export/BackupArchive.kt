package com.pattoor.bitacora.export

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

data class BackupManifest(
    val formatVersion: Int,
    val createdAt: Long,
    val recordCount: Int,
    val assetCount: Int,
    val checksums: Map<String, String>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("formatVersion", formatVersion)
        put("createdAt", createdAt)
        put("recordCount", recordCount)
        put("assetCount", assetCount)
        put("checksums", JSONObject(checksums))
    }

    companion object {
        fun fromJson(json: JSONObject): BackupManifest {
            require(json.optInt("formatVersion", -1) == 1) {
                "Unsupported backup format"
            }
            val checksumJson = json.optJSONObject("checksums")
                ?: error("Backup checksums are missing")
            val checksums = checksumJson.keys().asSequence().associateWith { key ->
                checksumJson.getString(key)
            }
            return BackupManifest(
                formatVersion = 1,
                createdAt = json.getLong("createdAt"),
                recordCount = json.getInt("recordCount"),
                assetCount = json.getInt("assetCount"),
                checksums = checksums,
            )
        }
    }
}

object BackupArchive {
    private const val MAX_ENTRIES = 20_000
    private const val MAX_UNCOMPRESSED_BYTES = 2L * 1024L * 1024L * 1024L

    fun create(input: BackupInput, output: OutputStream, now: Long = System.currentTimeMillis()): BackupManifest {
        require(input.categoriesJson.trim().startsWith("[")) { "categoriesJson must be an array" }
        require(input.assets.all { it.sourceFile.isFile }) { "All assets must exist" }
        val checksums = linkedMapOf<String, String>()
        ZipOutputStream(output.buffered()).use { zip ->
            val recordsJson = JSONArray()
            input.records.forEach { record ->
                recordsJson.put(JSONObject().apply {
                    put("id", record.id)
                    put("createdAt", record.createdAt)
                    put("updatedAt", record.updatedAt)
                    put("title", record.title)
                    put("description", record.description)
                    put("mode", record.mode)
                    put("state", record.state)
                    put("transcript", record.transcript)
                    put("transcriptProvider", record.transcriptProvider)
                    put("favorite", record.favorite)
                    put("categoryId", record.categoryId)
                })
            }
            writeText(zip, "records.json", recordsJson.toString())
            writeText(zip, "categories.json", input.categoriesJson)

            input.assets.forEach { asset ->
                require(SAFE_ID.matches(asset.id) && SAFE_ID.matches(asset.recordId)) {
                    "Invalid asset or record UUID"
                }
                val extension = extensionFor(asset.mimeType)
                val path = "assets/${asset.recordId}/${asset.id}$extension"
                val actualSha256 = sha256(asset.sourceFile)
                require(actualSha256 == asset.sha256.lowercase()) {
                    "Asset checksum does not match the source file"
                }
                require(checksums.put(path, actualSha256) == null) { "Duplicate asset path" }
                writeFile(zip, path, asset.sourceFile)
            }

            val manifest = BackupManifest(
                formatVersion = 1,
                createdAt = now,
                recordCount = input.records.size,
                assetCount = input.assets.size,
                checksums = checksums,
            )
            writeText(zip, "manifest.json", manifest.toJson().toString())
            return manifest
        }
    }

    /**
     * Validates every path and checksum before returning extracted files. The
     * caller owns [destination] and should only merge it after validation.
     */
    fun validateAndExtract(input: InputStream, destination: File): BackupManifest {
        require(destination.mkdirs() || destination.isDirectory) {
            "Could not create restore staging directory"
        }
        val entries = linkedMapOf<String, File>()
        var total = 0L
        ZipInputStream(input.buffered()).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                require(count <= MAX_ENTRIES) { "Backup has too many entries" }
                val name = safePath(entry.name)
                require(entries[name] == null) { "Duplicate backup entry: $name" }
                val file = File(destination, name)
                require(file.canonicalFile.toPath().startsWith(destination.canonicalFile.toPath())) {
                    "Backup path escapes staging directory"
                }
                if (entry.isDirectory) {
                    require(file.mkdirs() || file.isDirectory) { "Could not create directory" }
                } else {
                    file.parentFile?.mkdirs()
                    file.outputStream().buffered().use { out ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= MAX_UNCOMPRESSED_BYTES) { "Backup is too large" }
                            out.write(buffer, 0, read)
                        }
                    }
                    entries[name] = file
                }
                zip.closeEntry()
            }
        }
        val manifestFile = entries["manifest.json"] ?: error("manifest.json is missing")
        val manifest = BackupManifest.fromJson(JSONObject(manifestFile.readText()))
        require(entries.containsKey("records.json")) { "records.json is missing" }
        require(entries.containsKey("categories.json")) { "categories.json is missing" }
        require(manifest.checksums.keys.all { entries.containsKey(it) }) {
            "Backup references a missing asset"
        }
        manifest.checksums.forEach { (path, expected) ->
            require(sha256(entries.getValue(path)) == expected.lowercase()) {
                "Checksum mismatch for $path"
            }
        }
        return manifest
    }

    private fun writeText(zip: ZipOutputStream, path: String, text: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun writeFile(zip: ZipOutputStream, path: String, file: File) {
        zip.putNextEntry(ZipEntry(path))
        file.inputStream().buffered().use { input -> input.copyTo(zip) }
        zip.closeEntry()
    }

    private fun safePath(name: String): String {
        require(name.isNotBlank() && !name.startsWith("/") && !name.startsWith("\\")) {
            "Unsafe backup path"
        }
        val normalized = name.replace('\\', '/')
        require(!Regex("^[A-Za-z]:").containsMatchIn(normalized)) { "Absolute backup path" }
        val trimmed = normalized.trimEnd('/')
        require(trimmed.isNotBlank()) { "Backup path is empty" }
        require(trimmed.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
            "Traversal in backup path"
        }
        return trimmed
    }

    private fun extensionFor(mimeType: String): String = when (mimeType.lowercase()) {
        "image/png" -> ".png"
        "audio/wav", "audio/x-wav" -> ".wav"
        "audio/mp4" -> ".m4a"
        "video/mp4" -> ".mp4"
        else -> ".bin"
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private val SAFE_ID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
}

