package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceHealthTest {
    private val hour = 3_600_000L
    private val now = 1_000 * hour
    private val fullHd = StreamQuality(1920, 1080)
    private val hd = StreamQuality(1280, 720)
    private val sd = StreamQuality(640, 360)

    private fun score(q: StreamQuality?, claimed: Int = 0, health: StreamHealth = StreamHealth(), chosen: Boolean = false) =
        SourceRanking.score(RankedSource(q, claimed, health, chosen), now)

    @Test
    fun `a failure leaves the list for longer each time`() {
        val once = StreamHealth().failed(now)
        assertTrue(once.isOffline(now))
        assertTrue(once.isOffline(now + hour - 1))
        assertFalse(once.isOffline(now + hour))
        // The same failure told twice counts once.
        assertEquals(once, once.failed(now + 5_000))
        val twice = once.failed(now + 2 * hour)
        assertTrue(twice.isOffline(now + 7 * hour))
        assertFalse(twice.isOffline(now + 8 * hour))
        assertFalse(StreamHealth(failures = 40, failedAt = now).isOffline(now + 72 * hour))
        // A clock put back does not hide it for ever.
        assertFalse(once.isOffline(now - hour))
    }

    @Test
    fun `watching it brings it back`() {
        assertFalse(StreamHealth().failed(now).watched(30, 0, 0).isOffline(now))
        assertTrue(StreamHealth().failed(now).watched(0, 1, 30).isOffline(now))
    }

    @Test
    fun `a few stops are not a stream that chokes`() {
        assertFalse(StreamHealth().watched(300, 2, 10).chokes)
        assertTrue(StreamHealth().watched(300, 3, 6).chokes)
        assertFalse(StreamHealth().watched(3600, 5, 20).chokes)
        assertTrue(StreamHealth().watched(3600, 5, 400).chokes)
        assertTrue(StreamHealth().watched(700, 0, 0).proven)
    }

    @Test
    fun `old trouble fades`() {
        val bad = StreamHealth().watched(3600, 30, 200)
        assertTrue(bad.chokes)
        var better = bad
        repeat(8) { better = better.watched(3600, 0, 0) }
        assertFalse(better.chokes)
    }

    @Test
    fun `the best is the finest picture that keeps playing`() {
        assertTrue(score(fullHd) > score(hd))
        assertTrue(score(hd) > score(fullHd, health = StreamHealth(600, 10, 60)))
        assertTrue(score(fullHd, health = StreamHealth(600, 10, 60)) > score(sd))
        assertTrue(score(fullHd, health = StreamHealth(900)) > score(fullHd))
        assertTrue(score(StreamQuality(1920, 1080, 60)) > score(fullHd))
    }

    @Test
    fun `a claim weighs less than a measure`() {
        assertTrue(score(fullHd) > score(null, claimed = 4))
        assertTrue(score(null, claimed = 3) > score(hd))
    }

    @Test
    fun `the user's pick leads until it chokes, and offline is last`() {
        assertTrue(score(sd, chosen = true) > score(fullHd))
        assertTrue(score(sd, health = StreamHealth(600, 10, 60), chosen = true) < score(fullHd))
        assertTrue(score(fullHd, health = StreamHealth().failed(now), chosen = true) < score(sd))
    }

    @Test
    fun `what is stored reads back`() {
        val h = StreamHealth(5, 4, 3, 2, 1_766_000_000_000)
        assertEquals(h, StreamHealth.decoded(h.encoded()))
        assertNull(StreamHealth.decoded("1;2"))
        assertNull(StreamHealth.decoded("a;b;c;d;e"))
    }
}
