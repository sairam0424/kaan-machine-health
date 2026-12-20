package app.kaan.domain.narrator

import app.kaan.domain.ChangeNote
import app.kaan.domain.Channel
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceLevel
import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.BandPlan
import app.kaan.dsp.VibrationPipeline
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.util.Locale
import java.util.Random

enum class Split { TRAIN, VALIDATION, TEST }

/** One synthetic finding the narrator may be asked to word. [family] is its shape without the numbers; see [NarratorScenarios.splitOf]. */
data class Scenario(
    val id: String,
    val family: String,
    val split: Split,
    val record: CheckRecord,
    val input: NarratorInput,
    val style: String,
)

/**
 * Findings for training and testing a narrator, drawn from the real band plans and shaped the way the engine produces them:
 *  - a CHANGED check has repeated, so its evidence is medium or strong;
 *  - strong evidence needs both channels and no flat shift; medium needs a flat shift or a single channel;
 *  - at most two changes per channel, and at most three in all, listed in no fixed order (the engine orders by how far a band
 *    moved in units of its own spread, not by dB), so the model learns "the first one listed" and not "the biggest dB";
 *  - a flat shift moves every listed band the same way, up or down, by amounts within 4 dB of each other;
 *  - the vibration and sound band plans are those of phones with different sensor rates (see [VIBRATION_RATES_HZ]).
 * Every scenario belongs to a family fixed by the shape of its findings, and a family belongs to exactly one split, so a
 * test scenario is never a re-numbering of a training one. Synthetic: none of this is a recording.
 */
object NarratorScenarios {
    /** The accelerometer rates the app can analyse (see `VibrationPipeline.CANONICAL_RATES_HZ`); 400 is by far the commonest. */
    val VIBRATION_RATES_HZ: List<Double> = listOf(400.0, 400.0, 400.0, 200.0, 200.0, 100.0)

    /** Microphone rates; 44.1 kHz gives the same plan as 48 kHz, and below 32 kHz the app refuses to analyse. */
    val SOUND_RATES_HZ: List<Double> = listOf(48_000.0, 48_000.0, 48_000.0, 32_000.0)

    private val json = Json { encodeDefaults = true }
    private val vibrationPlanByRate: Map<Double, BandPlan> = VIBRATION_RATES_HZ.distinct().associateWith { VibrationPipeline.forNativeRate(it).plan }
    private val soundPlanByRate: Map<Double, BandPlan> = SOUND_RATES_HZ.distinct().associateWith { AudioPipeline.forSampleRate(it, "UNPROCESSED").plan }
    val VIBRATION_PLANS: List<BandPlan> = vibrationPlanByRate.values.toList()
    val SOUND_PLANS: List<BandPlan> = soundPlanByRate.values.toList()
    private const val FIRST_CHECK_AT = 1_800_000_000_000L
    private const val MIN_DB = 2
    private const val MAX_DB = 24
    private const val MAX_NOTES_PER_CHANNEL = 2
    private const val MAX_NOTES = 3

    /** A flat shift is declared when the bands of the worst channel lie within this many dB of each other (DriftThresholds.flatRangeDb). */
    private const val FLAT_WINDOW_DB = 3

    /**
     * The engine flags a channel only when a band is two spreads away (|z| >= 2) and a spread is never below 2 dB, so a flagged
     * channel always lists a band of 4 dB or more; a clearly different (CHANGED) check needs |z| >= 4 or an overall z of 3, which
     * puts a band of 6 dB or more in its worst channel.
     */
    private const val FLAGGED_CHANNEL_MIN_DB = 4
    private const val CHANGED_MIN_DB = 6

    /** Status and evidence pairs the engine can produce; a first, unconfirmed flag is the commonest. */
    private val COMBOS = listOf(
        CheckStatus.WATCH to EvidenceLevel.LOW, CheckStatus.WATCH to EvidenceLevel.LOW,
        CheckStatus.WATCH to EvidenceLevel.MEDIUM, CheckStatus.WATCH to EvidenceLevel.HIGH,
        CheckStatus.CHANGED to EvidenceLevel.MEDIUM, CheckStatus.CHANGED to EvidenceLevel.HIGH,
    )

    fun generate(seed: Long, count: Int): List<Scenario> {
        val rnd = Random(seed)
        return List(count) { build(it, rnd) }
    }

    private class Draft(val channel: Channel, val band: Int, val magnitude: Int, val up: Boolean)

    private fun build(index: Int, rnd: Random): Scenario {
        val (status, evidence) = COMBOS[rnd.nextInt(COMBOS.size)]
        val vibrationPlan = vibrationPlanByRate.getValue(VIBRATION_RATES_HZ[rnd.nextInt(VIBRATION_RATES_HZ.size)])
        val soundPlan = soundPlanByRate.getValue(SOUND_RATES_HZ[rnd.nextInt(SOUND_RATES_HZ.size)])
        fun planOf(channel: Channel) = if (channel == Channel.VIBRATION) vibrationPlan else soundPlan

        val flat = evidence != EvidenceLevel.HIGH && rnd.nextInt(5) == 0
        val channels = pickChannels(evidence, flat, rnd)

        val directionRoll = rnd.nextInt(4)
        val flatUp = rnd.nextBoolean()
        val allUp = if (flat) flatUp else directionRoll < 2
        val allDown = if (flat) !flatUp else directionRoll == 2
        val flatFloor = if (status == CheckStatus.CHANGED) CHANGED_MIN_DB else FLAGGED_CHANNEL_MIN_DB
        val flatBase = flatFloor + rnd.nextInt(MAX_DB - FLAT_WINDOW_DB - flatFloor + 1)

        val usedBands = HashSet<Pair<Channel, Int>>()
        val drafted = channels.map { channel ->
            val plan = planOf(channel)
            var band: Int
            do band = rnd.nextInt(plan.count) while (!usedBands.add(channel to band))
            val magnitude = if (flat) flatBase + rnd.nextInt(FLAT_WINDOW_DB + 1) else MIN_DB + rnd.nextInt(MAX_DB - MIN_DB + 1)
            Draft(channel, band, magnitude, up = if (allUp) true else if (allDown) false else rnd.nextBoolean())
        }
        val drafts = if (flat) drafted else withEngineFloors(drafted, status, rnd)

        val notes = drafts.map {
            val plan = planOf(it.channel)
            // Up to four tenths of a dB more never changes the rounded number the fixed text prints, and never goes below the floor.
            val delta = it.magnitude + rnd.nextInt(5) / 10.0
            ChangeNote(it.channel, plan.lowHz(it.band), plan.highHz(it.band), if (it.up) delta else -delta)
        }
        val record = CheckRecord(
            atEpochMs = FIRST_CHECK_AT + index,
            status = status,
            score = if (status == CheckStatus.CHANGED) 1.2 + rnd.nextDouble() * 0.8 else 0.7 + rnd.nextDouble() * 0.3,
            vibrationScore = if (channels.contains(Channel.VIBRATION)) 0.9 else 0.1,
            soundScore = if (channels.contains(Channel.SOUND)) 0.9 else 0.1,
            flatChange = flat,
            notes = notes,
            baselineChecks = 3,
            awaitingConfirmation = status == CheckStatus.WATCH && evidence == EvidenceLevel.LOW && rnd.nextBoolean(),
            evidence = evidence,
        )
        val input = NarratorInput.from(record)!!
        val family = familyOf(input)
        return Scenario(
            String.format(Locale.ROOT, "s%05d", index), family, splitOf(family), record, input,
            NarratorPrompt.STYLES[index % NarratorPrompt.STYLES.size],
        )
    }

    /** Raises the strongest band of each flagged channel to the engine's floor (and of the whole check, for CHANGED). */
    private fun withEngineFloors(drafts: List<Draft>, status: CheckStatus, rnd: Random): List<Draft> {
        val raised = drafts.toMutableList()
        for (channel in drafts.map { it.channel }.toSet()) {
            val indexes = raised.indices.filter { raised[it].channel == channel }
            val top = indexes.maxBy { raised[it].magnitude }
            if (raised[top].magnitude < FLAGGED_CHANNEL_MIN_DB) {
                raised[top] = raised[top].with(FLAGGED_CHANNEL_MIN_DB + rnd.nextInt(MAX_DB - FLAGGED_CHANNEL_MIN_DB + 1))
            }
        }
        if (status == CheckStatus.CHANGED) {
            val top = raised.indices.maxBy { raised[it].magnitude }
            if (raised[top].magnitude < CHANGED_MIN_DB) raised[top] = raised[top].with(CHANGED_MIN_DB + rnd.nextInt(MAX_DB - CHANGED_MIN_DB + 1))
        }
        return raised
    }

    private fun Draft.with(magnitude: Int) = Draft(channel, band, magnitude, up)

    /** The channel of each change, in the order they are listed: only combinations the engine can produce. */
    private fun pickChannels(evidence: EvidenceLevel, flat: Boolean, rnd: Random): List<Channel> {
        val both = when {
            evidence == EvidenceLevel.HIGH -> true
            evidence == EvidenceLevel.MEDIUM && !flat -> false // repeated, not flat, so exactly one channel shows it
            else -> rnd.nextBoolean()
        }
        val list = if (both) {
            var vib = 1 + rnd.nextInt(MAX_NOTES_PER_CHANNEL)
            var snd = 1 + rnd.nextInt(MAX_NOTES_PER_CHANNEL)
            // Only the three strongest changes are kept, and neither channel may disappear.
            if (vib + snd > MAX_NOTES) if (rnd.nextBoolean()) vib-- else snd--
            List(vib) { Channel.VIBRATION } + List(snd) { Channel.SOUND }
        } else {
            val one = if (rnd.nextBoolean()) Channel.VIBRATION else Channel.SOUND
            List(if (flat) MAX_NOTES_PER_CHANNEL else 1 + rnd.nextInt(MAX_NOTES_PER_CHANNEL)) { one }
        }
        return list.shuffled(rnd)
    }

    /** The shape of the findings, without any number: status, evidence, flat shift, and the channel and direction of each change. */
    fun familyOf(input: NarratorInput): String {
        val shape = input.changes.joinToString("") { it.channel.first().toString() + if (it.direction == "higher") "u" else "d" }
        return "${input.status}|${input.evidence}|flat=${input.flatChange}|$shape"
    }

    /** A family always lands in the same split: about 80% train, 10% validation, 10% test. */
    fun splitOf(family: String): Split = when (Math.floorMod(family.hashCode(), 10)) {
        0 -> Split.TEST
        1 -> Split.VALIDATION
        else -> Split.TRAIN
    }

    /** One line of JSON per scenario, for the script that asks a teacher model and the one that trains the student. */
    fun toJsonLine(s: Scenario): String {
        val reference = TemplateNarrator.narrate(s.record)
        return buildJsonObject {
            put("id", s.id)
            put("family", s.family)
            put("split", s.split.name.lowercase())
            put("style", s.style)
            put("input", json.encodeToJsonElement(s.input))
            put("student_prompt", NarratorPrompt.student(s.input))
            put("teacher_prompt", NarratorPrompt.teacher(s.input, s.style))
            put("reference", buildJsonObject { put("en", reference.en); put("hi", reference.hi) })
        }.toString()
    }
}
