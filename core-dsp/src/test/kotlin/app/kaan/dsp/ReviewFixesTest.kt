package app.kaan.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Regression tests for the problems an independent review found in the first version.
 * Synthetic signals only: they pin the behaviour, they are not field evidence.
 */
class ReviewFixesTest {

    private val vib = VibrationPipeline.forNativeRate(420.0)

    // ---- band edges ------------------------------------------------------------------------

    @Test
    fun toneMovingAcrossABandEdgeChangesBandsSmoothly() {
        val fs = 400.0
        val plan = BandPlan.logSpaced(3.0, 160.0, 12)
        fun bands(f: Double): DoubleArray {
            val x = DoubleArray((30 * fs).toInt()) { sin(2.0 * PI * f * it / fs) }
            return SpectralProfile.from(Welch.psd(x, fs, 1024), plan).bandDb
        }
        // The edge between bands 5 and 6 sits at about 21.9 Hz. A 1.8% speed change must not swing a band.
        var f = 21.0
        while (f < 22.8) {
            val a = bands(f)
            val b = bands(f + 0.4)
            val peak = a.max()
            for (i in a.indices) {
                if (a[i] > peak - 25.0 && b[i] > peak - 25.0) {
                    assertTrue(abs(a[i] - b[i]) < 3.0, "band $i moved ${abs(a[i] - b[i])} dB between $f and ${f + 0.4} Hz")
                }
            }
            f += 0.2
        }
    }

    @Test
    fun bandPowerIsConservedAcrossTheWholePlan() {
        val fs = 400.0
        val x = DoubleArray((30 * fs).toInt()) { sin(2.0 * PI * 37.0 * it / fs) + 0.5 * sin(2.0 * PI * 91.0 * it / fs) }
        val spectrum = Welch.psd(x, fs, 1024)
        val plan = BandPlan.logSpaced(3.0, 160.0, 12)
        val inPlan = spectrum.psd.indices.filter { spectrum.freqHz[it] >= 3.0 && spectrum.freqHz[it] < 160.0 }
            .sumOf { spectrum.psd[it] * spectrum.binWidthHz }
        assertEquals(inPlan, spectrum.bandPowers(plan).sum(), inPlan * 1e-9)
    }

    // ---- invalid input fails closed --------------------------------------------------------

    @Test
    fun nonFiniteInputIsRejected() {
        val a = Synth.accel(seed = 1)
        val bad = a.x.copyOf().also { it[100] = Double.NaN }
        val e = assertFailsWith<InvalidRecordingException> { vib.process(a.t, bad, a.y, a.z) }
        assertEquals(InvalidReason.NON_FINITE, e.reason)

        val audio = Synth.audio(seed = 1).also { it[500] = Double.POSITIVE_INFINITY }
        val e2 = assertFailsWith<InvalidRecordingException> { AudioPipeline.forSampleRate(48000.0).process(audio) }
        assertEquals(InvalidReason.NON_FINITE, e2.reason)
    }

    @Test
    fun profileWithNonFiniteValuesCannotBeBuilt() {
        val plan = BandPlan.logSpaced(3.0, 160.0, 12)
        assertFailsWith<IllegalArgumentException> {
            SpectralProfile(plan, DoubleArray(12) { if (it == 3) Double.NaN else 0.0 }, 1.0, 24.0)
        }
    }

    @Test
    fun veryShortRecordingsGetATypedError() {
        val short = Synth.accel(seed = 2, seconds = 1.0)
        assertEquals(
            InvalidReason.TOO_SHORT,
            assertFailsWith<InvalidRecordingException> { vib.process(short.t, short.x, short.y, short.z) }.reason,
        )
        val audio = DoubleArray(48000) { sin(it * 0.01) }
        assertEquals(
            InvalidReason.TOO_SHORT,
            assertFailsWith<InvalidRecordingException> { AudioPipeline.forSampleRate(48000.0).process(audio) }.reason,
        )
    }

    @Test
    fun aGapInTimestampsIsRejected() {
        val a = Synth.accel(seed = 3)
        val t = a.t.copyOf()
        for (i in t.size / 2 until t.size) t[i] += 40.0 // the sensor stalled for 40 s
        assertEquals(
            InvalidReason.BAD_TIMESTAMPS,
            assertFailsWith<InvalidRecordingException> { vib.process(t, a.x, a.y, a.z) }.reason,
        )
    }

    // ---- analysis settings are stable ------------------------------------------------------

    @Test
    fun measuredRateWobbleNeverChangesThePlan() {
        for ((low, high) in listOf(199.6 to 200.4, 399.6 to 400.4, 380.5 to 450.0, 190.5 to 260.0)) {
            val a = VibrationPipeline.forNativeRate(low)
            val b = VibrationPipeline.forNativeRate(high)
            assertEquals(a.analysisKey, b.analysisKey, "$low vs $high")
            assertTrue(a.plan.sameAs(b.plan), "$low vs $high")
        }
        assertEquals(400.0, VibrationPipeline.canonicalFs(420.0))
        assertEquals(200.0, VibrationPipeline.canonicalFs(199.6))
        assertEquals(100.0, VibrationPipeline.canonicalFs(110.0))
    }

    @Test
    fun profilesWithDifferentAnalysisSettingsAreNotComparable() {
        val plan = BandPlan.logSpaced(3.0, 160.0, 12)
        fun p(key: String) = SpectralProfile(plan, DoubleArray(12), 1.0, 24.0, key)
        val model = BaselineModel.fromProfiles(listOf(p("a"), p("a"), p("a")))
        assertFailsWith<IllegalArgumentException> { model.score(p("b")) }
        assertFailsWith<IllegalArgumentException> { BaselineModel.fromProfiles(listOf(p("a"), p("b"))) }
    }

    // ---- anti-aliasing ---------------------------------------------------------------------

    @Test
    fun highNativeRateDoesNotFoldFastVibrationIntoTheBands() {
        val pipeline = VibrationPipeline.forNativeRate(1000.0)
        assertEquals(400.0, pipeline.fs)
        // A 300 Hz tone sampled at 1000 Hz would fold to 100 Hz after decimation to 400 Hz.
        val withTone = Synth.accel(seed = 4, nativeHz = 1000.0, f1x = 300.0, a1x = 1.0)
        val without = Synth.accel(seed = 4, nativeHz = 1000.0, f1x = 300.0, a1x = 0.0)
        val a = pipeline.process(withTone.t, withTone.x, withTone.y, withTone.z).profile
        val b = pipeline.process(without.t, without.x, without.y, without.z).profile
        val band = (0 until a.plan.count).first { 100.0 >= a.plan.lowHz(it) && 100.0 < a.plan.highHz(it) }
        assertTrue(a.bandDb[band] - b.bandDb[band] < 4.0, "aliased energy raised the band by ${a.bandDb[band] - b.bandDb[band]} dB")
    }

    // ---- statistics and decisions ----------------------------------------------------------

    private val plan = BandPlan.logSpaced(3.0, 160.0, 12)

    private fun profile(deltas: (Int) -> Double, jitter: Double = 0.0, key: String = "t") =
        SpectralProfile(plan, DoubleArray(12) { -40.0 + deltas(it) + jitter * (if (it % 2 == 0) 1 else -1) }, 1.0, 24.0, key)

    private fun baselineOf(n: Int): BaselineModel =
        BaselineModel.fromProfiles((0 until n).map { profile({ 0.0 }, jitter = 0.2 * (it - 1)) })

    @Test
    fun baselineBuiltFromPoorChecksIsRejected() {
        val a = Synth.accel(seed = 5)
        val good = vib.process(a.t, a.x, a.y, a.z)
        val bad = ChannelResult(good.profile, Quality(listOf(QualityIssue.UNSTEADY)), 30.0)
        assertFailsWith<IllegalArgumentException> { BaselineModel.fromChecks(listOf(good, good, bad)) }
        assertEquals(3, BaselineModel.fromChecks(listOf(good, good, good)).sampleCount)
    }

    @Test
    fun twoChecksNeverRaiseChanged() {
        val r = baselineOf(2).score(profile({ if (it == 5) 14.0 else 0.0 }))
        assertEquals(DriftStatus.WATCH, r.status)
        assertEquals(DriftStatus.CHANGED, baselineOf(3).score(profile({ if (it == 5) 14.0 else 0.0 })).status)
    }

    @Test
    fun aFlatChangeIsOverallLevelAndAShapedChangeIsNot() {
        val model = baselineOf(3)
        val flat = model.score(profile({ 8.0 }))
        assertNotEquals(DriftStatus.NORMAL, flat.status)
        assertEquals(DriftPattern.OVERALL_LEVEL, flat.pattern)

        // One band up 12 dB on top of a 2 dB common shift: this is a shape, not placement.
        val single = model.score(profile({ if (it == 5) 12.0 else 2.0 }))
        assertEquals(DriftStatus.CHANGED, single.status)
        assertEquals(DriftPattern.SPECTRAL_SHAPE, single.pattern)

        // The upper half of the spectrum up 6 dB while the lower half is unchanged.
        val half = model.score(profile({ if (it >= 6) 6.0 else 0.0 }))
        assertNotEquals(DriftStatus.NORMAL, half.status)
        assertEquals(DriftPattern.SPECTRAL_SHAPE, half.pattern)
    }

    @Test
    fun aMachineThatIsOffIsReportedAsSignalLost() {
        val model = baselineOf(3)
        assertTrue(model.score(profile({ -25.0 })).signalLost)
        assertFalse(model.score(profile({ -5.0 })).signalLost)
        assertFalse(model.score(profile({ 0.0 })).signalLost)
    }

    @Test
    fun scoreRisesWithSeverityAndReachesOneAtChanged() {
        val model = baselineOf(4)
        val normal = model.score(profile({ 0.0 }))
        val watch = model.score(profile({ if (it == 5) 6.0 else 0.0 }))
        val changed = model.score(profile({ if (it == 5) 12.0 else 0.0 }))
        assertEquals(DriftStatus.NORMAL, normal.status)
        assertEquals(DriftStatus.WATCH, watch.status)
        assertEquals(DriftStatus.CHANGED, changed.status)
        assertTrue(normal.score < watch.score && watch.score < changed.score)
        assertTrue(changed.score >= 1.0, "changed score ${changed.score}")
        assertTrue(watch.score < 1.0, "watch score ${watch.score}")
    }
}
