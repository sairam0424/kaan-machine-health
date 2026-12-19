package app.kaan.domain

import app.kaan.dsp.Synth
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConfirmationTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour
    private val now = 10 * day

    private fun record(status: CheckStatus, at: Long) = CheckRecord(at, status, 1.0)

    // ---- the rule on its own ----

    @Test
    fun checksThatAreNotChangedPassThroughUntouched() {
        for (raw in listOf(CheckStatus.NORMAL, CheckStatus.WATCH, CheckStatus.SIGNAL_LOST)) {
            val r = Confirmation.apply(raw, previous = null, nowEpochMs = now)
            assertEquals(raw, r.status)
            assertFalse(r.awaitingConfirmation)
        }
    }

    @Test
    fun aFirstChangedCheckIsShownAsWatchAndAwaitsARepeat() {
        val r = Confirmation.apply(CheckStatus.CHANGED, previous = null, nowEpochMs = now)
        assertEquals(CheckStatus.WATCH, r.status)
        assertTrue(r.awaitingConfirmation)
    }

    @Test
    fun aChangedCheckAfterANormalOneStillAwaitsARepeat() {
        val r = Confirmation.apply(CheckStatus.CHANGED, record(CheckStatus.NORMAL, now - hour), now)
        assertEquals(CheckStatus.WATCH, r.status)
        assertTrue(r.awaitingConfirmation)
    }

    @Test
    fun aChangedCheckAfterAWatchOrChangedOneIsConfirmed() {
        for (earlier in listOf(CheckStatus.WATCH, CheckStatus.CHANGED)) {
            val r = Confirmation.apply(CheckStatus.CHANGED, record(earlier, now - hour), now)
            assertEquals(CheckStatus.CHANGED, r.status, "after $earlier")
            assertFalse(r.awaitingConfirmation)
        }
    }

    @Test
    fun anOldFlaggedCheckDoesNotConfirm() {
        val r = Confirmation.apply(CheckStatus.CHANGED, record(CheckStatus.WATCH, now - Confirmation.WINDOW_MS - 1), now)
        assertEquals(CheckStatus.WATCH, r.status)
        assertTrue(r.awaitingConfirmation)
    }

    @Test
    fun aFlaggedCheckJustInsideTheWindowConfirms() {
        val r = Confirmation.apply(CheckStatus.CHANGED, record(CheckStatus.WATCH, now - Confirmation.WINDOW_MS), now)
        assertEquals(CheckStatus.CHANGED, r.status)
    }

    @Test
    fun aLostSignalOrAClockThatWentBackwardsDoesNotConfirm() {
        assertEquals(CheckStatus.WATCH, Confirmation.apply(CheckStatus.CHANGED, record(CheckStatus.SIGNAL_LOST, now - hour), now).status)
        assertEquals(CheckStatus.WATCH, Confirmation.apply(CheckStatus.CHANGED, record(CheckStatus.WATCH, now + hour), now).status)
    }

    // ---- through the engine ----

    private fun recording(seed: Long, a1x: Double = 1.0): RecordingInput {
        val a = Synth.accel(seed = seed, a1x = a1x)
        return RecordingInput(a.t, a.x, a.y, a.z, Synth.audio(seed = seed), 48000.0)
    }

    private fun withBaseline(): Machine {
        var m = Machine(id = "m1", name = "Test fan", kind = MachineKind.FAN, createdAtEpochMs = 1_000L)
        for (seed in 1L..3L) m = (CheckEngine.run(m, recording(seed, a1x = 1.0 + 0.03 * seed), 10_000L + seed) as CheckOutcome.BaselineAdded).machine
        return m
    }

    @Test
    fun aStrongChangeIsFirstShownAsWatchAndConfirmedByTheNextCheck() {
        val first = assertIs<CheckOutcome.Scored>(CheckEngine.run(withBaseline(), recording(90, a1x = 3.5), now))
        assertEquals(CheckStatus.WATCH, first.record.status)
        assertTrue(first.record.awaitingConfirmation)
        assertTrue(first.record.score >= 1.0, "the score still shows how far it is: ${first.record.score}")

        val second = assertIs<CheckOutcome.Scored>(CheckEngine.run(first.machine, recording(91, a1x = 3.5), now + hour))
        assertEquals(CheckStatus.CHANGED, second.record.status)
        assertFalse(second.record.awaitingConfirmation)
    }

    @Test
    fun calibrationToolsCanAskForTheSingleCheckStatus() {
        val out = assertIs<CheckOutcome.Scored>(CheckEngine.run(withBaseline(), recording(90, a1x = 3.5), now, confirm = false))
        assertEquals(CheckStatus.CHANGED, out.record.status)
        assertFalse(out.record.awaitingConfirmation)
    }

    @Test
    fun recordsSavedBeforeConfirmationExistedStillLoad() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(CheckRecord.serializer(), """{"atEpochMs":1,"status":"CHANGED","score":1.4}""")
        assertEquals(CheckStatus.CHANGED, old.status)
        assertFalse(old.awaitingConfirmation)
        val roundTrip = json.decodeFromString(CheckRecord.serializer(), json.encodeToString(CheckRecord.serializer(), old.copy(awaitingConfirmation = true)))
        assertTrue(roundTrip.awaitingConfirmation)
    }
}
