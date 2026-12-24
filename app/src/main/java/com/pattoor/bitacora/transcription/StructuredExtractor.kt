package com.pattoor.bitacora.transcription

import com.pattoor.bitacora.domain.Record

/**
 * Reserved port for future user-configured structured extraction. v0.3 has no
 * network implementation and no credentials.
 */
interface StructuredExtractor {
    suspend fun extract(record: Record, transcript: String): Result<Map<String, String>>
}

