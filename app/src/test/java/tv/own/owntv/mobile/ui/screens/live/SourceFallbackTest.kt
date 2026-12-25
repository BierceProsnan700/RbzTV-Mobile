package tv.own.owntv.mobile.ui.screens.live

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceFallbackTest {

    private val copies = (1L..12L).map { SourceCandidate(it, "http://s$it.example/live/$it.ts") }

    private fun failing(id: Long, why: SourceFailure = SourceFailure.LINK) = FailingSource(id, copies.first { it.id == id }.url, why)

    @Test
    fun `each copy is tried once, best first, and ten hops are the end`() {
        val fallback = SourceFallback()
        fallback.picked(1)
        val order = generateSequence(1L) { fallback.next(failing(it), copies) }.toList()
        assertEquals((1L..11L).toList(), order)
        fallback.picked(5)
        assertEquals(1L, fallback.next(failing(5), copies))
    }

    @Test
    fun `a channel with one copy stays on its error`() {
        val fallback = SourceFallback()
        fallback.picked(1)
        assertNull(fallback.next(failing(1), copies.take(1)))
        // The same link listed twice is not another copy.
        assertNull(fallback.next(failing(1), listOf(copies[0], SourceCandidate(9, copies[0].url))))
    }

    @Test
    fun `a refused account skips the server's other links`() {
        val list = listOf(
            SourceCandidate(1, "http://user:pass@one.example:80/live/1.ts"),
            SourceCandidate(2, "http://ONE.example/live/2.ts"),
            SourceCandidate(3, "https://two.example/3.m3u8?token=a/b"),
        )
        val refused = FailingSource(1, list[0].url, SourceFailure.SERVER)
        assertEquals(3L, SourceFallback().next(refused, list))
        // A dead link alone leaves the server's others in, once no other server is left.
        assertEquals(3L, SourceFallback().next(refused.copy(why = SourceFailure.LINK), list))
        assertEquals(2L, SourceFallback().next(refused.copy(why = SourceFailure.LINK), list.take(2)))
    }

    @Test
    fun `a server that failed waits behind the others`() {
        val list = listOf("one", "one", "two", "one", "two").mapIndexed { i, host -> SourceCandidate(i + 1L, "http://$host.example/$i.ts") }
        val fallback = SourceFallback()
        fallback.picked(1)
        val order = generateSequence(1L) { id -> fallback.next(FailingSource(id, list.first { it.id == id }.url, SourceFailure.LINK), list) }.toList()
        assertEquals(listOf(1L, 3L, 2L, 5L, 4L), order)
    }

    @Test
    fun `a server that refused the account is not asked again`() {
        val list = listOf("one", "two", "one", "two").mapIndexed { i, host -> SourceCandidate(i + 1L, "http://$host.example/$i.ts") }
        val fallback = SourceFallback()
        assertEquals(2L, fallback.next(FailingSource(1, list[0].url, SourceFailure.SERVER), list))
        assertEquals(4L, fallback.next(FailingSource(2, list[1].url, SourceFailure.LINK), list))
        assertNull(fallback.next(FailingSource(4, list[3].url, SourceFailure.LINK), list))
    }

    /** A stand-in for the player: [broken] copies fail a moment after opening. */
    private class FakePlayer(val broken: Set<Long>, private val url: (Long) -> String, private val why: SourceFailure = SourceFailure.LINK) {
        val failures = MutableStateFlow<FailingSource?>(null)
        val opened = mutableListOf<Long>()
        var playing = false

        suspend fun open(id: Long) {
            opened += id
            playing = false
            failures.value = null
            delay(10)
            if (id in broken) failures.value = FailingSource(id, url(id), why) else playing = true
        }
    }

    private fun play(player: FakePlayer, first: Long, forMs: Long, during: suspend (SourceFallback) -> Unit = {}): SourceFallback = runBlocking {
        val fallback = SourceFallback(settleMs = 20, healthyMs = 150, startMs = 100)
        val follow = launch {
            fallback.follow(player.failures, { player.playing }) { failing ->
                val next = fallback.next(failing, copies) ?: return@follow false
                this@runBlocking.launch { player.open(next) }
                true
            }
        }
        fallback.picked(first)
        player.open(first)
        during(fallback)
        delay(forMs)
        follow.cancelAndJoin()
        fallback
    }

    @Test
    fun `two dead copies lead to the third, and the wait ends`() {
        val player = FakePlayer(setOf(1, 2), { copies[(it - 1).toInt()].url })
        val fallback = play(player, 1, 400)
        assertEquals(listOf(1L, 2L, 3L), player.opened)
        assertTrue(player.playing)
        assertFalse(fallback.switching.value)
    }

    @Test
    fun `with every copy dead it stops knocking and shows the error`() {
        val player = FakePlayer((1L..12L).toSet(), { copies[(it - 1).toInt()].url })
        val fallback = play(player, 1, 1_200)
        assertEquals((1L..11L).toList(), player.opened)
        assertFalse(fallback.switching.value)
    }

    @Test
    fun `no internet changes nothing`() {
        val player = FakePlayer(setOf(1), { copies[(it - 1).toInt()].url }, SourceFailure.DEVICE)
        val fallback = play(player, 1, 200)
        assertEquals(listOf(1L), player.opened)
        assertFalse(fallback.switching.value)
    }

    @Test
    fun `an error the player clears by itself is left alone`() {
        val player = FakePlayer(emptySet(), { copies[(it - 1).toInt()].url })
        play(player, 1, 200) {
            delay(20)
            player.failures.value = failing(1)
            delay(5)
            player.failures.value = null
        }
        assertEquals(listOf(1L), player.opened)
    }

    @Test
    fun `a copy that has played for a while gives the others another chance`() {
        val player = FakePlayer(setOf(1), { copies[(it - 1).toInt()].url })
        val fallback = play(player, 1, 400)
        assertEquals(listOf(1L, 2L), player.opened)
        assertEquals(1L, fallback.next(failing(2), copies))
    }
}
