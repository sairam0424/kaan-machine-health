package app.kaan.dsp

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArtefactsTest {

    private fun steady(n: Int, level: Double, jitter: Double, seed: Long): DoubleArray {
        val rnd = Random(seed)
        return DoubleArray(n) { level * (1.0 + jitter * rnd.nextGaussian()) }
    }

    @Test
    fun hampelFlagsAnIsolatedSpikeAndNothingElseInSteadyNoise() {
        val s = steady(60, 0.7, 0.03, 1)
        s[31] = 3.0
        val flags = Artefacts.hampelFlags(s)
        assertEquals(listOf(31), flags.indices.filter { flags[it] })
    }

    @Test
    fun hampelLeavesASlowRampAlone() {
        // A level that drifts steadily is a real change, not a spike: the local median follows it.
        val ramp = DoubleArray(60) { 0.5 + 0.01 * it }
        assertTrue(Artefacts.hampelFlags(ramp).none { it })
    }

    @Test
    fun hampelDoesNotFlagTinyWobbleOnAnAlmostFlatSeries() {
        // The median absolute deviation collapses to about zero here; a relative floor keeps a 1e-9 wobble from being a spike.
        val rnd = Random(2)
        val flat = DoubleArray(60) { 0.7 + 1e-9 * rnd.nextGaussian() }
        assertTrue(Artefacts.hampelFlags(flat).none { it })
    }

    @Test
    fun hampelFlagsADipAsWellAsASpike() {
        val s = steady(60, 0.7, 0.03, 3)
        s[20] = 0.05
        assertTrue(Artefacts.hampelFlags(s)[20])
    }

    @Test
    fun hampelNeedsAFewNeighboursSoAShortSeriesIsNeverFlagged() {
        assertTrue(Artefacts.hampelFlags(doubleArrayOf(0.7, 5.0)).none { it })
    }

    @Test
    fun flatRunFractionCountsOnlyRunsAtLeastAsLongAsAsked() {
        val x = DoubleArray(1000) { it * 0.001 + (it % 7) * 0.01 }
        for (i in 100 until 120) x[i] = 4.2 // a stuck run of 20
        for (i in 500 until 503) x[i] = 9.9 // a run of 3, too short to count
        assertEquals(20.0 / 1000.0, Artefacts.flatRunFraction(x, minRun = 8), 1e-12)
    }

    @Test
    fun flatRunFractionIsZeroForAnOrdinaryNoisySignal() {
        val rnd = Random(4)
        assertEquals(0.0, Artefacts.flatRunFraction(DoubleArray(5000) { rnd.nextGaussian() }, minRun = 8))
    }

    @Test
    fun excludedSamplesCoverExactlyTheFlaggedWindows() {
        val flags = booleanArrayOf(false, true, false, false)
        val mask = Artefacts.excludedSamples(flags, windowSamples = 10, size = 43)
        assertEquals(43, mask.size)
        assertContentEquals((0 until 43).map { it in 10 until 20 }.toBooleanArray(), mask)
        assertFalse(mask[42], "a trailing partial window has no flag and stays included")
    }
}
