package app.kaan.domain.narrator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NarrationTrackerTest {
    private fun narration(text: String) = Narration(text, text, NarrationSource.ON_DEVICE_MODEL)

    @Test
    fun aNewRequestStartsWorkingAndAnswersOnce() {
        val t = NarrationTracker()
        val token = assertNotNull(t.begin(key = 7))
        assertEquals(NarrationTracker.Slot.Working(7, token), t.slot)
        assertTrue(t.finish(token, narration("a")))
        assertEquals(NarrationTracker.Slot.Done(7, narration("a")), t.slot)
        assertFalse(t.finish(token, narration("b")), "a request answers once")
        assertEquals(NarrationTracker.Slot.Done(7, narration("a")), t.slot)
    }

    @Test
    fun theSameRecordIsNotAskedForAgainWhileWorkingOrAfterItIsDone() {
        val t = NarrationTracker()
        val token = assertNotNull(t.begin(7))
        assertNull(t.begin(7), "already working for this record")
        t.finish(token, narration("a"))
        assertNull(t.begin(7), "already answered for this record")
        assertNotNull(t.begin(8), "another record is a new request")
    }

    @Test
    fun aLateAnswerFromACancelledRequestNeverReachesTheNewRequestForTheSameRecord() {
        val t = NarrationTracker()
        val old = assertNotNull(t.begin(7))
        t.pause()
        assertEquals(NarrationTracker.Slot.Idle, t.slot)
        val fresh = assertNotNull(t.begin(7), "after the pause the same record is asked for again")
        assertNotEquals(old, fresh)
        assertFalse(t.finish(old, narration("late and stale")), "the old request's answer is dropped")
        assertEquals(NarrationTracker.Slot.Working(7, fresh), t.slot)
        assertTrue(t.finish(fresh, narration("fresh")))
        assertIs<NarrationTracker.Slot.Done>(t.slot)
    }

    @Test
    fun aTimedOutRequestIsFinishedOnceAndItsLaterAnswerIsDropped() {
        val t = NarrationTracker()
        val token = assertNotNull(t.begin(7))
        assertTrue(t.finish(token, Narration("fixed", "fixed", NarrationSource.TEMPLATE, "timeout")))
        assertFalse(t.finish(token, narration("too late")))
        assertEquals("timeout", (t.slot as NarrationTracker.Slot.Done).narration.fellBackBecause)
    }

    @Test
    fun pausingKeepsAnAnswerThatWasAlreadyShownAndResetClearsEverything() {
        val t = NarrationTracker()
        val token = assertNotNull(t.begin(7))
        t.finish(token, narration("a"))
        t.pause()
        assertIs<NarrationTracker.Slot.Done>(t.slot)
        t.reset()
        assertEquals(NarrationTracker.Slot.Idle, t.slot)
        assertNotNull(t.begin(7), "after a reset the record can be asked for again")
    }

    @Test
    fun tokensNeverRepeat() {
        val t = NarrationTracker()
        val tokens = (1..50).map { val k = assertNotNull(t.begin(it.toLong())); t.pause(); k }
        assertEquals(50, tokens.toSet().size)
    }
}
