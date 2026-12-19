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
    fun hampelFlagsALongDisturbanceInTheMiddleThatASevenWindowReferenceCouldNotSee() {
        // Eight windows in a row (4 s of vibration, 2 s of sound) carry a voice or a re-grip.
        val s = steady(80, 0.7, 0.03, 5)
        for (i in 40 until 48) s[i] = 2.2
        val flags = Artefacts.hampelFlags(s)
        assertEquals((40 until 48).toList(), flags.indices.filter { flags[it] })
    }

    @Test
    fun hampelFlagsADisturbanceRightAtTheStartAndRightAtTheEnd() {
        val s = steady(60, 0.7, 0.03, 6)
        for (i in 0 until 3) s[i] = 2.2
        for (i in 57 until 60) s[i] = 2.2
        val flags = Artefacts.hampelFlags(s)
        assertEquals(listOf(0, 1, 2, 57, 58, 59), flags.indices.filter { flags[it] })
    }

    @Test
    fun hampelFlagsALongDisturbanceAtTheVeryStartAndAtTheVeryEnd() {
        // Eight windows in a row at an end used to become their own median, because the mirrored neighbourhood counted the
        // first windows twice. The documented reach (up to ten windows in a row) must hold at the ends as well.
        val s = steady(80, 0.7, 0.03, 7)
        for (i in 0 until 8) s[i] = 2.2
        for (i in 72 until 80) s[i] = 2.2
        val flags = Artefacts.hampelFlags(s)
        assertEquals((0 until 8).toList() + (72 until 80).toList(), flags.indices.filter { flags[it] })
    }

    @Test
    fun hampelFlagsATenWindowDisturbanceAtTheStartButNotAnElevenWindowOne() {
        val ten = steady(80, 0.7, 0.03, 8).also { s -> for (i in 0 until 10) s[i] = 2.2 }
        assertEquals((0 until 10).toList(), Artefacts.hampelFlags(ten).let { f -> f.indices.filter { f[it] } })
        val eleven = steady(80, 0.7, 0.03, 8).also { s -> for (i in 0 until 11) s[i] = 2.2 }
        assertTrue(Artefacts.hampelFlags(eleven).none { it })
    }

    @Test
    fun hampelUsesAllValuesOfASeriesShorterThanItsNeighbourhood() {
        val s = steady(12, 0.7, 0.01, 9).also { it[0] = 3.0 }
        val flags = Artefacts.hampelFlags(s)
        assertEquals(listOf(0), flags.indices.filter { flags[it] })
    }

    @Test
    fun hampelLimitComesFromTheSpreadWhenTheSeriesIsNaturallyNoisy() {
        // Levels alternate 0.5 / 1.5, so the spread is wide (robust sigma about 1.5 around a median of 1.5).
        // A value of 3.0 would pass a plain "half the median" rule but is ordinary here; only a far larger one is a knock.
        val within = DoubleArray(60) { if (it % 2 == 0) 0.5 else 1.5 }.also { it[30] = 3.0 }
        val beyond = DoubleArray(60) { if (it % 2 == 0) 0.5 else 1.5 }.also { it[30] = 7.0 }
        assertFalse(Artefacts.hampelFlags(within)[30], "a spread this wide makes 3.0 ordinary")
        assertTrue(Artefacts.hampelFlags(beyond)[30])
    }

    @Test
    fun aGentlePulsingOfTheLevelIsNotADisturbance() {
        // A machine whose level swings 30% about once a second: its half-second windows differ, but none is a knock.
        val pulsing = DoubleArray(58) { 0.7 * (1.0 + 0.3 * kotlin.math.sin(2.0 * Math.PI * 1.0 * 0.5 * it + 0.4)) }
        assertTrue(Artefacts.hampelFlags(pulsing).none { it }, "flagged: ${Artefacts.hampelFlags(pulsing).withIndex().filter { it.value }.map { it.index }}")
    }

    @Test
    fun jointFlatRunNeedsEveryAxisToRepeatAtOnce() {
        val n = 2000
        val rnd = Random(8)
        fun noisy() = DoubleArray(n) { rnd.nextGaussian() }
        val x = noisy(); val y = noisy(); val z = noisy()
        for (i in 500 until 600) { x[i] = x[500]; y[i] = y[500]; z[i] = z[500] } // all three frozen for 100 samples
        for (i in 1200 until 1400) x[i] = x[1200] // only x frozen
        assertEquals(100.0 / n, Artefacts.jointFlatRunFraction(8, x, y, z), 1e-12)
    }

    @Test
    fun aCoarselyQuantisedQuietSensorIsNotFlaggedAsFrozen() {
        // A 10-bit-class accelerometer: one step is 0.038 m/s2 and the noise is about 0.6 of a step, slightly smoothed.
        val lsb = 0.038
        val rnd = Random(21)
        fun axis(): DoubleArray {
            var prev = 0.0
            return DoubleArray(12_600) {
                prev = 0.7 * prev + 0.714 * 0.6 * lsb * rnd.nextGaussian()
                Math.round(prev / lsb) * lsb
            }
        }
        val x = axis(); val y = axis(); val z = axis()
        // Each axis alone repeats a reading 8 times in a row on a large share of samples; all three together almost never.
        val perAxis = Artefacts.flatRunFraction(x, 8)
        val joint = Artefacts.jointFlatRunFraction(8, x, y, z)
        assertTrue(perAxis > 0.05, "the premise of this test: a single axis looks frozen $perAxis")
        assertTrue(joint < 0.005, "all three axes together must not: $joint")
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
