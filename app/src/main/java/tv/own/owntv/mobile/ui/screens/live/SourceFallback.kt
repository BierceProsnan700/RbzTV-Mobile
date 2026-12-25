package tv.own.owntv.mobile.ui.screens.live

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest

/** One copy of a channel, as far as choosing the next one goes. */
internal data class SourceCandidate(val id: Long, val url: String)

/** Why a channel stopped, as far as trying another copy goes. */
internal enum class SourceFailure {
    /** This link does not play; any other copy may. */
    LINK,

    /** The server refuses the account or its number of connections: its other links would be refused too. */
    SERVER,

    /** Nothing another copy would change: no internet, no free decoder on the phone. */
    DEVICE,
}

/** The channel that stopped and why; null in the flow while nothing has failed. */
internal data class FailingSource(val channelId: Long, val url: String, val why: SourceFailure)

/**
 * Goes to the next copy of a channel when the one playing gives up — the hop the Sources button makes by hand.
 *
 * Each copy is tried once, [MAX_HOPS] of them at most, so a playlist that is down is not knocked on without
 * end; one on a server that has just failed waits behind those on servers that have not. The count starts over when the user picks a channel, and once a copy has played for [healthyMs]. An
 * error is given [settleMs] first: the player's own second engine often clears it.
 */
internal class SourceFallback(
    private val settleMs: Long = 1_500L,
    private val healthyMs: Long = 30_000L,
    private val startMs: Long = 10_000L,
) {
    private val tried = LinkedHashSet<Long>()
    private val failedAt = HashMap<String, Int>()
    private val refusing = HashSet<String>()

    private val _switching = MutableStateFlow(false)

    /** Between a failure and the next copy starting: the screen shows the wait, not the error. */
    val switching: StateFlow<Boolean> = _switching

    /** The user chose [channelId]: whatever failed before is forgotten. */
    fun picked(channelId: Long) {
        forget()
        tried += channelId
        _switching.value = false
    }

    private fun forget() {
        tried.clear()
        failedAt.clear()
        refusing.clear()
    }

    /** The copy to try after [failing], best first as [candidates] come, or null when there is none left. */
    fun next(failing: FailingSource, candidates: List<SourceCandidate>): Long? {
        tried += failing.channelId
        if (failing.why == SourceFailure.DEVICE || tried.size > MAX_HOPS) return null
        val host = hostOf(failing.url)
        failedAt[host] = (failedAt[host] ?: 0) + 1
        if (failing.why == SourceFailure.SERVER) refusing += host
        // The first of the least failed: within a server the order given stands.
        return candidates.filter { c -> c.id !in tried && c.url != failing.url && hostOf(c.url) !in refusing }
            .minByOrNull { failedAt[hostOf(it.url)] ?: 0 }?.id
    }

    /**
     * Follows [failures] for as long as the caller lives. [hop] finds and opens the next copy, false when it
     * could not; [playing] says whether a picture is really moving.
     */
    suspend fun follow(failures: Flow<FailingSource?>, playing: () -> Boolean, hop: suspend (FailingSource) -> Boolean) {
        failures.collectLatest { failing ->
            if (failing == null) {
                _switching.value = false
                delay(healthyMs)
                // Checked again: a spinner that never ends is not a copy that works.
                while (!playing()) delay(healthyMs)
                forget()
                return@collectLatest
            }
            if (failing.why == SourceFailure.DEVICE || tried.size > MAX_HOPS) {
                _switching.value = false
                return@collectLatest
            }
            _switching.value = true
            delay(settleMs)
            // The next copy starting ends this wait from outside; one that never starts must not leave it up.
            if (hop(failing)) delay(startMs)
            _switching.value = false
        }
    }

    companion object {
        const val MAX_HOPS = 10

        /** "http://user:pass@server:80/live/1.ts" → "server"; the text itself when it is no address. */
        fun hostOf(url: String): String =
            url.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@').substringBefore(':').lowercase()
    }
}
