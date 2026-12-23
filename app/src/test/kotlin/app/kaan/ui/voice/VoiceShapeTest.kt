package app.kaan.ui.voice

import app.kaan.domain.Channel
import app.kaan.domain.ChangeNote
import app.kaan.dsp.DriftThresholds
import app.kaan.domain.CheckStatus
import app.kaan.domain.SampleMachine
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The voice print draws only what the app stored: these tests pin what is real in it and what stays at "usual". */
class VoiceShapeTest {
    private val now = 1_800_000_000_000L
    private val machine = SampleMachine.create(now)

    @Test
    fun aMachineWithNoNormalYetHasNoPicture() {
        assertNull(VoiceShapes.of(machine.withoutBaseline(), machine.checks.last()))
        assertNull(VoiceShapes.checks(machine.withoutBaseline()))
    }

    @Test
    fun theUsualRangeIsTheAverageAndSpreadOfTheMachinesOwnNormalChecks() {
        val shape = assertNotNull(VoiceShapes.of(machine, null))
        val vibration = shape.segments.first { it.channel == Channel.VIBRATION }
        val baseline = assertNotNull(machine.vibration)
        assertEquals(baseline.edgesHz.size - 1, vibration.size, "one point per band")
        for (b in 0 until vibration.size) {
            val values = baseline.vectors.map { it[b] }
            val mean = values.average()
            assertEquals(mean, vibration.usual[b], 1e-9)
            val spread = sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
            assertEquals(maxOf(spread, VoiceShape.MIN_HALF_DB), vibration.half[b], 1e-9, "never thinner than the scorer's own floor")
        }
        assertNull(vibration.latest, "with no check there is no latest line")
    }

    @Test
    fun theLatestLineIsTheUsualShapeWithOnlyTheRecordedChangesAdded() {
        val check = machine.checks.last()
        assertEquals(CheckStatus.CHANGED, check.status, "the example's last day is clearly different")
        assertTrue(check.notes.isNotEmpty())
        val shape = assertNotNull(VoiceShapes.of(machine, check))
        var changedBands = 0
        for (segment in shape.segments) {
            val baseline = if (segment.channel == Channel.VIBRATION) machine.vibration!! else machine.sound!!
            val latest = assertNotNull(segment.latest)
            for (b in 0 until segment.size) {
                val centre = sqrt(baseline.edgesHz[b] * baseline.edgesHz[b + 1])
                val note = check.notes.firstOrNull { it.channel == segment.channel && centre >= it.lowHz && centre < it.highHz }
                val expected = segment.usual[b] + (note?.deltaDb ?: 0.0)
                assertEquals(expected, latest[b], 1e-9)
                if (note != null) changedBands++
            }
        }
        assertTrue(changedBands >= 1, "at least one band carries a recorded change")
    }

    @Test
    fun aNormalCheckSitsOnTheUsualShape() {
        val normal = machine.checks.first { it.status == CheckStatus.NORMAL }
        assertTrue(normal.notes.isEmpty(), "a normal check records no changed band")
        val shape = assertNotNull(VoiceShapes.of(machine, normal))
        for (s in shape.segments) for (b in 0 until s.size) assertEquals(s.usual[b], assertNotNull(s.latest)[b], 1e-9)
    }

    @Test
    fun everyLevelIsOnTheScaleAndTheBandIsNeverThinnerThanItsMinimum() {
        val shape = assertNotNull(VoiceShapes.of(machine, machine.checks.last()))
        assertTrue(shape.rangeDb >= VoiceShape.MIN_RANGE_DB)
        // The tallest thing drawn can pass 1 (the band's minimum thickness sits on top of the usual level), so the drawing
        // divides by it: that is what keeps every picture inside its frame. It only has to be a usable, positive divisor.
        assertTrue(shape.peakLevel > 0.0)
        for (s in shape.segments) for (b in 0 until s.size) {
            assertTrue(shape.level(s.usual[b]) in 0.0..1.0)
            assertTrue(shape.halfLevel(s.half[b]) >= VoiceShape.MIN_HALF_LEVEL - 1e-12)
        }
    }

    @Test
    fun theDrawnFloorOfTheBandIsTheScorersOwnFloorNotACopy() {
        assertEquals(DriftThresholds().priorSigmaDb, VoiceShape.MIN_HALF_DB, 0.0)
    }

    @Test
    fun aWeakerThanUsualChangeLowersTheLineBelowTheUsualShape() {
        val vibration = assertNotNull(machine.vibration)
        val low = vibration.edgesHz[3]
        val high = vibration.edgesHz[4]
        val weaker = machine.checks.last().copy(notes = listOf(ChangeNote(Channel.VIBRATION, low, high, -8.0)))
        val shape = assertNotNull(VoiceShapes.of(machine, weaker))
        val segment = shape.segments.first { it.channel == Channel.VIBRATION }
        assertEquals(segment.usual[3] - 8.0, assertNotNull(segment.latest)[3], 1e-9)
        // The picture has to leave room for the drop: the floor sits at or under the lowest line.
        assertTrue(shape.level(segment.usual[3] - 8.0) >= 0.0)
        assertTrue(shape.floorDb <= segment.usual[3] - 8.0)
    }

    @Test
    fun theLearningRidgesAreTheRecordedChecksInOrder() {
        val ridges = assertNotNull(VoiceShapes.checks(machine))
        assertEquals(machine.vibration!!.vectors.size, ridges.size)
        for ((k, ridge) in ridges.withIndex()) {
            assertEquals(machine.vibration!!.vectors[k].size, ridge.vibration.size)
            assertEquals(machine.sound!!.vectors[k].size, ridge.sound.size)
            assertTrue(abs(ridge.vibration[0] - machine.vibration!!.vectors[k][0]) < 1e-12)
        }
    }

    /** A machine whose two sensors sit far apart makes a tall picture; the band's drawn minimum must not grow with it. */
    @Test
    fun theDrawnMinimumNeverHidesAChangeBigEnoughToBeFlagged() {
        val usual = DoubleArray(8) { -40.0 - 7.0 * it }
        val half = DoubleArray(8) { VoiceShape.MIN_HALF_DB }
        val tall = VoiceShape(listOf(VoiceSegment(Channel.VIBRATION, usual, half, null)))
        assertTrue(tall.rangeDb > 45.0, "the fixture must be a tall picture")
        val drawnDb = tall.halfLevel(half[0], tall.drawnMinHalf(0.1)) * tall.rangeDb
        // Kaan first reports a change at about 4 dB in every band, so the usual band must be drawn thinner than that.
        assertTrue(drawnDb < 4.0, "the band is drawn +/- $drawnDb dB thick")
    }

    @Test
    fun aShortPictureKeepsTheThickerMinimumItAskedFor() {
        val flat = DoubleArray(8) { -60.0 }
        val half = DoubleArray(8) { VoiceShape.MIN_HALF_DB }
        val short = VoiceShape(listOf(VoiceSegment(Channel.VIBRATION, flat, half, null)))
        assertEquals(0.1, short.drawnMinHalf(0.1), 1e-12)
    }
}
