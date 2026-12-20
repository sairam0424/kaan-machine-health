package app.kaan.domain.narrator

import app.kaan.domain.Channel
import app.kaan.domain.CheckStatus
import app.kaan.domain.EvidenceLevel
import app.kaan.dsp.AudioPipeline
import app.kaan.dsp.VibrationPipeline
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ScenariosTest {
    private val all = NarratorScenarios.generate(seed = 7, count = 800)

    @Test
    fun theSameSeedGivesTheSameScenarios() {
        val again = NarratorScenarios.generate(seed = 7, count = 800)
        assertEquals(all.map { it.id to it.input }, again.map { it.id to it.input })
    }

    @Test
    fun anotherSeedGivesOtherNumbers() {
        assertNotEquals(all.map { it.input }, NarratorScenarios.generate(seed = 8, count = 800).map { it.input })
    }

    @Test
    fun thereAreAsManyScenariosAsAskedForAndTheirIdsAreUnique() {
        assertEquals(800, all.size)
        assertEquals(800, all.map { it.id }.toSet().size)
    }

    @Test
    fun everyScenarioIsOneTheEngineCouldReallyProduce() {
        for (s in all) {
            val r = s.record
            val ev = r.evidence
            assertTrue(r.status == CheckStatus.WATCH || r.status == CheckStatus.CHANGED, s.id)
            if (r.status == CheckStatus.CHANGED) assertTrue(ev == EvidenceLevel.MEDIUM || ev == EvidenceLevel.HIGH, "CHANGED needs a repeat: ${s.id}")
            if (ev == EvidenceLevel.HIGH) {
                assertTrue(!r.flatChange, "strong evidence is never a flat shift: ${s.id}")
                assertEquals(setOf("vibration", "sound"), s.input.changes.map { it.channel }.toSet(), "strong evidence needs both channels: ${s.id}")
            }
            if (r.flatChange) {
                assertTrue(s.input.changes.size >= 2 && s.input.changes.map { it.direction }.toSet().size == 1, "a flat shift moves several bands one way: ${s.id}")
            }
            assertTrue(s.input.changes.size in 1..3, s.id)
            assertTrue(s.input.changes.all { it.db in 2..24 }, s.id)
            // The engine keeps at most two changes per channel, so three from one channel can never happen.
            assertTrue(s.input.changes.groupBy { it.channel }.values.all { it.size <= 2 }, "at most two per channel: ${s.id}")
            // Medium evidence is a repeat that is flat or shows in one channel only; otherwise both channels would make it strong.
            if (ev == EvidenceLevel.MEDIUM && !r.flatChange) {
                assertEquals(1, s.input.changes.map { it.channel }.toSet().size, "medium evidence without a flat shift is one channel: ${s.id}")
            }
            // A flat shift is declared only when the bands lie within 4 dB of each other.
            if (r.flatChange) {
                val dbs = s.input.changes.map { it.db }
                assertTrue(dbs.max() - dbs.min() <= 4, "a flat shift keeps its bands within 4 dB: ${s.id} $dbs")
            }
            // The engine flags a channel only when one band is at least two spreads away, and a spread is never below 2 dB: so a
            // flagged channel always lists a change of 4 dB or more, and a clearly different (CHANGED) check one of 6 dB or more.
            for ((channel, notes) in s.input.changes.groupBy { it.channel }) {
                assertTrue(notes.maxOf { it.db } >= 4, "a flagged $channel channel has a band of 4 dB or more: ${s.id}")
            }
            if (r.status == CheckStatus.CHANGED) assertTrue(s.input.changes.maxOf { it.db } >= 6, "CHANGED has a band of 6 dB or more: ${s.id}")
        }
    }

    @Test
    fun everyBandIsARealBandOfTheRealPlans() {
        val vib = VibrationPipeline.CANONICAL_RATES_HZ.map { VibrationPipeline.forNativeRate(it).plan }
        val snd = listOf(48_000.0, 32_000.0).map { AudioPipeline.forSampleRate(it, "UNPROCESSED").plan }
        for (s in all) for (n in s.record.notes) {
            val plans = if (n.channel == Channel.VIBRATION) vib else snd
            assertTrue(
                plans.any { plan -> (0 until plan.count).any { plan.lowHz(it) == n.lowHz && plan.highHz(it) == n.highHz } },
                "${s.id}: $n",
            )
        }
    }

    @Test
    fun theScenariosCoverTheOrdersPlansAndFlatDropsTheEngineProduces() {
        // The engine orders changes by distance in units of each band's own spread, not by dB: the biggest dB is often not first.
        assertTrue(all.any { s -> s.input.changes.zipWithNext().any { (a, b) -> a.db < b.db } }, "a later change can have more dB")
        assertTrue(all.any { s -> s.input.changes.zipWithNext().any { (a, b) -> a.db > b.db } }, "and sometimes the first has the most")
        assertTrue(all.any { it.record.flatChange && it.input.changes.all { c -> c.direction == "lower" } }, "a flat drop is as common a shape as a flat rise")
        assertTrue(all.any { it.record.flatChange && it.input.changes.all { c -> c.direction == "higher" } })
        // Phones with a 200 Hz or 100 Hz accelerometer have a narrower vibration range: its bands must appear too.
        val vibration400 = VibrationPipeline.forNativeRate(400.0).plan
        val sound48k = AudioPipeline.forSampleRate(48_000.0, "UNPROCESSED").plan
        fun inPlan(plan: app.kaan.dsp.BandPlan, n: app.kaan.domain.ChangeNote) =
            (0 until plan.count).any { plan.lowHz(it) == n.lowHz && plan.highHz(it) == n.highHz }
        val notes = all.flatMap { it.record.notes }
        assertTrue(notes.any { it.channel == Channel.VIBRATION && !inPlan(vibration400, it) }, "bands of the 200 and 100 Hz accelerometer plans occur")
        assertTrue(notes.any { it.channel == Channel.VIBRATION && inPlan(vibration400, it) }, "and the common 400 Hz plan occurs")
        assertTrue(notes.any { it.channel == Channel.SOUND && !inPlan(sound48k, it) }, "bands of the 32 kHz microphone plan occur")
    }

    @Test
    fun theSplitsDoNotShareAScenarioFamilyAndAllThreeAreUsed() {
        val familiesBySplit = Split.entries.associateWith { sp -> all.filter { it.split == sp }.map { it.family }.toSet() }
        for (sp in Split.entries) assertTrue(familiesBySplit.getValue(sp).isNotEmpty(), "no scenarios in $sp")
        for (a in Split.entries) for (b in Split.entries) if (a < b) {
            assertTrue((familiesBySplit.getValue(a) intersect familiesBySplit.getValue(b)).isEmpty(), "$a and $b share a family")
        }
        assertTrue(all.count { it.split == Split.TRAIN } > all.size * 0.6, "most scenarios are for training")
        for (s in all) assertEquals(NarratorScenarios.splitOf(s.family), s.split)
    }

    @Test
    fun aFamilyIsFixedByTheShapeOfTheFindingsNotByTheirNumbers() {
        val a = all.first { it.input.changes.size == 1 }
        val renumbered = a.input.copy(changes = a.input.changes.map { it.copy(db = if (it.db == 10) 11 else 10, lowHz = 1, highHz = 2) })
        assertEquals(NarratorScenarios.familyOf(a.input), NarratorScenarios.familyOf(renumbered))
        assertNotEquals(NarratorScenarios.familyOf(a.input), NarratorScenarios.familyOf(a.input.copy(flatChange = !a.input.flatChange)))
    }

    @Test
    fun theFixedTextPassesTheGateForEveryScenarioExceptForLengthSoTheGateIsNotStricterThanTheAppsOwnWords() {
        var withinLimits = 0
        for (s in all) {
            val t = TemplateNarrator.narrate(s.record)
            val problems = Faithfulness.check(s.input, NarratorOutput(t.en, t.hi), Limits.DEFAULT).problems
            // The length limits are for a model that was asked for two or three short sentences; the long fixed text with its
            // advice lines may exceed them, and nothing else in it may be refused.
            assertTrue(problems.all { it.startsWith("length") }, "${s.id}: $problems for ${t.en}")
            if (problems.isEmpty()) withinLimits++
        }
        assertTrue(withinLimits > all.size * 0.8, "most fixed texts are also within the length limits: $withinLimits of ${all.size}")
        assertTrue(all.any { it.input.changes.size == 3 } && all.any { it.record.flatChange })
    }

    @Test
    fun theFamilyToSplitMappingIsPinnedSoMixingFilesFromTwoVersionsCannotLeakTestFindings() {
        assertEquals(Split.TRAIN, NarratorScenarios.splitOf("WATCH|low|flat=false|vu"))
        assertEquals(Split.TRAIN, NarratorScenarios.splitOf("CHANGED|strong|flat=false|vusu"))
        assertEquals(Split.TEST, NarratorScenarios.splitOf("WATCH|medium|flat=true|vudvu"))
        assertEquals(Split.VALIDATION, NarratorScenarios.splitOf("WATCH|strong|flat=false|vsu"))
        assertEquals(Split.VALIDATION, NarratorScenarios.splitOf("CHANGED|medium|flat=true|ss"))
        // The family string itself is part of the contract: a change in its shape would move findings between splits.
        val first = NarratorScenarios.generate(seed = 7, count = 1).single()
        assertEquals("${first.input.status}|${first.input.evidence}|flat=${first.input.flatChange}|", first.family.substringBeforeLast('|') + "|")
    }

    @Test
    fun idsDoNotDependOnTheDefaultLocale() {
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("th-TH-u-nu-thai"))
            assertEquals(listOf("s00000", "s00001"), NarratorScenarios.generate(seed = 7, count = 2).map { it.id })
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    @Test
    fun aJsonLineCarriesEverythingTheTeacherAndTheTrainerNeed() {
        val s = all[5]
        val o = Json.parseToJsonElement(NarratorScenarios.toJsonLine(s)).jsonObject
        assertEquals(s.id, o.getValue("id").jsonPrimitive.content)
        assertEquals(s.split.name.lowercase(), o.getValue("split").jsonPrimitive.content)
        assertEquals(NarratorPrompt.student(s.input), o.getValue("student_prompt").jsonPrimitive.content)
        assertTrue(s.style in o.getValue("teacher_prompt").jsonPrimitive.content)
        val ref = o.getValue("reference").jsonObject
        assertEquals(TemplateNarrator.narrate(s.record).hi, ref.getValue("hi").jsonPrimitive.content)
        assertEquals(1, NarratorScenarios.toJsonLine(s).lines().size, "one line per scenario")
        assertEquals(s.input, Json.decodeFromString<NarratorInput>(o.getValue("input").toString()))
    }
}
