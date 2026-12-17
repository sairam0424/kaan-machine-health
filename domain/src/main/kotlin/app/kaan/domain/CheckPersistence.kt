package app.kaan.domain

import java.io.IOException

/** What happened when a check outcome was applied to storage. */
sealed interface PersistResult {
    /** The check became one of the machine's baseline checks and the machine was saved. */
    data class BaselineSaved(val machine: Machine, val have: Int, val need: Int) : PersistResult

    /** The check was scored and the machine, with the new record, was saved. */
    data class Scored(val machine: Machine, val record: CheckRecord) : PersistResult

    /** The recording was unusable. Nothing was written. */
    data class Rejected(val problems: List<Problem>) : PersistResult

    /** The check itself was fine but the machine could not be saved (for example the phone storage is full). */
    data class SaveFailed(val reason: String) : PersistResult
}

/** Applies the outcome of a check to storage: only a usable check is saved, and a failed save is reported, not thrown. */
object CheckPersistence {
    fun apply(repository: MachineRepository, outcome: CheckOutcome): PersistResult = when (outcome) {
        is CheckOutcome.Rejected -> PersistResult.Rejected(outcome.problems)
        is CheckOutcome.BaselineAdded ->
            save(repository, outcome.machine) ?: PersistResult.BaselineSaved(outcome.machine, outcome.have, outcome.need)
        is CheckOutcome.Scored ->
            save(repository, outcome.machine) ?: PersistResult.Scored(outcome.machine, outcome.record)
    }

    private fun save(repository: MachineRepository, machine: Machine): PersistResult.SaveFailed? = try {
        repository.save(machine)
        null
    } catch (e: IOException) {
        PersistResult.SaveFailed(e.message ?: e.javaClass.simpleName)
    }
}
