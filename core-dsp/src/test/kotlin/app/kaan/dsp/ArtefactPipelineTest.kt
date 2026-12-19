package app.kaan.dsp

import java.util.Random
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a knock, a shout or a stuck sensor does to a check, end to end through both pipelines. */
class ArtefactPipelineTest {
    private val nativeHz = 420.0

    private fun cleanAccel() = Synth.accel(seed = 7, seconds = 30.0, nativeHz = nativeHz)

    /** Adds an 8-sample knock (about 20 ms) of Gaussian amplitude [amplitude] on all three axes at each time. */
    private fun withKnocks(a: Synth.Accel, atSeconds: List<Double>, amplitude: Double): Synth.Accel {
        val rnd = Random(5)
        val x = a.x.copyOf()
        val y = a.y.copyOf()
        val z = a.z.copyOf()
        for (s in atSeconds) {
            val from = (s * nativeHz).toInt()
            for (i in from until from + 8) {
                x[i] += amplitude * rnd.nextGaussian()
                y[i] += amplitude * rnd.nextGaussian()
                z[i] += amplitude * rnd.nextGaussian()
            }
        }
        return Synth.Accel(a.t, x, y, z)
    }

    private fun vibration(a: Synth.Accel) = VibrationPipeline.forNativeRate(nativeHz).process(a.t, a.x, a.y, a.z)

    private fun maxBandErrorDb(a: ChannelResult, b: ChannelResult): Double =
        a.profile.bandDb.indices.maxOf { abs(a.profile.bandDb[it] - b.profile.bandDb[it]) }

    @Test
    fun aKnockDuringTheCheckDoesNotMoveTheVibrationProfile() {
        val clean = vibration(cleanAccel())
        val knocked = vibration(withKnocks(cleanAccel(), listOf(10.0), amplitude = 6.0))

        assertTrue(knocked.quality.ok, "a single knock must not make the check fail: ${knocked.quality.issues}")
        val error = maxBandErrorDb(clean, knocked)
        assertTrue(error < 3.0, "the knock moved a band by $error dB")
    }

    @Test
    fun aVibrationRecordingFullOfKnocksIsRefused() {
        val knocked = vibration(withKnocks(cleanAccel(), (2..19).map { 1.5 * it }, amplitude = 6.0))
        assertTrue(QualityIssue.DISTURBED in knocked.quality.issues, "issues were ${knocked.quality.issues}")
    }

    @Test
    fun aKnockEveryTwoSecondsLeavesNoCleanSegmentAndIsRefusedEvenThoughFewWindowsAreDisturbed() {
        // 14 of 58 half-second windows (24%) are disturbed, under the 30% limit, but every 2.56 s segment contains one.
        val knocked = vibration(withKnocks(cleanAccel(), (1..14).map { 2.0 * it }, amplitude = 6.0))
        assertTrue(QualityIssue.DISTURBED in knocked.quality.issues, "issues were ${knocked.quality.issues}")
    }

    @Test
    fun aShortStuckSensorStretchIsIgnoredButALongOneIsRefused() {
        fun frozen(a: Synth.Accel, from: Int, length: Int): Synth.Accel {
            val x = a.x.copyOf(); val y = a.y.copyOf(); val z = a.z.copyOf()
            for (i in from until from + length) { x[i] = x[from]; y[i] = y[from]; z[i] = z[from] }
            return Synth.Accel(a.t, x, y, z)
        }
        val short = vibration(frozen(cleanAccel(), from = 6000, length = 20))
        val long = vibration(frozen(cleanAccel(), from = 6000, length = 840))

        assertFalse(QualityIssue.DROPOUT in short.quality.issues, "20 stuck samples are only ${20.0 / 12600}")
        assertTrue(QualityIssue.DROPOUT in long.quality.issues, "issues were ${long.quality.issues}")
    }

    @Test
    fun aCoarselyQuantisedStillPhoneIsNotCalledFrozen() {
        // One step of this sensor is 0.038 m/s2 and its noise is about 0.6 of a step: single axes repeat readings a lot.
        val lsb = 0.038
        val rnd = Random(21)
        val n = 12_600
        fun axis(offset: Double): DoubleArray {
            var prev = 0.0
            return DoubleArray(n) {
                prev = 0.7 * prev + 0.714 * 0.6 * lsb * rnd.nextGaussian()
                offset + Math.round(prev / lsb) * lsb
            }
        }
        val idle = Synth.Accel(DoubleArray(n) { it / nativeHz }, axis(0.0), axis(0.0), axis(9.81))
        val result = vibration(idle)
        assertFalse(QualityIssue.DROPOUT in result.quality.issues, "a still phone must read as no signal, not as a broken sensor: ${result.quality.issues}")
    }

    @Test
    fun oneFrozenAxisIsNotAFrozenSensor() {
        val a = cleanAccel()
        val x = a.x.copyOf()
        for (i in 6000 until 6840) x[i] = x[6000]
        val result = vibration(Synth.Accel(a.t, x, a.y, a.z))
        assertFalse(QualityIssue.DROPOUT in result.quality.issues, "issues were ${result.quality.issues}")
    }

    @Test
    fun aMachineWithAGentlePulsingLevelStillPassesTheGate() {
        // Level swings 30% once a second: the half-second windows differ, but nothing is a knock.
        val a = cleanAccel()
        fun pulse(i: Int) = 1.0 + 0.3 * kotlin.math.sin(2.0 * Math.PI * 1.0 * a.t[i] + 0.4)
        val pulsing = Synth.Accel(a.t, DoubleArray(a.x.size) { a.x[it] * pulse(it) }, DoubleArray(a.x.size) { a.y[it] * pulse(it) },
            DoubleArray(a.x.size) { 9.81 + (a.z[it] - 9.81) * pulse(it) })
        val result = vibration(pulsing)
        assertTrue(result.quality.ok, "a pulsing machine must not be refused: ${result.quality.issues}")
    }

    private val audioRate = 48_000.0
    private val audioWindow = 12_000 // 0.25 s
    private val audioTrim = 24_000 // the pipeline drops the first 0.5 s

    private fun cleanAudio() = Synth.audio(seed = 3)

    private fun audioPipeline() = AudioPipeline.forSampleRate(audioRate)

    private fun loudBurst(pcm: DoubleArray, from: Int, length: Int, amplitude: Double): DoubleArray {
        val rnd = Random(11)
        val y = pcm.copyOf()
        for (i in from until from + length) y[i] += amplitude * rnd.nextGaussian()
        return y
    }

    @Test
    fun aShoutDuringTheCheckDoesNotMoveTheSoundProfile() {
        val clean = audioPipeline().process(cleanAudio())
        val shouted = audioPipeline().process(loudBurst(cleanAudio(), from = 12 * 48_000, length = 14_400, amplitude = 0.2))

        assertTrue(shouted.quality.ok, "a short shout must not make the check fail: ${shouted.quality.issues}")
        val error = maxBandErrorDb(clean, shouted)
        assertTrue(error < 3.0, "the shout moved a band by $error dB")
    }

    @Test
    fun aSecondOfTalkingDoesNotMoveTheSoundProfile() {
        // Four 0.25 s windows in a row: a spoken phrase, longer than a short reference could see past.
        val clean = audioPipeline().process(cleanAudio())
        val talked = audioPipeline().process(loudBurst(cleanAudio(), from = 12 * 48_000, length = 48_000, amplitude = 0.1))
        assertTrue(talked.quality.ok, "a second of talking must not fail the check: ${talked.quality.issues}")
        val error = maxBandErrorDb(clean, talked)
        assertTrue(error < 3.0, "the talking moved a band by $error dB")
    }

    @Test
    fun aSoundRecordingWithAThirdOfItsWindowsDisturbedIsRefused() {
        var pcm = cleanAudio()
        for (w in 0 until 115 step 3) pcm = loudBurst(pcm, from = audioTrim + w * audioWindow, length = audioWindow, amplitude = 0.2)
        val result = audioPipeline().process(pcm)
        assertTrue(QualityIssue.DISTURBED in result.quality.issues, "issues were ${result.quality.issues}")
    }

    @Test
    fun aDroppedStretchOfAudioIsRefusedButAMutedMicrophoneIsOnlyCalledSilent() {
        val dropped = cleanAudio()
        for (i in 500_000 until 596_000) dropped[i] = 0.0
        assertTrue(QualityIssue.DROPOUT in audioPipeline().process(dropped).quality.issues)

        val muted = audioPipeline().process(DoubleArray(30 * 48_000))
        assertTrue(QualityIssue.SILENT_INPUT in muted.quality.issues)
        assertFalse(QualityIssue.DROPOUT in muted.quality.issues, "a muted microphone is not a dropout: ${muted.quality.issues}")
    }
}
