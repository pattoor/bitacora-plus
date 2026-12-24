package com.pattoor.bitacora.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

class ChecksumsTest {

    @Test
    fun sha256_of_abc_matches_known_vector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Checksums.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun sha256_of_empty_input_matches_known_vector() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Checksums.sha256Hex(ByteArray(0))
        )
    }

    @Test
    fun stream_and_file_digest_match_byte_array_digest() {
        val payload = ByteArray(20_000) { index -> (index % 251).toByte() }
        val expected = Checksums.sha256Hex(payload)
        val tempDir = Files.createTempDirectory("bitacora-checksum-test").toFile()
        try {
            val file = File(tempDir, "sample.bin")
            file.writeBytes(payload)

            assertEquals(expected, Checksums.sha256Hex(ByteArrayInputStream(payload)))
            assertEquals(expected, Checksums.sha256Hex(file))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun toHex_encodes_bytes_with_leading_zeroes_and_lowercase() {
        assertEquals("000f10ff", Checksums.toHex(byteArrayOf(0, 15, 16, -1)))
    }

    @Test
    fun validates_canonical_sha256_hex_format() {
        val valid = "0123456789abcdef".repeat(4)
        assertTrue(Checksums.isValidSha256Hex(valid))
        assertFalse(Checksums.isValidSha256Hex(valid.uppercase()))
        assertFalse(Checksums.isValidSha256Hex(valid.dropLast(1)))
        assertFalse(Checksums.isValidSha256Hex("g" + valid.drop(1)))
    }

    @Test
    fun constant_time_equals_only_matches_identical_strings() {
        val digest = "a".repeat(64)
        assertTrue(Checksums.constantTimeEquals(digest, "a".repeat(64)))
        assertFalse(Checksums.constantTimeEquals(digest, "b".repeat(64)))
        assertFalse(Checksums.constantTimeEquals(digest, "a".repeat(63)))
    }
}
