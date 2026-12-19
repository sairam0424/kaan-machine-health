package app.kaan.dsp

import kotlin.math.max
import kotlin.math.sqrt

class ChannelResult(
    val profile: SpectralProfile,
    val quality: Quality,
    val analysedSeconds: Double,
    /**
     * The RMS the quality gate compared with its minimum: for vibration the magnitude of the three
     * high-passed axes (m/s2), for sound the centred signal (fraction of full scale). Tools and screens show
     * this number so a person calibrating reads the value the app judged. Zero when a caller did not supply it.
     */
    val rms: Double = 0.0,
    /**
     * For vibration: the share of the high-passed energy carried by each of the x, y and z axes (they sum to 1). It is
     * logged to learn from real recordings, not used to judge a check: one study found that a loosely held sensor
     * moves energy between axes, but that was a lab handle, not a phone, and an axis's share also depends on how the
     * phone lies. Empty for sound.
     */
    val axisEnergyShare: List<Double> = emptyList(),
)

/**
 * Contact vibration from the three accelerometer axes. Each axis is resampled, de-meaned,
 * high-passed to remove gravity and hand tilt, and turned into a PSD. The three PSDs are summed,
 * which makes the result independent of how the phone's frame is rotated against the machine
 * (it does not remove the effect of pressing in a different place or with a different force).
 *
 * Throws [InvalidRecordingException] for data that cannot be analysed (NaN, bad timestamps,
 * too short, rate too low). Data that can be analysed but is poor is reported in [ChannelResult.quality].
 */
class VibrationPipeline(
    val fs: Double,
    val plan: BandPlan,
    val segmentLength: Int,
    private val highPassHz: Double = 2.0,
    private val trimSeconds: Double = 0.5,
    private val thresholds: QualityThresholds = DEFAULT_THRESHOLDS,
) {
    /** Identifies the analysis settings. Profiles are only comparable when this matches. */
    val analysisKey: String = "vib-fs${fs.toInt()}-seg$segmentLength-hp$highPassHz"

    fun process(tSeconds: DoubleArray, x: DoubleArray, y: DoubleArray, z: DoubleArray): ChannelResult {
        require(tSeconds.size == x.size && x.size == y.size && y.size == z.size) {
            "timestamps and the three axes must have the same length"
        }
        Validate.finite("x", x)
        Validate.finite("y", y)
        Validate.finite("z", z)
        Validate.timestamps(tSeconds)

        val nativeRate = Resampler.medianRateHz(tSeconds)
        if (nativeRate < fs * MIN_RATE_FRACTION) {
            throw InvalidRecordingException(
                InvalidReason.RATE_MISMATCH,
                "the accelerometer delivered $nativeRate Hz but this analysis needs about $fs Hz",
            )
        }

        val trim = (trimSeconds * fs).toInt()
        val axes = listOf(x, y, z).map { raw ->
            val uniform = toAnalysisRate(tSeconds, raw, nativeRate)
            val mean = uniform.average()
            for (i in uniform.indices) uniform[i] -= mean
            val filtered = Filters.highPassZeroPhase(uniform, fs, highPassHz)
            if (filtered.size - 2 * trim < segmentLength) {
                throw InvalidRecordingException(
                    InvalidReason.TOO_SHORT,
                    "need at least ${(segmentLength / fs) + 2 * trimSeconds} s of data",
                )
            }
            filtered.copyOfRange(trim, filtered.size - trim)
        }

        val n = axes[0].size
        val magnitude = DoubleArray(n) { i -> sqrt(axes.sumOf { it[i] * it[i] }) }
        // A knock or a touch shows up in all three axes at once: judge it on the magnitude, leave the same segments out of each axis.
        val disturbance = Artefacts.disturbance(magnitude, (DISTURBANCE_WINDOW_SECONDS * fs).toInt(), segmentLength)
        val spectra = axes.map { Welch.psd(it, fs, segmentLength, excluded = disturbance.excluded) }
        val summed = DoubleArray(spectra[0].psd.size) { k -> spectra.sumOf { it.psd[k] } }
        val spectrum = Spectrum(spectra[0].freqHz, summed)
        // A frozen sensor repeats one reading on every axis at once; judged on the raw readings, before resampling smooths it.
        val flatFraction = Artefacts.jointFlatRunFraction(STUCK_RUN_SAMPLES, x, y, z)
        val seconds = n / fs
        val gateRms = SignalStats.rms(magnitude)
        val quality = QualityGate.assess(
            durationSeconds = seconds,
            rms = gateRms,
            windowRms = SignalStats.windowRms(magnitude, fs.toInt()),
            clipFraction = 0.0,
            thresholds = thresholds,
            disturbedFraction = disturbance.fraction,
            flatFraction = flatFraction,
        )
        val energy = axes.map { axis -> axis.sumOf { it * it } }
        val totalEnergy = energy.sum()
        val axisShare = if (totalEnergy > 0.0) energy.map { it / totalEnergy } else emptyList()
        return ChannelResult(SpectralProfile.from(spectrum, plan, analysisKey), quality, seconds, gateRms, axisShare)
    }

    /**
     * Brings one axis to the analysis rate. When the phone delivers much more than needed, the
     * signal is low-passed first so content above the new Nyquist frequency cannot fold into the bands.
     */
    private fun toAnalysisRate(t: DoubleArray, raw: DoubleArray, nativeRate: Double): DoubleArray {
        if (nativeRate <= fs * ANTI_ALIAS_ABOVE) return Resampler.toUniform(t, raw, fs)
        val atNative = Resampler.toUniform(t, raw, nativeRate)
        val mean = atNative.average()
        for (i in atNative.indices) atNative[i] -= mean
        val limited = Filters.lowPassZeroPhase(atNative, nativeRate, ANTI_ALIAS_CUTOFF * fs)
        return Resampler.resampleUniform(limited, nativeRate, fs)
    }

    companion object {
        /** Length of the windows whose level is compared with their neighbours to find knocks and touches. */
        private const val DISTURBANCE_WINDOW_SECONDS = 0.5

        /**
         * Identical consecutive readings, on all three axes at once, that count as a frozen sensor. One axis alone often
         * repeats readings on a coarse sensor that sits still; all three together almost never do (see ArtefactsTest).
         */
        private const val STUCK_RUN_SAMPLES = 8

        /** Analysis rates a pipeline can be built for. The same phone must always map to the same one. */
        val CANONICAL_RATES_HZ = doubleArrayOf(400.0, 200.0, 100.0)

        private const val RATE_TOLERANCE = 0.95
        private const val MIN_RATE_FRACTION = 0.9
        private const val ANTI_ALIAS_ABOVE = 1.1
        private const val ANTI_ALIAS_CUTOFF = 0.45

        /**
         * The accelerometer's own noise, RMS in m/s^2 at the gate (the magnitude of the three high-passed
         * axes), measured on one real budget phone (Realme 3 Pro) lying still on a table: 0.040 per second,
         * quietest seconds 0.038 to 0.045. Other phones will differ; this is one measurement.
         */
        const val PHONE_NOISE_FLOOR = 0.040

        /** How far above the noise a recording must be before it can be called a machine. A judgement, not a calibrated value. */
        private const val CLEARLY_ABOVE_NOISE = 1.5

        /**
         * For scoring a check. A recording at the sensor's noise is not rejected: a machine that has been
         * switched off is a result (no machine signal), and the app should record it. But steadiness is not
         * judged on noise, so a still phone is never told it "moved too much".
         * Placeholder values: calibrate on real-machine recordings.
         */
        val DEFAULT_THRESHOLDS = QualityThresholds(
            minSeconds = 8.0,
            minRms = 0.003,
            steadyAboveRms = CLEARLY_ABOVE_NOISE * PHONE_NOISE_FLOOR,
        )

        /**
         * For the checks that teach a machine's normal. The signal must be clearly above the sensor's
         * noise: otherwise a machine that is switched off would be saved as what "normal" looks like.
         */
        val BASELINE_THRESHOLDS = DEFAULT_THRESHOLDS.copy(minRms = CLEARLY_ABOVE_NOISE * PHONE_NOISE_FLOOR)

        /** Snaps a measured rate to a canonical rate, so small wobble in the measurement never changes the plan. */
        fun canonicalFs(nativeRateHz: Double): Double {
            for (rate in CANONICAL_RATES_HZ) if (nativeRateHz >= rate * RATE_TOLERANCE) return rate
            throw InvalidRecordingException(
                InvalidReason.UNSUPPORTED_RATE,
                "accelerometer delivers only $nativeRateHz Hz; at least ${CANONICAL_RATES_HZ.last() * RATE_TOLERANCE} Hz is needed",
            )
        }

        /**
         * Builds a pipeline for the rate the phone delivers. Store [analysisKey] and [plan] with a
         * baseline and rebuild the same settings for every later check of that machine.
         */
        fun forNativeRate(nativeRateHz: Double, thresholds: QualityThresholds = DEFAULT_THRESHOLDS): VibrationPipeline {
            val fs = canonicalFs(nativeRateHz)
            val segment = Fft.floorPowerOfTwo((fs * 2.56).toInt())
            return VibrationPipeline(fs, BandPlan.logSpaced(3.0, 0.4 * fs, 12), segment, thresholds = thresholds)
        }
    }
}

/**
 * Airborne sound from the microphone. Input is PCM normalised to [-1, 1]. Like the vibration
 * channel, the first and last [trimSeconds] are dropped: the start holds the phone's own haptic
 * buzz and the sound of the phone being placed, which are not the machine.
 */
class AudioPipeline(
    val fs: Double,
    val plan: BandPlan,
    val segmentLength: Int,
    private val thresholds: QualityThresholds = DEFAULT_THRESHOLDS,
    private val trimSeconds: Double = 0.5,
    /** Which microphone source recorded the audio (for example UNPROCESSED or MIC). Their responses differ. */
    val source: String = UNKNOWN_SOURCE,
) {
    /** Identifies the analysis settings. Profiles are only comparable when this matches. */
    val analysisKey: String = "aud-fs${fs.toInt()}-seg$segmentLength-trim$trimSeconds-$source"

    fun process(pcm: DoubleArray): ChannelResult {
        Validate.finite("audio", pcm)
        if (pcm.size < max(2.0 * fs, segmentLength.toDouble())) {
            throw InvalidRecordingException(
                InvalidReason.TOO_SHORT, "only ${pcm.size / fs} s of audio; need at least 2 s",
            )
        }
        val trim = (trimSeconds * fs).toInt()
        val kept = pcm.copyOfRange(trim, pcm.size - trim)
        if (kept.size < segmentLength) {
            throw InvalidRecordingException(
                InvalidReason.TOO_SHORT, "need at least ${(segmentLength / fs) + 2 * trimSeconds} s of audio",
            )
        }
        val mean = kept.average()
        val centred = DoubleArray(kept.size) { kept[it] - mean }
        val disturbance = Artefacts.disturbance(centred, (DISTURBANCE_WINDOW_SECONDS * fs).toInt(), segmentLength)
        val spectrum = Welch.psd(centred, fs, segmentLength, excluded = disturbance.excluded)
        val allZero = kept.all { it == 0.0 }
        // Digital silence in the middle of a recording (a buffer that was not filled); a wholly muted microphone is SILENT_INPUT instead.
        val flatFraction = if (allZero) 0.0 else Artefacts.flatRunFraction(kept, (STUCK_RUN_SECONDS * fs).toInt())
        val seconds = kept.size / fs
        val gateRms = SignalStats.rms(centred)
        val quality = QualityGate.assess(
            durationSeconds = seconds,
            rms = gateRms,
            windowRms = SignalStats.windowRms(centred, fs.toInt()),
            clipFraction = SignalStats.clipFraction(kept),
            thresholds = thresholds,
            allSamplesZero = allZero,
            disturbedFraction = disturbance.fraction,
            flatFraction = flatFraction,
        )
        return ChannelResult(SpectralProfile.from(spectrum, plan, analysisKey), quality, seconds, gateRms)
    }

    companion object {
        /** Windows of this length are compared with their neighbours to find voices and knocks. */
        private const val DISTURBANCE_WINDOW_SECONDS = 0.25

        /** Digital silence or any repeated value this long is dropped audio, not a machine. */
        private const val STUCK_RUN_SECONDS = 0.01

        /** Placeholder gate (RMS relative to full scale); calibrate on idle-phone and real-machine recordings. */
        val DEFAULT_THRESHOLDS = QualityThresholds(minSeconds = 8.0, minRms = 0.002)

        private const val MIN_AUDIO_RATE_HZ = 32000.0

        /** Used when a recording does not say which microphone source it came from. */
        const val UNKNOWN_SOURCE = "unknown"

        fun forSampleRate(sampleRateHz: Double, source: String = UNKNOWN_SOURCE): AudioPipeline {
            if (sampleRateHz < MIN_AUDIO_RATE_HZ) {
                throw InvalidRecordingException(
                    InvalidReason.UNSUPPORTED_RATE, "microphone rate $sampleRateHz Hz is too low",
                )
            }
            val top = minOf(16000.0, 0.4 * sampleRateHz)
            return AudioPipeline(sampleRateHz, BandPlan.logSpaced(60.0, top, 16), 8192, source = source)
        }
    }
}
