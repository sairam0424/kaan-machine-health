package app.kaan.dsp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AxisShareTest {

    @Test
    fun vibrationReportsHowTheEnergyIsSharedBetweenTheAxes() {
        val a = Synth.accel(seed = 7, nativeHz = 420.0)
        val share = VibrationPipeline.forNativeRate(420.0).process(a.t, a.x, a.y, a.z).axisEnergyShare

        assertEquals(3, share.size)
        assertEquals(1.0, share.sum(), 1e-9)
        // Synth puts 0.3, 0.2 and 0.9 of the running-speed tone on x, y and z, so the energy shares are 0.096, 0.043 and 0.862.
        assertEquals(0.096, share[0], 0.02)
        assertEquals(0.043, share[1], 0.02)
        assertEquals(0.862, share[2], 0.02)
    }

    @Test
    fun soundHasNoAxes() {
        assertTrue(AudioPipeline.forSampleRate(48_000.0).process(Synth.audio(seed = 3)).axisEnergyShare.isEmpty())
    }
}
