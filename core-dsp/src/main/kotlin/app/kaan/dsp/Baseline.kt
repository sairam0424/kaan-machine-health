package app.kaan.dsp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

enum class DriftStatus { NORMAL, WATCH, CHANGED }

/**
 * Whether a change is spectrally flat (every band moved about the same, which is typical of
 * placement or pressure) or has a shape (some bands moved much more than others).
 * A flat change can also be a real broadband change; the label says what the numbers look like,
 * not what caused them.
 */
enum class DriftPattern { NONE, OVERALL_LEVEL, SPECTRAL_SHAPE }

/**
 * Decision thresholds. These are initial values and have not been calibrated on real machines yet; they are not
 * claims about fault severity. [priorSigmaDb] is a floor on the per-band spread so that a baseline
 * built from only a few checks does not become hypersensitive. A baseline with fewer than
 * [minChecksForChanged] checks can raise WATCH but never CHANGED.
 */
data class DriftThresholds(
    val watchZ: Double = 2.5,
    val changedZ: Double = 4.0,
    val watchMinDb: Double = 2.0,
    val changedMinDb: Double = 3.0,
    val watchRmsZ: Double = 2.0,
    val changedRmsZ: Double = 3.0,
    val priorSigmaDb: Double = 2.0,
    val minChecksForChanged: Int = 3,
    /** Band-to-band spread (max minus min delta) below which a change counts as flat. */
    val flatRangeDb: Double = 4.0,
    /** Mean band level change at or below this means there is essentially no signal (machine off, mic muted). */
    val signalLostDb: Double = -15.0,
)

data class BandChange(val lowHz: Double, val highHz: Double, val deltaDb: Double, val z: Double)

class DriftResult(
    val status: DriftStatus,
    val pattern: DriftPattern,
    val rmsZ: Double,
    val maxAbsZ: Double,
    /**
     * One number for trend charts, in units of the CHANGED line: 1.0 means a CHANGED threshold
     * has been reached (by band or by RMS), about 0.65 is the WATCH line. Larger means further from
     * this machine's own baseline. It is not a severity or a health measure.
     */
    val score: Double,
    /** Mean change in band level across all bands. */
    val levelShiftDb: Double,
    /** True when the mean level fell so far that the machine is probably off or the sensor is covered. */
    val signalLost: Boolean,
    val baselineChecks: Int,
    /** One entry per band, in ascending frequency order. */
    val changes: List<BandChange>,
) {
    /** The bands most worth telling the user about, strongest first. */
    fun topChanges(limit: Int = 3, minAbsDb: Double = 2.0): List<BandChange> =
        changes.filter { abs(it.deltaDb) >= minAbsDb }
            .sortedByDescending { abs(it.z) }
            .take(limit)
}

/**
 * One machine's own "normal": the band-dB vectors of a few healthy checks. Nothing here is
 * learned from fault data; a later check is scored by how far each band has moved from this
 * machine's baseline, in units of that band's spread (never less than a floor).
 */
class BaselineModel private constructor(
    val plan: BandPlan,
    val analysisKey: String,
    vectors: List<DoubleArray>,
) {
    private val vectors: List<DoubleArray> = vectors.map { it.copyOf() }
    private val meanDb: DoubleArray
    private val stdDb: DoubleArray

    init {
        require(this.vectors.size >= MIN_SAMPLES) {
            "a baseline needs at least $MIN_SAMPLES healthy checks, got ${this.vectors.size}"
        }
        val bands = plan.count
        require(this.vectors.all { it.size == bands }) { "every vector must have $bands bands" }
        require(this.vectors.all { v -> v.all { it.isFinite() } }) { "baseline contains non-finite values" }
        val n = this.vectors.size
        meanDb = DoubleArray(bands) { b -> this.vectors.sumOf { it[b] } / n }
        stdDb = DoubleArray(bands) { b ->
            sqrt(this.vectors.sumOf { (it[b] - meanDb[b]) * (it[b] - meanDb[b]) } / (n - 1))
        }
    }

    val sampleCount: Int get() = vectors.size

    /** Copies of the stored vectors, for persistence. */
    fun vectors(): List<DoubleArray> = vectors.map { it.copyOf() }

    /** Returns a new baseline that also includes [profile]; the original is unchanged. */
    fun withSample(profile: SpectralProfile): BaselineModel {
        requireComparable(profile)
        return BaselineModel(plan, analysisKey, vectors + listOf(profile.bandDb))
    }

    fun score(profile: SpectralProfile, thresholds: DriftThresholds = DriftThresholds()): DriftResult {
        requireComparable(profile)
        val bands = plan.count
        val deltas = DoubleArray(bands) { profile.bandDb[it] - meanDb[it] }
        val z = DoubleArray(bands) { deltas[it] / max(stdDb[it], thresholds.priorSigmaDb) }

        val rmsZ = sqrt(z.sumOf { it * it } / bands)
        val maxAbsZ = z.maxOf { abs(it) }
        val levelShift = deltas.average()

        val changes = List(bands) { BandChange(plan.lowHz(it), plan.highHz(it), deltas[it], z[it]) }
        val changedByBand = changes.any {
            abs(it.z) >= thresholds.changedZ && abs(it.deltaDb) >= thresholds.changedMinDb
        }
        val watchByBand = changes.any {
            abs(it.z) >= thresholds.watchZ && abs(it.deltaDb) >= thresholds.watchMinDb
        }
        val changed = changedByBand || rmsZ >= thresholds.changedRmsZ
        val status = when {
            changed && sampleCount >= thresholds.minChecksForChanged -> DriftStatus.CHANGED
            changed || watchByBand || rmsZ >= thresholds.watchRmsZ -> DriftStatus.WATCH
            else -> DriftStatus.NORMAL
        }
        val spread = deltas.max() - deltas.min()
        val pattern = when {
            status == DriftStatus.NORMAL -> DriftPattern.NONE
            spread < thresholds.flatRangeDb -> DriftPattern.OVERALL_LEVEL
            else -> DriftPattern.SPECTRAL_SHAPE
        }
        return DriftResult(
            status = status,
            pattern = pattern,
            rmsZ = rmsZ,
            maxAbsZ = maxAbsZ,
            score = max(rmsZ / thresholds.changedRmsZ, maxAbsZ / thresholds.changedZ),
            levelShiftDb = levelShift,
            signalLost = levelShift <= thresholds.signalLostDb,
            baselineChecks = sampleCount,
            changes = changes,
        )
    }

    private fun requireComparable(profile: SpectralProfile) {
        require(profile.plan.sameAs(plan)) {
            "profile was measured with a different band plan than the baseline"
        }
        require(profile.analysisKey == analysisKey) {
            "profile was measured with different analysis settings (${profile.analysisKey}) " +
                "than the baseline ($analysisKey)"
        }
    }

    companion object {
        /** Two are required to estimate spread at all; three or more are recommended and needed for CHANGED. */
        const val MIN_SAMPLES = 2

        fun fromProfiles(profiles: List<SpectralProfile>): BaselineModel {
            require(profiles.size >= MIN_SAMPLES) {
                "a baseline needs at least $MIN_SAMPLES healthy checks, got ${profiles.size}"
            }
            val first = profiles.first()
            require(profiles.all { it.plan.sameAs(first.plan) && it.analysisKey == first.analysisKey }) {
                "all profiles must share one band plan and one set of analysis settings"
            }
            return BaselineModel(first.plan, first.analysisKey, profiles.map { it.bandDb })
        }

        /**
         * Builds a baseline from analysed recordings, refusing any that failed the quality gate (so a
         * noisy, quiet or unsteady recording cannot become "normal"). The app builds baselines through
         * [app.kaan.domain.CheckEngine] and [fromVectors]; this is the direct route for tools and tests.
         */
        fun fromChecks(checks: List<ChannelResult>): BaselineModel {
            val bad = checks.indexOfFirst { !it.quality.ok }
            require(bad < 0) { "check ${bad + 1} did not pass the quality gate: ${checks[bad].quality.issues}" }
            return fromProfiles(checks.map { it.profile })
        }

        fun fromVectors(plan: BandPlan, analysisKey: String, vectors: List<DoubleArray>): BaselineModel =
            BaselineModel(plan, analysisKey, vectors)
    }
}
