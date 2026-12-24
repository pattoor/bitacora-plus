package com.pattoor.bitacora.capture

import com.pattoor.bitacora.domain.AssetType
import com.pattoor.bitacora.domain.CaptureEvent
import com.pattoor.bitacora.domain.CaptureMode
import com.pattoor.bitacora.domain.CaptureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class CaptureMachineTest {

    private val recordId: UUID =
        UUID.fromString("00000000-0000-0000-0000-000000000001")

    @Test
    fun start_emits_persist_recording_and_creates_pending_tracks() {
        val transition = CaptureMachine.idle().handle(
            CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)
        )

        assertNull(transition.rejection)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistRecording(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)
            ),
            transition.effects
        )
        val recording = transition.machine.state as CaptureSessionState.Recording
        assertEquals(recordId, recording.recordId)
        assertEquals(CaptureMode.SCREENSHOT_AUDIO, recording.mode)
        assertEquals(1_000L, recording.startedAt)
        assertEquals(
            mapOf<AssetType, CaptureTrackState>(
                AssetType.SCREENSHOT to CaptureTrackState.Pending(AssetType.SCREENSHOT),
                AssetType.AUDIO to CaptureTrackState.Pending(AssetType.AUDIO)
            ),
            recording.tracks
        )
    }

    @Test
    fun screenshot_audio_completes_and_queues_transcription_when_both_tracks_captured() {
        val started = CaptureMachine.idle().handle(
            CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)
        )
        var machine = started.machine
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_010L)))
        machine = accepted(machine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 1_020L)))
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.AUDIO, 1_015L)))
        machine = accepted(machine.handle(CaptureEvent.TrackCaptured(AssetType.AUDIO, 2_030L)))

        val stopped = machine.handle(CaptureEvent.StopRequested(2_100L))

        assertNull(stopped.rejection)
        val finished = stopped.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.COMPLETED, finished.state)
        assertNull(finished.errorCode)
        assertEquals(2_100L, finished.finishedAt)
        assertTrue(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(
                    recordId = recordId,
                    state = CaptureState.COMPLETED,
                    errorCode = null,
                    finishedAt = 2_100L,
                    queueTranscription = true
                )
            ),
            stopped.effects
        )
    }

    @Test
    fun partial_when_audio_fails_but_screenshot_was_captured() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_010L)))
        machine = accepted(machine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 1_020L)))
        machine = accepted(machine.handle(CaptureEvent.TrackFailed(AssetType.AUDIO, "MIC_DENIED", 1_500L)))

        val stopped = machine.handle(CaptureEvent.StopRequested(1_600L))

        assertNull(stopped.rejection)
        val finished = stopped.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.PARTIAL, finished.state)
        assertEquals("MIC_DENIED", finished.errorCode)
        assertEquals(1_600L, finished.finishedAt)
        assertFalse(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(
                    recordId = recordId,
                    state = CaptureState.PARTIAL,
                    errorCode = "MIC_DENIED",
                    finishedAt = 1_600L,
                    queueTranscription = false
                )
            ),
            stopped.effects
        )
    }

    @Test
    fun partial_with_captured_audio_still_queues_transcription_when_screenshot_fails() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine
        // Un track pendiente puede fallar sin iniciarse (permiso denegado).
        machine = accepted(machine.handle(CaptureEvent.TrackFailed(AssetType.SCREENSHOT, "PROJECTION_DENIED", 1_050L)))
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.AUDIO, 1_060L)))
        machine = accepted(machine.handle(CaptureEvent.TrackCaptured(AssetType.AUDIO, 2_000L)))

        val stopped = machine.handle(CaptureEvent.StopRequested(2_100L))

        val finished = stopped.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.PARTIAL, finished.state)
        assertEquals("PROJECTION_DENIED", finished.errorCode)
        assertTrue(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(
                    recordId = recordId,
                    state = CaptureState.PARTIAL,
                    errorCode = "PROJECTION_DENIED",
                    finishedAt = 2_100L,
                    queueTranscription = true
                )
            ),
            stopped.effects
        )
    }

    @Test
    fun failed_when_no_track_was_captured_uses_first_plan_failure_code() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine
        machine = accepted(machine.handle(CaptureEvent.TrackFailed(AssetType.AUDIO, "MIC_DENIED", 1_100L)))
        machine = accepted(machine.handle(CaptureEvent.TrackFailed(AssetType.SCREENSHOT, "PROJECTION_DENIED", 1_200L)))

        val stopped = machine.handle(CaptureEvent.StopRequested(1_500L))

        val finished = stopped.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.FAILED, finished.state)
        // El orden de expectedAssets (SCREENSHOT, AUDIO) hace determinista el código.
        assertEquals("PROJECTION_DENIED", finished.errorCode)
        assertFalse(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(
                    recordId = recordId,
                    state = CaptureState.FAILED,
                    errorCode = "PROJECTION_DENIED",
                    finishedAt = 1_500L,
                    queueTranscription = false
                )
            ),
            stopped.effects
        )
    }

    @Test
    fun stop_request_enters_stopping_and_waits_for_unresolved_tracks() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_010L)))
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.AUDIO, 1_020L)))

        val stopRequested = machine.handle(CaptureEvent.StopRequested(2_000L))

        assertNull(stopRequested.rejection)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.StopTracks(setOf(AssetType.SCREENSHOT, AssetType.AUDIO))
            ),
            stopRequested.effects
        )
        val stopping = stopRequested.machine.state as CaptureSessionState.Stopping
        assertEquals(2_000L, stopping.stopRequestedAt)

        val afterScreenshot = stopRequested.machine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 2_010L))
        assertNull(afterScreenshot.rejection)
        assertTrue(afterScreenshot.effects.isEmpty())
        assertTrue(afterScreenshot.machine.state is CaptureSessionState.Stopping)

        val afterAudioFailure = afterScreenshot.machine.handle(CaptureEvent.TrackFailed(AssetType.AUDIO, "MIC_LOST", 2_020L))
        assertNull(afterAudioFailure.rejection)
        val finished = afterAudioFailure.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.PARTIAL, finished.state)
        assertEquals("MIC_LOST", finished.errorCode)
        assertEquals(2_020L, finished.finishedAt)
        assertFalse(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(recordId, CaptureState.PARTIAL, "MIC_LOST", 2_020L, false)
            ),
            afterAudioFailure.effects
        )
    }

    @Test
    fun stop_request_includes_pending_tracks_and_clamps_finished_at_to_stop_time() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine

        val stopRequested = machine.handle(CaptureEvent.StopRequested(2_000L))
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.StopTracks(setOf(AssetType.SCREENSHOT, AssetType.AUDIO))
            ),
            stopRequested.effects
        )
        machine = stopRequested.machine
        machine = accepted(machine.handle(CaptureEvent.TrackFailed(AssetType.SCREENSHOT, "SCREEN_ERROR", 1_950L)))
        val last = machine.handle(CaptureEvent.TrackFailed(AssetType.AUDIO, "MIC_ERROR", 1_900L))

        val finished = last.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.FAILED, finished.state)
        assertEquals("SCREEN_ERROR", finished.errorCode)
        // finishedAt nunca es anterior a StopRequested.
        assertEquals(2_000L, finished.finishedAt)
    }

    @Test
    fun note_mode_completes_without_assets_or_transcription() {
        val started = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.NOTE, 500L))
        val recording = started.machine.state as CaptureSessionState.Recording
        assertTrue(recording.tracks.isEmpty())

        val stopped = started.machine.handle(CaptureEvent.StopRequested(600L))

        assertNull(stopped.rejection)
        val finished = stopped.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.COMPLETED, finished.state)
        assertNull(finished.errorCode)
        assertFalse(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(recordId, CaptureState.COMPLETED, null, 600L, false)
            ),
            stopped.effects
        )
    }

    @Test
    fun interrupt_after_partial_capture_finishes_partial_without_deleting_anything() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_010L)))
        machine = accepted(machine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 1_020L)))
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.AUDIO, 1_030L)))

        val interrupted = machine.handle(CaptureEvent.Interrupt("PERMISSION_REVOKED", 3_000L))

        assertNull(interrupted.rejection)
        val finished = interrupted.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.PARTIAL, finished.state)
        assertEquals("PERMISSION_REVOKED", finished.errorCode)
        assertEquals(3_000L, finished.finishedAt)
        assertFalse(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(recordId, CaptureState.PARTIAL, "PERMISSION_REVOKED", 3_000L, false)
            ),
            interrupted.effects
        )
    }

    @Test
    fun interrupt_without_captured_assets_fails() {
        val machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT, 1_000L)).machine

        val interrupted = machine.handle(CaptureEvent.Interrupt("SERVICE_DESTROYED", 1_500L))

        val finished = interrupted.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.FAILED, finished.state)
        assertEquals("SERVICE_DESTROYED", finished.errorCode)
        assertFalse(finished.transcriptionQueued)
    }

    @Test
    fun interrupt_after_captured_audio_is_partial_and_queues_transcription() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.AUDIO, 1_010L)))
        machine = accepted(machine.handle(CaptureEvent.TrackCaptured(AssetType.AUDIO, 1_500L)))
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_020L)))

        val interrupted = machine.handle(CaptureEvent.Interrupt("SERVICE_DESTROYED", 1_800L))

        val finished = interrupted.machine.state as CaptureSessionState.Finished
        assertEquals(CaptureState.PARTIAL, finished.state)
        assertTrue(finished.transcriptionQueued)
        assertEquals(
            listOf<CaptureEffect>(
                CaptureEffect.PersistFinalState(recordId, CaptureState.PARTIAL, "SERVICE_DESTROYED", 1_800L, true)
            ),
            interrupted.effects
        )
    }

    @Test
    fun idle_machine_rejects_non_start_events_without_changing_state() {
        val idle = CaptureMachine.idle()
        val transition = idle.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 10L))

        assertEquals(CaptureRejectionCodes.NO_ACTIVE_SESSION, transition.rejection?.code)
        assertEquals(CaptureSessionState.Idle, transition.machine.state)
        assertTrue(transition.effects.isEmpty())
        assertFalse(transition.accepted)
    }

    @Test
    fun invalid_track_transitions_are_rejected_and_preserve_state() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT, 1_000L)).machine

        val duplicateStart = machine.handle(CaptureEvent.Start(recordId, CaptureMode.AUDIO, 1_001L))
        assertEquals(CaptureRejectionCodes.SESSION_ALREADY_STARTED, duplicateStart.rejection?.code)
        assertEquals(machine.state, duplicateStart.machine.state)

        val wrongTrack = machine.handle(CaptureEvent.TrackStarted(AssetType.AUDIO, 1_010L))
        assertEquals(CaptureRejectionCodes.TRACK_NOT_IN_PLAN, wrongTrack.rejection?.code)

        val capturedBeforeStart = machine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 1_010L))
        assertEquals(CaptureRejectionCodes.TRACK_NOT_ACTIVE, capturedBeforeStart.rejection?.code)

        val earlyStart = machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 999L))
        assertEquals(CaptureRejectionCodes.INVALID_TIMESTAMP, earlyStart.rejection?.code)

        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_010L)))

        val startedTwice = machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_015L))
        assertEquals(CaptureRejectionCodes.TRACK_ALREADY_STARTED, startedTwice.rejection?.code)

        val blankError = machine.handle(CaptureEvent.TrackFailed(AssetType.SCREENSHOT, "   ", 1_020L))
        assertEquals(CaptureRejectionCodes.INVALID_ERROR_CODE, blankError.rejection?.code)

        val earlyCapture = machine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 1_005L))
        assertEquals(CaptureRejectionCodes.INVALID_TIMESTAMP, earlyCapture.rejection?.code)

        machine = accepted(machine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 1_100L)))

        val failedAfterCapture = machine.handle(CaptureEvent.TrackFailed(AssetType.SCREENSHOT, "LATE", 1_200L))
        assertEquals(CaptureRejectionCodes.TRACK_ALREADY_FINISHED, failedAfterCapture.rejection?.code)

        val stopped = machine.handle(CaptureEvent.StopRequested(1_300L))
        assertNull(stopped.rejection)
        val finishedMachine = stopped.machine

        val afterFinished = finishedMachine.handle(CaptureEvent.TrackCaptured(AssetType.SCREENSHOT, 1_400L))
        assertEquals(CaptureRejectionCodes.SESSION_FINISHED, afterFinished.rejection?.code)
        assertEquals(finishedMachine.state, afterFinished.machine.state)

        val stopAgain = finishedMachine.handle(CaptureEvent.StopRequested(1_500L))
        assertEquals(CaptureRejectionCodes.SESSION_FINISHED, stopAgain.rejection?.code)

        val interruptAgain = finishedMachine.handle(CaptureEvent.Interrupt("LATE", 1_600L))
        assertEquals(CaptureRejectionCodes.SESSION_FINISHED, interruptAgain.rejection?.code)
    }

    @Test
    fun stopping_machine_rejects_new_starts_duplicate_stop_and_new_tracks() {
        var machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT_AUDIO, 1_000L)).machine
        machine = accepted(machine.handle(CaptureEvent.TrackStarted(AssetType.SCREENSHOT, 1_010L)))
        val stopping = machine.handle(CaptureEvent.StopRequested(1_100L)).machine
        assertTrue(stopping.state is CaptureSessionState.Stopping)

        val duplicateStop = stopping.handle(CaptureEvent.StopRequested(1_200L))
        assertEquals(CaptureRejectionCodes.ALREADY_STOPPING, duplicateStop.rejection?.code)

        val newTrack = stopping.handle(CaptureEvent.TrackStarted(AssetType.AUDIO, 1_300L))
        assertEquals(CaptureRejectionCodes.CAPTURE_STOPPING, newTrack.rejection?.code)

        val newStart = stopping.handle(CaptureEvent.Start(recordId, CaptureMode.AUDIO, 1_400L))
        assertEquals(CaptureRejectionCodes.SESSION_ALREADY_STARTED, newStart.rejection?.code)

        assertNotNull(stopping.state)
        assertEquals(stopping.state, duplicateStop.machine.state)
    }

    @Test
    fun invalid_start_and_interrupt_inputs_are_rejected() {
        val negativeStart = CaptureMachine.idle().handle(
            CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT, -1L)
        )
        assertEquals(CaptureRejectionCodes.INVALID_TIMESTAMP, negativeStart.rejection?.code)
        assertEquals(CaptureSessionState.Idle, negativeStart.machine.state)

        val machine = CaptureMachine.idle()
            .handle(CaptureEvent.Start(recordId, CaptureMode.SCREENSHOT, 1_000L)).machine
        val blankInterrupt = machine.handle(CaptureEvent.Interrupt("  ", 1_100L))
        assertEquals(CaptureRejectionCodes.INVALID_ERROR_CODE, blankInterrupt.rejection?.code)
        assertTrue(blankInterrupt.machine.state is CaptureSessionState.Recording)
    }

    private fun accepted(transition: CaptureTransition): CaptureMachine {
        assertNull(transition.rejection)
        assertTrue(transition.accepted)
        return transition.machine
    }
}
