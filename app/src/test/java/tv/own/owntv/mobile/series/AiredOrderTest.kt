package tv.own.owntv.mobile.series

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiredOrderTest {

    private fun part(name: String, season: Int, numbers: IntRange) = AiredPart(name, numbers.map { EpisodePlace(season, it) })

    private fun AiredOrder.at(season: Int, number: Int) = placeOf(EpisodePlace(season, number)).let { it.season to it.number }

    @Test
    fun `one long season shown as it aired`() {
        val order = AiredOrder.of(
            listOf(part("Especiais", 0, 1..2), part("Temporada 1", 1, 1..15), part("Temporada 2", 1, 16..50), part("Temporada 3", 1, 51..100)),
            mapOf(1 to (1..100).toList()),
        )!!
        assertEquals(1 to 15, order.at(1, 15))
        assertEquals(2 to 1, order.at(1, 16))
        assertEquals(3 to 50, order.at(1, 100))
        assertEquals(0 to 2, order.at(0, 2))
        // Not in the group yet: after its last, and a season TMDB opens later after that.
        assertEquals(3 to 51, order.at(1, 101))
        assertEquals(4 to 3, order.at(2, 3))
    }

    @Test
    fun `seasons that go on counting`() {
        val right = mapOf(1 to (1..52).toList(), 2 to (53..104).toList())
        val order = AiredOrder.of(listOf(part("Arco A", 1, 1..35), AiredPart("Arco B", (36..52).map { EpisodePlace(1, it) } + (53..104).map { EpisodePlace(2, it) })), right)!!
        assertEquals(2 to 1, order.at(1, 36))
        assertEquals(2 to 18, order.at(2, 53))
        assertEquals(2 to 69, order.at(2, 104))
    }

    @Test
    fun `a group that leaves out much is not used`() {
        assertNull(AiredOrder.of(listOf(part("Season 1", 1, 1..40)), mapOf(1 to (1..100).toList())))
        assertNull(AiredOrder.of(listOf(part("Season 1", 1, 1..40), part("Season 2", 1, 61..100)), mapOf(1 to (1..100).toList())))
        // A little is added at the end.
        assertEquals(1 to 100, AiredOrder.of(listOf(part("Season 1", 1, 1..99)), mapOf(1 to (1..100).toList()))!!.at(1, 100))
    }

    @Test
    fun `a playlist that numbers a season as it aired`() {
        // TMDB has one season; "S03E04" can only be the group's.
        val order = AiredOrder.of(listOf(part("Season 1", 1, 1..40), part("Season 2", 1, 41..80), part("Season 3", 1, 81..100)), mapOf(1 to (1..100).toList()))!!
        val list = (1..100).map { NumberedEpisode(it.toLong(), 1, it) } + NumberedEpisode(200, 3, 4)
        val right = mapOf(1 to (1..100).toList())
        assertEquals(EpisodePlace(1, 84), EpisodeNumbers.moves(list, right, order)[200L])
    }

    @Test
    fun `an episode the group forgot stays beside its neighbour`() {
        val order = AiredOrder.of(listOf(part("Season 1", 1, 1..39), part("Season 2", 1, 41..80)), mapOf(1 to (1..80).toList()))!!
        assertEquals(1 to 40, order.at(1, 40))
        assertEquals(2 to 1, order.at(1, 41))
    }

    @Test
    fun `a group that ends early goes on`() {
        // TMDB's own for Boruto, read on 2026-12-26: 8 seasons up to episode 205.
        val ends = listOf(0, 26, 51, 75, 100, 126, 150, 180, 205)
        val parts = ends.zipWithNext().mapIndexed { i, (a, b) -> part("Season ${i + 1}", 1, a + 1..b) }
        val boruto = AiredOrder.of(parts, mapOf(1 to (1..293).toList()))!!
        assertEquals(8, boruto.seasons)
        assertEquals(8 to 25, boruto.at(1, 205))
        assertEquals(8 to 113, boruto.at(1, 293))
        // A later season of TMDB's, or one that aired long after, is one here too.
        val next = AiredOrder.of(listOf(part("Season 1", 1, 1..12), part("Season 2", 1, 13..24)), mapOf(1 to (1..24).toList(), 2 to (1..12).toList()))!!
        assertEquals(3 to 1, next.at(2, 1))
        val later = AiredOrder.of(listOf(part("Season 1", 1, 1..24), part("Season 2", 1, 25..47)), one, jujutsu)!!
        assertEquals(3 to 1, later.at(1, 48))
    }

    @Test
    fun `an incomplete playlist by the group`() {
        // Naruto: TMDB has 4 seasons that go on counting, the group 5 that restart.
        val naruto = mapOf(1 to (1..52).toList(), 2 to (53..104).toList(), 3 to (105..158).toList(), 4 to (159..220).toList())
        val run = naruto.flatMap { (s, numbers) -> numbers.map { EpisodePlace(s, it) } }
        val ends = listOf(0, 35, 83, 131, 179, 220)
        val order = AiredOrder.of(ends.zipWithNext().mapIndexed { i, (a, b) -> AiredPart("Season ${i + 1}", run.subList(a, b)) }, naruto)!!
        val list = run.filter { it.number % 7 != 0 }.mapIndexed { i, own -> own to order.placeOf(own).let { NumberedEpisode(i + 1L, it.season, it.number) } }
        val moves = EpisodeNumbers.moves(list.map { it.second }, naruto, order)
        list.forEach { (own, e) -> assertEquals(own, moves[e.id] ?: EpisodePlace(e.season, e.number)) }
    }

    @Test
    fun `recaps and videos are no seasons`() {
        // Solo Leveling's group has a recap in the middle of season 1.
        val recap = AiredPart("Season 1", (1..7).map { EpisodePlace(1, it) } + EpisodePlace(0, 1) + (8..12).map { EpisodePlace(1, it) })
        assertEquals(1 to 8, AiredOrder.of(listOf(recap, part("Season 2", 1, 13..25)), mapOf(1 to (1..25).toList()))!!.at(1, 8))
        assertNull(AiredOrder.ofBreaks(mapOf(1 to (1..3).toList()), (1..3).associate { EpisodePlace(1, it) to 200L * it }))
    }

    @Test
    fun `the group that says the seasons`() {
        fun pick(vararg names: Pair<String, Int>) = AiredOrder.pick(names.map { (name, n) -> AiredGroup(name, name, n) })?.name
        assertEquals("Wikipedia Seasons", pick("TVDB Order" to 1190, "Wikipedia Seasons" to 1170, "Openings Order" to 1180))
        assertEquals("TVDB Order", pick("Year Split" to 193, "TVDB Order" to 194))
        assertEquals("Season Split", pick("TVDB Order" to 420, "Specials" to 4, "Season Split" to 416))
        assertNull(pick())
    }

    /** Weekly from each first day; the days are those MyAnimeList has. */
    private fun days(vararg runs: Pair<String, IntRange>) = runs.flatMap { (first, numbers) ->
        numbers.map { EpisodePlace(1, it) to LocalDate.parse(first).toEpochDay() + 7L * (it - numbers.first) }
    }.toMap()

    private val jujutsu = days("2020-10-03" to 1..24, "2023-07-06" to 25..47, "2026-01-09" to 48..59)
    private val one = mapOf(1 to (1..59).toList())

    @Test
    fun `jujutsu kaisen without a group is cut where it stopped`() {
        val order = AiredOrder.ofBreaks(one, jujutsu)!!
        assertEquals(3, order.seasons)
        assertEquals(1 to 24, order.at(1, 24))
        assertEquals(2 to 1, order.at(1, 25))
        assertEquals(3 to 12, order.at(1, 59))
    }

    @Test
    fun `a playlist already in the seasons that aired`() {
        val order = AiredOrder.ofBreaks(one, jujutsu)!!
        // Whole or not, "S02E03" is episode 27 of TMDB's one season, and is shown as S02E03 again.
        listOf(23, 5).forEach { second ->
            val list = ((1..24).map { 1 to it } + (1..second).map { 2 to it } + (1..12).map { 3 to it }).mapIndexed { i, (s, n) -> NumberedEpisode(i + 1L, s, n) }
            val moves = EpisodeNumbers.moves(list, one, order)
            list.forEach { e -> assertEquals(e.season to e.number, order.placeOf(moves[e.id] ?: EpisodePlace(e.season, e.number)).let { it.season to it.number }) }
            assertEquals(EpisodePlace(1, 27), moves[27L])
        }
    }

    @Test
    fun `a short stop or seasons of tmdb are not cut`() {
        // Boruto stopped for 70 days in 2020.
        assertNull(AiredOrder.ofBreaks(mapOf(1 to (1..20).toList()), days("2020-02-23" to 1..10, "2020-07-05" to 11..20)))
        assertNull(AiredOrder.ofBreaks(mapOf(1 to (1..24).toList(), 2 to (1..35).toList()), jujutsu))
        assertNull(AiredOrder.ofBreaks(one, emptyMap()))
    }
}
