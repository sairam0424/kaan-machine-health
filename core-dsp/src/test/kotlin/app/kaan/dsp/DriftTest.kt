package app.kaan.dsp

import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Behaviour tests on synthetic machines. They show the scoring logic does what it says; they are
 * not evidence about real machines. Field results come from the field-test report.
 */
class DriftTest {

    private val vib = VibrationPipeline.forNativeRate(420.0)
    private val aud = AudioPipeline.forSampleRate(48000.0)

    /** A healthy check: amplitude varies +-8% between checks, as placement does in practice. */
    private fun healthyVibration(seed: Long): SpectralProfile {
        val jitter = 1.0 + (Random(seed * 31 + 1).nextDouble() - 0.5) * 0.16
        val a = Synth.accel(seed = seed, a1x = jitter)
        return vib.process(a.t, a.x, a.y, a.z).profile
    }

    private fun baseline(): BaselineModel =
        BaselineModel.fromProfiles((1L..4L).map { healthyVibration(it) })

    @Test
    fun baselineNeedsAtLeastTwoChecks() {
        assertFailsWith<IllegalArgumentException> {
            BaselineModel.fromProfiles(listOf(healthyVibration(1)))
        }
    }

    @Test
    fun healthyRepeatsAreNotFlagged() {
        val model = baseline()
        for (seed in 100L..139L) {
            val r = model.score(healthyVibration(seed))
            assertEquals(DriftStatus.NORMAL, r.status, "seed $seed score ${r.score}")
        }
    }

    @Test
    fun largeUnbalanceIsFlaggedAtRunningSpeed() {
        val model = baseline()
        // 3x amplitude = +9.5 dB, clearly past the CHANGED line (z >= 4 at a 2 dB spread floor = 8 dB).
        // (2.5x is +7.96 dB, z = 3.98, which is correctly a WATCH, so it is not used here.)
        val a = Synth.accel(seed = 200, a1x = 3.0)
        val r = model.score(vib.process(a.t, a.x, a.y, a.z).profile)
        assertEquals(DriftStatus.CHANGED, r.status)
        val top = r.topChanges(1).single()
        assertTrue(24.0 >= top.lowHz && 24.0 < top.highHz, "top band ${top.lowHz}-${top.highHz}")
        assertTrue(top.deltaDb > 6.0)
    }

    @Test
    fun moderateUnbalanceIsAtLeastAWatch() {
        val model = baseline()
        val a = Synth.accel(seed = 201, a1x = 1.9)
        val r = model.score(vib.process(a.t, a.x, a.y, a.z).profile)
        assertNotEquals(DriftStatus.NORMAL, r.status, "score ${r.score}")
    }

    @Test
    fun smallChangeIsNotFlagged() {
        val model = baseline()
        val a = Synth.accel(seed = 202, a1x = 1.25) // about +2 dB
        val r = model.score(vib.process(a.t, a.x, a.y, a.z).profile)
        assertEquals(DriftStatus.NORMAL, r.status, "score ${r.score}")
    }

    @Test
    fun highFrequencyTonesAreAttributedToHighBands() {
        val model = baseline()
        val tones = listOf(95.0 to 0.15, 110.0 to 0.15, 128.0 to 0.15, 141.0 to 0.15)
        val a = Synth.accel(seed = 203, extraTones = tones)
        val r = model.score(vib.process(a.t, a.x, a.y, a.z).profile)
        assertNotEquals(DriftStatus.NORMAL, r.status)
        val top = r.topChanges(2)
        assertTrue(top.isNotEmpty())
        assertTrue(top.all { it.highHz > 80.0 && it.deltaDb > 0.0 }, "top: $top")
    }

    @Test
    fun uniformLevelShiftIsReportedAsOverallLevel() {
        val model = baseline()
        val a = Synth.accel(seed = 204, gain = 2.0) // every band about +6 dB
        val r = model.score(vib.process(a.t, a.x, a.y, a.z).profile)
        assertNotEquals(DriftStatus.NORMAL, r.status)
        assertEquals(DriftPattern.OVERALL_LEVEL, r.pattern)
        assertEquals(6.02, r.levelShiftDb, 0.6)
    }

    @Test
    fun audioBaselineFlagsWornSoundNotHealthyRepeats() {
        val base = BaselineModel.fromProfiles((1L..4L).map { aud.process(Synth.audio(it, hum = 1.0 + (it % 3) * 0.04)).profile })
        val healthy = base.score(aud.process(Synth.audio(50)).profile)
        assertEquals(DriftStatus.NORMAL, healthy.status)

        val worn = Synth.audio(51, highTones = listOf(3000.0 to 0.01, 4200.0 to 0.01, 5500.0 to 0.01))
        val r = base.score(aud.process(worn).profile)
        assertNotEquals(DriftStatus.NORMAL, r.status)
        assertTrue(r.topChanges(2).all { it.lowHz >= 1500.0 && it.deltaDb > 0.0 }, "top: ${r.topChanges(2)}")
    }

    @Test
    fun withSampleReturnsANewBaselineAndKeepsTheOriginal() {
        val model = baseline()
        val bigger = model.withSample(healthyVibration(9))
        assertEquals(4, model.sampleCount)
        assertEquals(5, bigger.sampleCount)
    }

    @Test
    fun scoringWithADifferentBandPlanIsRejected() {
        val model = baseline()
        val other = VibrationPipeline(200.0, BandPlan.logSpaced(3.0, 80.0, 12), 512)
        val a = Synth.accel(seed = 300, nativeHz = 210.0)
        val profile = other.process(a.t, a.x, a.y, a.z).profile
        assertFailsWith<IllegalArgumentException> { model.score(profile) }
    }
}
