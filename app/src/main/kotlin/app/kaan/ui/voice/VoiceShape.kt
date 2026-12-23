package app.kaan.ui.voice

import app.kaan.domain.CheckRecord
import app.kaan.domain.Channel
import app.kaan.domain.ChannelBaseline
import app.kaan.domain.ChangeNote
import app.kaan.domain.Machine
import app.kaan.dsp.DriftThresholds
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The shape behind a machine's "voice print": how loud each band is, drawn as a ridge, with the machine's usual
 * range behind it. Everything here is plain arithmetic on what the app already stores, so it can be checked on a
 * desktop JVM.
 *
 * What is real and what is not. The usual range is real: it is the average and spread of the machine's own normal
 * checks, band by band. A saved check, though, keeps only the bands that changed most (up to two per channel), not
 * its whole spectrum. So the latest line is the usual shape with those recorded changes applied; every other band
 * follows the usual. So the line shows the recorded changes, not the whole of the latest measurement.
 */

/** One sensor's bands, left to right (low frequency to high), in dB. */
class VoiceSegment(
    val channel: Channel,
    /** The average level of each band across the machine's normal checks. */
    val usual: DoubleArray,
    /** Half the width of the usual range in each band: one spread, never less than [MIN_HALF_DB]. */
    val half: DoubleArray,
    /** The latest check: the usual with the recorded changes added. Null when no check is drawn. */
    val latest: DoubleArray?,
) {
    val size: Int get() = usual.size
}

/** One recorded normal check: the level of each vibration band, then of each sound band, in dB. */
class CheckRidge(val vibration: DoubleArray, val sound: DoubleArray)

/** The vibration bands then the sound bands, with the dB range they share so both are drawn on one scale. */
class VoiceShape(val segments: List<VoiceSegment>) {
    /** The lowest level drawn (the bottom of the picture), in dB. */
    val floorDb: Double

    /** How many dB the picture is tall; never less than [MIN_RANGE_DB], so a nearly flat machine is not blown up. */
    val rangeDb: Double

    init {
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (s in segments) {
            for (i in 0 until s.size) {
                lo = min(lo, s.usual[i] - s.half[i])
                hi = max(hi, s.usual[i] + s.half[i])
                s.latest?.let {
                    lo = min(lo, it[i])
                    hi = max(hi, it[i])
                }
            }
        }
        val span = max(hi - lo, MIN_RANGE_DB)
        // Centre a short span in the minimum range, so a flat machine sits mid-picture instead of on the floor.
        floorDb = lo - (span - (hi - lo)) / 2.0
        rangeDb = span
    }

    /** A level as 0 (floor) to 1 (top of the picture). */
    fun level(db: Double): Double = ((db - floorDb) / rangeDb).coerceIn(0.0, 1.0)

    /**
     * Half the height of the usual band as a share of the picture. It is the real spread, but never thinner than
     * [MIN_HALF_LEVEL]: a very steady machine would otherwise have a band thinner than its own outline, and the
     * picture would show a line where it means to show a range.
     */
    fun halfLevel(halfDb: Double, minHalf: Double = MIN_HALF_LEVEL): Double = max(halfDb / rangeDb, minHalf)

    /**
     * The minimum to draw the band with: [wanted] (a share of the picture), but never more than [MAX_MIN_HALF_DB]. On a tall
     * picture a share alone would draw the usual range so wide that a change Kaan reports could sit inside it.
     */
    fun drawnMinHalf(wanted: Double): Double = min(wanted, MAX_MIN_HALF_DB / rangeDb)

    /** The tallest [level] anything in the picture reaches, so the drawing can scale it to fit without clipping. */
    val peakLevel: Double
        get() = peak(MIN_HALF_LEVEL)

    /** The tallest [level] anything reaches when the band is drawn at least [minHalf] thick on each side. */
    fun peak(minHalf: Double): Double = segments.maxOf { s ->
        (0 until s.size).maxOf { i -> max(level(s.usual[i]) + halfLevel(s.half[i], minHalf), s.latest?.let { level(it[i]) } ?: 0.0) }
    }

    companion object {
        /** The scorer never trusts a spread below this, so the drawing does not either. It is the scorer's own number, not a copy of it. */
        val MIN_HALF_DB: Double = DriftThresholds().priorSigmaDb

        /** At least this many dB tall. */
        const val MIN_RANGE_DB = 24.0

        /** The thinnest the drawn band may be (half of it, as a share of the picture). */
        const val MIN_HALF_LEVEL = 0.07

        /** That minimum never stands for more than this many dB on each side: below the 4 dB a reported change starts at. */
        const val MAX_MIN_HALF_DB = 3.0
    }
}

object VoiceShapes {
    /** Two bands need three edges. */
    private const val MIN_EDGES = 3


    /**
     * The usual shape of [machine] with [record] drawn over it, or null when the machine has not learned a normal yet
     * (either sensor has no normal check, or too few bands to draw a ridge). [record] null draws the usual range alone.
     */
    fun of(machine: Machine, record: CheckRecord?): VoiceShape? {
        val vibration = machine.vibration ?: return null
        val sound = machine.sound ?: return null
        if (vibration.vectors.isEmpty() || sound.vectors.isEmpty()) return null
        // A ridge needs at least two bands to run between; the real band plans have 12 and 16.
        if (vibration.edgesHz.size < MIN_EDGES || sound.edgesHz.size < MIN_EDGES) return null
        return VoiceShape(
            listOf(
                segmentOf(vibration, Channel.VIBRATION, record?.notes),
                segmentOf(sound, Channel.SOUND, record?.notes),
            ),
        )
    }

    /**
     * One ridge per normal check recorded so far, for the learning picture: the machine's own readings, one line each,
     * vibration bands then sound bands joined left to right. Null with no normal check yet.
     */
    fun checks(machine: Machine): List<CheckRidge>? {
        val vibration = machine.vibration ?: return null
        val sound = machine.sound ?: return null
        val count = min(vibration.vectors.size, sound.vectors.size)
        if (count == 0) return null
        return List(count) { k -> CheckRidge(vibration.vectors[k].toDoubleArray(), sound.vectors[k].toDoubleArray()) }
    }

    private fun segmentOf(baseline: ChannelBaseline, channel: Channel, notes: List<ChangeNote>?): VoiceSegment {
        val bands = baseline.edgesHz.size - 1
        val n = baseline.vectors.size
        val usual = DoubleArray(bands) { b -> baseline.vectors.sumOf { it[b] } / n }
        val half = DoubleArray(bands) { b ->
            val spread = if (n < 2) 0.0 else sqrt(baseline.vectors.sumOf { (it[b] - usual[b]) * (it[b] - usual[b]) } / (n - 1))
            max(spread, VoiceShape.MIN_HALF_DB)
        }
        val latest = notes?.let {
            DoubleArray(bands) { b -> usual[b] + deltaFor(baseline, channel, b, it) }
        }
        return VoiceSegment(channel, usual, half, latest)
    }

    /** The recorded change for band [band], in dB: the note of the same sensor whose range covers the band's centre. */
    private fun deltaFor(baseline: ChannelBaseline, channel: Channel, band: Int, notes: List<ChangeNote>): Double {
        val centre = sqrt(baseline.edgesHz[band] * baseline.edgesHz[band + 1])
        return notes.firstOrNull { it.channel == channel && centre >= it.lowHz && centre < it.highHz }?.deltaDb ?: 0.0
    }
}
