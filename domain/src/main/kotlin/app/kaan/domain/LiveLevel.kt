package app.kaan.domain

import app.kaan.dsp.VibrationPipeline
import kotlin.math.ln

/**
 * Turns a live signal strength into a 0 to 1 bar for the recording screen. The scale is logarithmic,
 * because loudness and vibration are perceived on a log scale: a bar that jumped from nothing to
 * full between a hum and a shout would tell the user nothing about a quiet machine.
 */
object LiveLevel {
    /** Vibration in m/s2 after removing gravity: the phone's own noise is about 0.04, a washing machine spin is above 1. */
    const val VIBRATION_FLOOR = 0.02
    const val VIBRATION_CEILING = 5.0

    /** Microphone RMS as a fraction of full scale: a quiet room is about 0.0006, a loud workshop above 0.02. */
    const val SOUND_FLOOR = 0.0005
    const val SOUND_CEILING = 0.1

    fun of(rms: Double, floor: Double, ceiling: Double): Float {
        if (!rms.isFinite() || rms <= floor) return 0f
        return (ln(rms / floor) / ln(ceiling / floor)).coerceIn(0.0, 1.0).toFloat()
    }

    fun vibration(rms: Double): Float = of(rms, VIBRATION_FLOOR, VIBRATION_CEILING)

    /**
     * The live level of the quality gate's line for learning a normal. A recording that never rises above it
     * would be refused as "no machine signal", so below it the screen can already say "very little vibration".
     * Tied to the gate itself so the hint and the refusal cannot drift apart.
     */
    val CLEAR_VIBRATION: Float = vibration(VibrationPipeline.BASELINE_THRESHOLDS.minRms)

    fun sound(rms: Double): Float = of(rms, SOUND_FLOOR, SOUND_CEILING)
}
