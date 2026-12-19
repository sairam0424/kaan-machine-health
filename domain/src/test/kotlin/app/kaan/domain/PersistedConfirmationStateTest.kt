package app.kaan.domain

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The confirmation rule rests on three stored values: when the baseline was completed, whether a flagged check was held
 * back, and how strong the evidence was. They must survive a restart, and a machine file saved by an older build (which
 * has none of them) must still open, with its history intact.
 */
class PersistedConfirmationStateTest {

    private fun flaggedMachine() = Machine(
        id = "pump-1",
        name = "Borewell pump",
        kind = MachineKind.PUMP,
        createdAtEpochMs = 1L,
        baselineSinceEpochMs = 5_000L,
        checks = listOf(
            CheckRecord(atEpochMs = 6_000L, status = CheckStatus.WATCH, score = 1.4, awaitingConfirmation = true, evidence = EvidenceLevel.LOW),
            CheckRecord(atEpochMs = 7_000L, status = CheckStatus.CHANGED, score = 1.6, evidence = EvidenceLevel.HIGH),
        ),
    )

    @Test
    fun theBaselineTimeAndTheHeldAndEvidenceFieldsSurviveARestart() {
        val dir = Files.createTempDirectory("kaan-confirm").toFile()
        JsonFileMachineRepository(dir).save(flaggedMachine())

        val loaded = JsonFileMachineRepository(dir).get("pump-1")!!
        assertEquals(5_000L, loaded.baselineSinceEpochMs)
        assertEquals(listOf(true, false), loaded.checks.map { it.awaitingConfirmation })
        assertEquals(listOf(EvidenceLevel.LOW, EvidenceLevel.HIGH), loaded.checks.map { it.evidence })
        assertEquals(listOf(CheckStatus.WATCH, CheckStatus.CHANGED), loaded.checks.map { it.status })
    }

    @Test
    fun aMachineFileWrittenBeforeTheConfirmationRuleExistedStillOpensWithItsHistory() {
        val dir = Files.createTempDirectory("kaan-old-file").toFile()
        JsonFileMachineRepository(dir).save(flaggedMachine())
        val file = File(dir, "pump-1.json")
        val written = file.readText()
        // The new values really are in the file now, so removing them below is what an older build's file looks like.
        assertTrue("baselineSinceEpochMs" in written && "awaitingConfirmation" in written && "evidence" in written)

        val newKeys = setOf("awaitingConfirmation", "evidence")
        val old = Json.parseToJsonElement(written).jsonObject
        val stripped = JsonObject(
            old.filterKeys { it != "baselineSinceEpochMs" }.mapValues { (key, value) ->
                if (key == "checks") JsonArray(value.jsonArray.map { JsonObject(it.jsonObject.filterKeys { k -> k !in newKeys }) }) else value
            },
        )
        file.writeText(stripped.toString())

        val loaded = JsonFileMachineRepository(dir).loadAll()
        assertTrue(loaded.unreadableFiles.isEmpty(), "an older file must not be reported unreadable")
        val machine = loaded.machines.single()
        assertEquals(0L, machine.baselineSinceEpochMs)
        assertEquals(listOf(CheckStatus.WATCH, CheckStatus.CHANGED), machine.checks.map { it.status })
        assertFalse(machine.checks.any { it.awaitingConfirmation })
        assertTrue(machine.checks.all { it.evidence == null })
    }
}
