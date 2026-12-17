package app.kaan.domain

import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExplainerAndRepositoryTest {

    private val changed = CheckRecord(
        atEpochMs = 1_700_000_000_000L,
        status = CheckStatus.CHANGED,
        score = 1.4,
        vibrationScore = 1.4,
        soundScore = 0.2,
        flatChange = false,
        notes = listOf(
            ChangeNote(Channel.VIBRATION, 21.9, 30.5, 9.6),
            ChangeNote(Channel.SOUND, 2900.0, 4100.0, 7.0),
        ),
        baselineChecks = 3,
    )

    private fun machine(): Machine {
        val base = ChannelBaseline("vib-fs400-seg1024-hp2.0", 400.0, 1024, listOf(3.0, 4.0, 5.5), listOf(listOf(-40.0, -41.0), listOf(-39.5, -40.5)))
        return Machine(
            id = "m-1", name = "Borewell pump", kind = MachineKind.PUMP, createdAtEpochMs = 5L,
            nameplate = Nameplate(make = "Kirloskar", power = "5 HP", rpm = "2880"),
            vibration = base, sound = base.copy(analysisKey = "aud-seg8192"), checks = listOf(changed),
        )
    }

    @Test
    fun everyStatusAndProblemHasTextInBothLanguages() {
        for (lang in Language.entries) {
            for (s in CheckStatus.entries) assertTrue(Explainer.statusLabel(s, lang).isNotBlank())
            for (c in ProblemCode.entries) assertTrue(Explainer.problemText(c, lang).isNotBlank())
        }
        for (s in CheckStatus.entries) {
            assertNotEquals(Explainer.statusLabel(s, Language.EN), Explainer.statusLabel(s, Language.HI))
        }
        assertTrue(Explainer.statusLabel(CheckStatus.NORMAL, Language.HI).any { it in 'ऀ'..'ॿ' })
    }

    @Test
    fun aChangedCheckNamesTheChannelRangeAndAmount() {
        val en = Explainer.explain(changed, Language.EN)
        assertTrue(en.lines.any { it.contains("Vibration at 22-31 Hz") && it.contains("10 dB higher") }, en.lines.toString())
        assertTrue(en.lines.any { it.contains("Look first at mounting bolts") })
        assertTrue(en.footer.contains("not why"))
        val hi = Explainer.explain(changed, Language.HI)
        assertTrue(hi.lines.any { it.contains("22-31 Hz") && it.contains("dB") })
    }

    @Test
    fun theTextNeverNamesAFault() {
        val all = Language.entries.flatMap { lang ->
            CheckStatus.entries.flatMap { s ->
                val r = changed.copy(status = s)
                Explainer.explain(r, lang).let { listOf(it.headline, it.footer) + it.lines }
            }
        }.joinToString(" ").lowercase()
        for (word in listOf("fault", "failure", "will fail", "broken", "damaged", "cause is")) {
            assertTrue(word !in all, "the text must not claim '$word'")
        }
    }

    @Test
    fun aFlatChangeAsksForARepeatWithTheSameGrip() {
        val flat = changed.copy(flatChange = true, notes = listOf(ChangeNote(Channel.VIBRATION, 3.0, 4.0, 8.0)))
        assertTrue(Explainer.explain(flat, Language.EN).lines.any { it.contains("same way") })
    }

    @Test
    fun aLowerThanNormalCheckSaysTheMachineMayBeSlowerOrOff() {
        val lower = changed.copy(notes = listOf(ChangeNote(Channel.VIBRATION, 21.9, 30.5, -9.0)))
        assertTrue(Explainer.explain(lower, Language.EN).lines.any { it.contains("switched off") })
    }

    @Test
    fun reportLinesIncludeTheMachineTodaysResultAndHistory() {
        val lines = Explainer.reportLines(machine(), changed, Language.EN, ZoneId.of("Asia/Kolkata"))
        assertTrue(lines.first().contains("Borewell pump"))
        assertTrue(lines.any { it.contains("Kirloskar") })
        assertTrue(lines.any { it.contains("Recent checks") })
        assertTrue(lines.last().contains("not why"))
    }

    @Test
    fun machineSurvivesAJsonRoundTrip() {
        val json = Json { encodeDefaults = true }
        val original = machine()
        val back = json.decodeFromString(Machine.serializer(), json.encodeToString(Machine.serializer(), original))
        assertEquals(original, back)
        assertEquals(2, back.vibration!!.toModel().sampleCount)
    }

    @Test
    fun repositorySavesLoadsAndDeletesAndReportsUnreadableFiles() {
        val dir = Files.createTempDirectory("kaan-repo").toFile()
        val repo = JsonFileMachineRepository(dir)
        assertEquals(0, repo.loadAll().machines.size)

        repo.save(machine())
        repo.save(machine().copy(id = "m-2", name = "Flour mill", createdAtEpochMs = 9L))
        val loaded = repo.loadAll()
        assertEquals(listOf("m-1", "m-2"), loaded.machines.map { it.id })
        assertEquals(machine(), repo.get("m-1"))

        java.io.File(dir, "broken.json").writeText("{ not json")
        val withBroken = repo.loadAll()
        assertEquals(2, withBroken.machines.size)
        assertEquals(1, withBroken.unreadableFiles.size)

        repo.delete("m-1")
        assertNull(repo.get("m-1"))
    }

    @Test
    fun idsThatCouldEscapeTheFolderAreRejected() {
        assertFailsWith<IllegalArgumentException> { machine().copy(id = "../evil") }
        val repo = JsonFileMachineRepository(Files.createTempDirectory("kaan-repo2").toFile())
        assertFailsWith<IllegalArgumentException> { repo.get("../evil") }
    }
}
