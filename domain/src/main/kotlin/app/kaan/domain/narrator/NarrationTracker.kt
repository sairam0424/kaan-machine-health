package app.kaan.domain.narrator

/**
 * Who may write the narration shown for a result. Every request gets its own token, and only the request that is still
 * working under that token may finish: an answer that arrives late, from a request that was cancelled (the user left the
 * screen) or timed out, is dropped and can never land on a newer request for the same record. Pure logic with no clock and
 * no thread; the Android service calls it on the main thread only.
 */
class NarrationTracker {
    sealed interface Slot {
        data object Idle : Slot
        data class Working(val key: Long, val token: Int) : Slot
        data class Done(val key: Long, val narration: Narration) : Slot
    }

    var slot: Slot = Slot.Idle
        private set
    private var lastToken = 0

    /** A token when a request must be started for [key]; null when one is already working or answered for that record. */
    fun begin(key: Long): Int? {
        val now = slot
        if ((now is Slot.Working && now.key == key) || (now is Slot.Done && now.key == key)) return null
        lastToken += 1
        slot = Slot.Working(key, lastToken)
        return lastToken
    }

    /** True when [result] was taken: only the request currently working under [token] may finish (also how a timeout finishes it). */
    fun finish(token: Int, result: Narration): Boolean {
        val now = slot
        if (now !is Slot.Working || now.token != token) return false
        slot = Slot.Done(now.key, result)
        return true
    }

    /** Drops a request that is still working (its late answer is then ignored); an answer already shown stays. */
    fun pause() {
        if (slot is Slot.Working) slot = Slot.Idle
    }

    fun reset() {
        slot = Slot.Idle
    }
}
