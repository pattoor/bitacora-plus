package com.pattoor.bitacora.audio

import java.io.File
import java.io.RandomAccessFile

/**
 * Vosk accepts PCM WAV more reliably than a compressed container. This helper
 * only validates a WAV header; it never rewrites an original recording.
 */
object WavHeader {
    fun isPcmMono(file: File): Boolean {
        if (!file.isFile || file.length() < 44) return false
        return runCatching {
            RandomAccessFile(file, "r").use { input ->
                val riff = ByteArray(4).also(input::readFully)
                input.skipBytes(4)
                val wave = ByteArray(4).also(input::readFully)
                val audioFormat = readLittleEndianShort(input)
                val channels = readLittleEndianShort(input)
                riff.contentEquals("RIFF".toByteArray()) &&
                    wave.contentEquals("WAVE".toByteArray()) &&
                    audioFormat == 1 &&
                    channels == 1
            }
        }.getOrDefault(false)
    }

    private fun readLittleEndianShort(input: RandomAccessFile): Int {
        val low = input.read()
        val high = input.read()
        if (low < 0 || high < 0) return -1
        return low or (high shl 8)
    }
}

