package app.kaan.dsp

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DspCoreTest {

    @Test
    fun fftMatchesNaiveDft() {
        val n = 64
        val rnd = Random(7)
        val xr = DoubleArray(n) { rnd.nextGaussian() }
        val xi = DoubleArray(n) { rnd.nextGaussian() }
        val re = xr.copyOf()
        val im = xi.copyOf()
        Fft(n).transform(re, im)
        for (k in 0 until n) {
            var sr = 0.0
            var si = 0.0
            for (t in 0 until n) {
                val ang = -2.0 * PI * k * t / n
                sr += xr[t] * cos(ang) - xi[t] * sin(ang)
                si += xr[t] * sin(ang) + xi[t] * cos(ang)
            }
            assertEquals(sr, re[k], 1e-9, "re[$k]")
            assertEquals(si, im[k], 1e-9, "im[$k]")
        }
    }

    @Test
    fun fftFindsSinePeakBin() {
        val n = 256
        val re = DoubleArray(n) { sin(2.0 * PI * 10 * it / n) }
        val im = DoubleArray(n)
        Fft(n).transform(re, im)
        val mag = DoubleArray(n / 2) { re[it] * re[it] + im[it] * im[it] }
        assertEquals(10, mag.indices.maxByOrNull { mag[it] })
    }

    @Test
    fun fftRejectsNonPowerOfTwo() {
        assertFailsWith<IllegalArgumentException> { Fft(100) }
    }

    @Test
    fun resamplerRecoversSineFromJitteredTimestamps() {
        val rnd = Random(3)
        val n = 4200
        val t = DoubleArray(n) { (it + (rnd.nextDouble() - 0.5) * 0.2) / 420.0 }
        val v = DoubleArray(n) { sin(2.0 * PI * 10.0 * t[it]) }
        val u = Resampler.toUniform(t, v, 400.0)
        var worst = 0.0
        for (i in 10 until u.size - 10) {
            val expected = sin(2.0 * PI * 10.0 * (t[0] + i / 400.0))
            worst = maxOf(worst, abs(u[i] - expected))
        }
        assertTrue(worst < 0.01, "worst interpolation error $worst")
        assertEquals(420.0, Resampler.medianRateHz(t), 5.0)
    }

    @Test
    fun resamplerDropsNonAdvancingTimestamps() {
        val t = doubleArrayOf(0.0, 0.1, 0.1, 0.2, 0.3)
        val v = doubleArrayOf(0.0, 1.0, 5.0, 2.0, 3.0)
        val u = Resampler.toUniform(t, v, 10.0)
        assertEquals(4, u.size)
        assertEquals(1.0, u[1], 1e-12)
    }

    @Test
    fun highPassRemovesSlowDriftAndKeepsMachineFrequency() {
        val fs = 400.0
        val n = (20 * fs).toInt()
        val x = DoubleArray(n) { sin(2.0 * PI * 1.0 * it / fs) + sin(2.0 * PI * 50.0 * it / fs) }
        val y = Filters.highPassZeroPhase(x, fs, 5.0)
        val core = y.copyOfRange(400, n - 400)
        // The 50 Hz component alone has RMS 1/sqrt(2); the 1 Hz component should be gone.
        assertEquals(1.0 / Math.sqrt(2.0), SignalStats.rms(core), 0.02)
    }

    @Test
    fun welchConservesPowerOfASine() {
        val fs = 1000.0
        val x = DoubleArray((10 * fs).toInt()) { 2.0 * sin(2.0 * PI * 50.0 * it / fs) }
        val s = Welch.psd(x, fs, 1024)
        val total = s.psd.sum() * s.binWidthHz
        assertEquals(2.0, total, 2.0 * 0.03) // amplitude 2 -> power A^2/2 = 2
    }

    @Test
    fun welchConservesPowerOfWhiteNoise() {
        val rnd = Random(11)
        val x = DoubleArray(200_000) { rnd.nextGaussian() }
        val s = Welch.psd(x, 1000.0, 1024)
        assertEquals(1.0, s.psd.sum() * s.binWidthHz, 0.05)
    }

    @Test
    fun welchRejectsTooShortSignal() {
        assertFailsWith<IllegalArgumentException> { Welch.psd(DoubleArray(32), 1000.0, 1024) }
    }

    @Test
    fun bandPlanRejectsBadEdges() {
        assertFailsWith<IllegalArgumentException> { BandPlan(doubleArrayOf(10.0, 10.0, 20.0)) }
        assertFailsWith<IllegalArgumentException> { BandPlan(doubleArrayOf(0.0, 10.0)) }
    }

    @Test
    fun bandPowersFailWhenABandHasNoBins() {
        val s = Welch.psd(DoubleArray(4096) { sin(it * 0.3) }, 1000.0, 1024)
        val plan = BandPlan(doubleArrayOf(0.1, 0.2, 100.0))
        assertFailsWith<IllegalStateException> { s.bandPowers(plan) }
    }

    @Test
    fun sineLandsInItsBandAndDoublingAddsSixDb() {
        val fs = 400.0
        val plan = BandPlan.logSpaced(3.0, 160.0, 12)
        fun profileFor(amp: Double): SpectralProfile {
            val x = DoubleArray((30 * fs).toInt()) { amp * sin(2.0 * PI * 24.0 * it / fs) }
            return SpectralProfile.from(Welch.psd(x, fs, 1024), plan)
        }
        val a = profileFor(1.0)
        val b = profileFor(2.0)
        val band = (0 until plan.count).first { 24.0 >= plan.lowHz(it) && 24.0 < plan.highHz(it) }
        val peakBand = a.bandDb.indices.maxByOrNull { a.bandDb[it] }
        assertEquals(band, peakBand)
        assertEquals(20.0 * log10(2.0), b.bandDb[band] - a.bandDb[band], 0.2)
        assertEquals(24.0, a.peakHz, 0.5)
    }

    @Test
    fun vibrationPipelineFindsRunningSpeedAndPassesQuality() {
        val p = VibrationPipeline.forNativeRate(420.0)
        assertEquals(400.0, p.fs, 0.0)
        val a = Synth.accel(seed = 1)
        val r = p.process(a.t, a.x, a.y, a.z)
        assertEquals(24.0, r.profile.peakHz, 0.5)
        assertTrue(r.quality.ok, "quality issues: ${r.quality.issues}")
    }

    @Test
    fun vibrationProfileDoesNotDependOnPhoneOrientation() {
        val p = VibrationPipeline.forNativeRate(420.0)
        val a = Synth.accel(seed = 2)
        val r0 = p.process(a.t, a.x, a.y, a.z)
        val rot = Synth.rotated(a, 37.0)
        val r1 = p.process(rot.t, rot.x, rot.y, rot.z)
        for (i in r0.profile.bandDb.indices) {
            assertEquals(r0.profile.bandDb[i], r1.profile.bandDb[i], 0.3, "band $i")
        }
    }

    @Test
    fun vibrationPipelineRefusesSlowSensors() {
        assertFailsWith<IllegalArgumentException> { VibrationPipeline.forNativeRate(50.0) }
    }

    @Test
    fun qualityGateFlagsShortQuietUnsteadyAndClipped() {
        val p = VibrationPipeline.forNativeRate(420.0)

        val short = Synth.accel(seed = 3, seconds = 4.0)
        assertTrue(QualityIssue.TOO_SHORT in p.process(short.t, short.x, short.y, short.z).quality.issues)

        val quiet = Synth.accel(seed = 4, a1x = 0.0, noise = 1e-5)
        assertTrue(QualityIssue.TOO_QUIET in p.process(quiet.t, quiet.x, quiet.y, quiet.z).quality.issues)

        // Machine starts halfway through the recording: RMS differs strongly between windows.
        val a = Synth.accel(seed = 5)
        val half = a.t.size / 2
        val gated = Synth.Accel(
            a.t,
            DoubleArray(a.x.size) { if (it < half) 0.0 else a.x[it] },
            DoubleArray(a.y.size) { if (it < half) 0.0 else a.y[it] },
            DoubleArray(a.z.size) { if (it < half) 9.81 else a.z[it] },
        )
        assertTrue(QualityIssue.UNSTEADY in p.process(gated.t, gated.x, gated.y, gated.z).quality.issues)

        val audio = AudioPipeline.forSampleRate(48000.0)
        val clipped = DoubleArray(48000 * 10) { if ((it / 100) % 2 == 0) 1.0 else -1.0 }
        assertTrue(QualityIssue.CLIPPING in audio.process(clipped).quality.issues)
    }

    @Test
    fun audioPipelineFindsHumAndPassesQuality() {
        val p = AudioPipeline.forSampleRate(48000.0)
        val r = p.process(Synth.audio(seed = 1))
        assertEquals(100.0, r.profile.peakHz, 6.0)
        assertTrue(r.quality.ok, "quality issues: ${r.quality.issues}")
        assertFalse(r.profile.bandDb.any { it.isNaN() })
    }
}
