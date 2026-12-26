package tv.own.owntv.mobile.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeNumbersTest {

    private fun list(vararg seasons: Pair<Int, Iterable<Int>>): List<NumberedEpisode> =
        seasons.flatMap { (s, numbers) -> numbers.map { s to it } }.mapIndexed { i, (s, n) -> NumberedEpisode(i + 1L, s, n) }

    private fun strange(episodes: List<NumberedEpisode>) =
        EpisodeNumbers.isStrange(episodes.groupBy({ it.season }, { it.number }).mapValues { it.value.toSet() })

    /** Season x number to where it went. */
    private fun moves(episodes: List<NumberedEpisode>, right: Map<Int, List<Int>>): Map<Pair<Int, Int>, Pair<Int, Int>> {
        val byId = episodes.associateBy { it.id }
        return EpisodeNumbers.moves(episodes, right).map { (id, to) -> byId.getValue(id).let { it.season to it.number } to (to.season to to.number) }.toMap()
    }

    private fun seasons(vararg counts: Int) = counts.withIndex().associate { (i, n) -> i + 1 to (1..n).toList() }

    @Test
    fun `boruto becomes its one season`() {
        val boruto = list(1 to 1..293, 2 to 28..40, 26 to listOf(28, 29) + (287..293))
        assertTrue(strange(boruto))
        val moved = moves(boruto, seasons(293))
        assertEquals(1 to 287, moved[26 to 287])
        assertEquals(1 to 293, moved[26 to 293])
        val (season, number) = moved.getValue(26 to 28)
        assertTrue(EpisodeNumbers.isSetAside(season, number))
        assertTrue(moved.keys.none { it.first == 1 })
    }

    @Test
    fun `one long season is cut where tmdb cuts it`() {
        // Naruto Shippuden's first seasons.
        val moved = moves(list(1 to 1..88), seasons(32, 21, 18, 17))
        assertEquals(2 to 1, moved[1 to 33])
        assertEquals(4 to 17, moved[1 to 88])
        assertFalse(1 to 32 in moved)
    }

    @Test
    fun `a count that runs through the seasons`() {
        val counted = list(1 to 1..25, 2 to 26..50, 3 to 51..63)
        assertTrue(strange(counted))
        val moved = moves(counted, seasons(25, 25, 13))
        assertEquals(2 to 1, moved[2 to 26])
        assertEquals(3 to 13, moved[3 to 63])
        // Season 2 of 30 has a 26 of its own, but the count says otherwise.
        assertEquals(2 to 1, moves(list(1 to 1..25, 2 to 26..50), seasons(25, 30))[2 to 26])
    }

    @Test
    fun `tmdb counts through and the playlist restarts`() {
        val naruto = mapOf(1 to (1..52).toList(), 2 to (53..104).toList(), 3 to (105..158).toList(), 4 to (159..220).toList())
        val moved = moves(list(1 to 1..52, 2 to 1..52, 3 to 1..54, 4 to 1..62), naruto)
        assertEquals(2 to 53, moved[2 to 1])
        assertEquals(4 to 220, moved[4 to 62])
    }

    @Test
    fun `seasons that do not exist leave a complete show`() {
        val right = mapOf(1 to (1..52).toList(), 2 to (53..104).toList(), 3 to (105..158).toList(), 4 to (159..220).toList())
        val whole = arrayOf<Pair<Int, Iterable<Int>>>(1 to 1..52, 2 to 53..104, 3 to 105..158, 4 to 159..220)
        // Naruto with 9 episodes more in seasons 5 to 7.
        val moved = moves(list(*whole, 5 to 14..22, 6 to 1..9, 7 to 1..9), right)
        assertEquals(27, moved.size)
        assertTrue(moved.values.all { (s, n) -> EpisodeNumbers.isSetAside(s, n) })
        // One that TMDB may only not have yet stays, and so does everything of a show with much missing.
        assertEquals(emptyMap<Any, Any>(), moves(list(*whole, 5 to 1..9), right))
        assertEquals(emptyMap<Any, Any>(), moves(list(1 to 1..52, 2 to 53..104, 3 to 105..150, 5 to 14..22), right))
    }

    @Test
    fun `the same show cut into other seasons`() {
        val moved = moves(list(1 to 1..40, 2 to 1..24), seasons(20, 20, 24))
        assertEquals(2 to 1, moved[1 to 21])
        assertEquals(3 to 1, moved[2 to 1])
    }

    @Test
    fun `right numbers and other shows stay`() {
        assertFalse(strange(list(1 to 1..24, 2 to 1..12)))
        assertEquals(emptyMap<Any, Any>(), moves(list(1 to 1..50, 2 to 1..50), seasons(50, 50)))
        // TMDB found a short show of the same name.
        assertEquals(emptyMap<Any, Any>(), moves(list(1 to 1..12, 2 to 1..12, 4 to 1..12), seasons(12)))
        // An episode TMDB does not have yet stays where it is.
        assertEquals(emptyMap<Any, Any>(), moves(list(1 to 1..40, 2 to 1..12), seasons(40, 10)))
    }

    @Test
    fun `corrected twice is corrected once`() {
        val right = seasons(293)
        val list = list(1 to 1..293, 26 to listOf(28) + (287..293))
        val once = EpisodeNumbers.moves(list, right)
        val after = list.map { e -> once[e.id]?.let { e.copy(season = it.season, number = it.number) } ?: e }
        assertEquals(emptyMap<Any, Any>(), EpisodeNumbers.moves(after, right))
    }
}
