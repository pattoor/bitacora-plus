package com.pattoor.bitacora.storage

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Cálculo y validación de SHA-256 en hexadecimal minúsculas. */
object Checksums {
    const val SHA256_ALGORITHM: String = "SHA-256"
    const val SHA256_HEX_LENGTH: Int = 64

    private const val HEX_DIGITS = "0123456789abcdef"
    private const val BUFFER_SIZE = 8192

    fun sha256Hex(bytes: ByteArray): String =
        toHex(MessageDigest.getInstance(SHA256_ALGORITHM).digest(bytes))

    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance(SHA256_ALGORITHM)
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) digest.update(buffer, 0, read)
        }
        return toHex(digest.digest())
    }

    fun sha256Hex(file: File): String =
        file.inputStream().buffered().use { sha256Hex(it) }

    fun toHex(bytes: ByteArray): String {
        val builder = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xff
            builder.append(HEX_DIGITS[value ushr 4])
            builder.append(HEX_DIGITS[value and 0x0f])
        }
        return builder.toString()
    }

    fun isValidSha256Hex(value: String): Boolean =
        value.length == SHA256_HEX_LENGTH && value.all { it in '0'..'9' || it in 'a'..'f' }

    fun constantTimeEquals(first: String, second: String): Boolean =
        MessageDigest.isEqual(first.toByteArray(Charsets.UTF_8), second.toByteArray(Charsets.UTF_8))
}
