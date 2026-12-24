package com.pattoor.bitacora.capture

import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import com.pattoor.bitacora.domain.Record
import com.pattoor.bitacora.domain.TranscriptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class CaptureRecoveryTest {

    private val recordId: UUID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
    private val categoryId: UUID = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")

    private fun record(state: CaptureState = CaptureState.RECORDING): Record = Record(
        id = recordId,
        createdAt = 1_000L,
        updatedAt = 1_000L,
        title = "Título con ñ y espacios",
        description = "Descripción exacta",
        mode = CaptureMode.SCREENSHOT_AUDIO,
        state = state,
        transcript = null,
        transcriptProvider = null,
        transcriptStatus = TranscriptStatus.NONE,
        favorite = true,
        categoryId = categoryId,
        errorCode = null
    )

    @Test
    fun abandoned_recording_is_recovered_as_partial_without_touching_content() {
        val original = record()

        val recovered = CaptureRecovery.recoverAbandoned(original, nowMillis = 5_000L)

        assertNotNull(recovered)
        recovered!!
        assertEquals(CaptureState.PARTIAL, recovered.state)
        assertEquals(5_000L, recovered.updatedAt)
        assertEquals(CaptureRecovery.ERROR_ABANDONED, recovered.errorCode)
        assertEquals(original.copy(state = CaptureState.PARTIAL, updatedAt = 5_000L, errorCode = CaptureRecovery.ERROR_ABANDONED), recovered)
        // No se altera ningún otro campo del registro.
        assertEquals(original.id, recovered.id)
        assertEquals(original.createdAt, recovered.createdAt)
        assertEquals(original.title, recovered.title)
        assertEquals(original.description, recovered.description)
        assertEquals(original.mode, recovered.mode)
        assertEquals(original.transcript, recovered.transcript)
        assertEquals(original.favorite, recovered.favorite)
        assertEquals(original.categoryId, recovered.categoryId)
    }

    @Test
    fun recovery_preserves_updated_at_if_clock_is_behind() {
        val original = record().copy(updatedAt = 4_500L, createdAt = 1_000L)

        val recovered = CaptureRecovery.recoverAbandoned(original, nowMillis = 2_000L)

        assertNotNull(recovered)
        assertEquals(4_500L, recovered!!.updatedAt)
        assertEquals(CaptureState.PARTIAL, recovered.state)
    }

    @Test
    fun recovery_accepts_custom_reason_code() {
        val recovered = CaptureRecovery.recoverAbandoned(
            record = record(),
            nowMillis = 5_000L,
            reasonCode = "PROCESS_RESTARTED"
        )

        assertEquals("PROCESS_RESTARTED", recovered?.errorCode)
    }

    @Test
    fun recovery_ignores_records_not_in_recording_state() {
        val states = listOf(
            CaptureState.COMPLETED,
            CaptureState.PARTIAL,
            CaptureState.FAILED,
            CaptureState.DELETED
        )
        for (state in states) {
            assertNull(
                "No debe recuperar estado $state",
                CaptureRecovery.recoverAbandoned(record(state), nowMillis = 5_000L)
            )
        }
    }

    @Test
    fun recovery_of_already_recovered_record_is_noop() {
        val first = CaptureRecovery.recoverAbandoned(record(), nowMillis = 5_000L)
        assertNotNull(first)
        assertNull(CaptureRecovery.recoverAbandoned(first!!, nowMillis = 6_000L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun recovery_rejects_blank_reason_code() {
        CaptureRecovery.recoverAbandoned(record(), nowMillis = 5_000L, reasonCode = " ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun recovery_rejects_negative_clock() {
        CaptureRecovery.recoverAbandoned(record(), nowMillis = -1L)
    }
}
