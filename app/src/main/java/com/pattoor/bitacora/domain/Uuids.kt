package com.pattoor.bitacora.domain

import java.util.Locale
import java.util.UUID

/** Utilidades para mantener el identificador UUID canónico en minúsculas. */
object Uuids {
    private val CANONICAL_PATTERN =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    fun canonical(uuid: UUID): String = uuid.toString().lowercase(Locale.ROOT)

    fun isCanonical(value: String): Boolean = CANONICAL_PATTERN.matches(value)

    /** Acepta sólo la representación canónica en minúsculas. */
    fun parseCanonical(value: String): UUID? {
        if (!isCanonical(value)) return null
        return try {
            UUID.fromString(value)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun parseCanonicalOrThrow(value: String): UUID =
        parseCanonical(value) ?: throw IllegalArgumentException("UUID no canónico: $value")
}
