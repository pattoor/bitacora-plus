package com.pattoor.bitacora.transcription

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

internal object SafeZipExtractor {
    private const val MAX_ENTRIES = 20_000
    private const val MAX_UNCOMPRESSED_BYTES = 512L * 1024L * 1024L

    fun extract(input: InputStream, destination: File) {
        require(destination.mkdirs() || destination.isDirectory) {
            "Could not create extraction directory"
        }
        val seen = HashSet<String>()
        var entries = 0
        var total = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= MAX_ENTRIES) { "Archive has too many entries" }
                val normalized = safeEntryName(entry.name)
                require(seen.add(normalized)) { "Duplicate archive entry: $normalized" }
                val output = File(destination, normalized)
                require(output.canonicalFile.toPath().startsWith(destination.canonicalFile.toPath())) {
                    "Archive entry escapes destination"
                }
                if (entry.isDirectory) {
                    require(output.mkdirs() || output.isDirectory) { "Could not create directory" }
                } else {
                    output.parentFile?.mkdirs()
                    output.outputStream().buffered().use { out ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= MAX_UNCOMPRESSED_BYTES) {
                                "Archive expands beyond the safety limit"
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun safeEntryName(name: String): String {
        require(name.isNotBlank()) { "Archive entry has no name" }
        require(!name.startsWith("/") && !name.startsWith("\\") && !Regex("^[A-Za-z]:").containsMatchIn(name)) {
            "Absolute archive path is not allowed"
        }
        val normalized = name.replace('\\', '/')
        val trimmed = normalized.trimEnd('/')
        require(trimmed.isNotBlank()) { "Archive entry has no usable path" }
        require(trimmed.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
            "Unsafe archive path"
        }
        return trimmed.trimStart('/')
    }
}

