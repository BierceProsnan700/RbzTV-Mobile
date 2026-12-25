package tv.own.owntv.mobile.ui.screens.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.model.MediaType

class EpisodeGroupingTest {
    private fun ep(id: Long, season: Int, number: Int, name: String, plot: String? = null, series: Long = 1) =
        EpisodeEntity(id = id, seriesId = series, seasonNumber = season, episodeNumber = number, name = name, plot = plot, streamUrl = "http://x/$id")

    /** As a playlist lists them: E1 dubbed twice and subtitled, E2 dubbed, E3 only subtitled. */
    private val show = listOf(
        ep(1, 1, 1, "Show 100 (2016) S01 E01 [DUB]"),
        ep(2, 1, 1, "Show 100 (2016) S01 E01 [DUB]"),
        ep(3, 1, 1, "Show 100 (2016) S01 E01 [LEG]", plot = "A story"),
        ep(4, 1, 2, "Show 100 (2016) S01 E02 [DUB]"),
        ep(5, 1, 3, "Show 100 (2016) S01 E03 [LEG]"),
        ep(6, 0, 1, "Show 100 S00E01"),
        ep(7, 2, 1, "Show 100 S02E01"),
    )

    @Test
    fun `one row an episode, in the chosen language, with what any copy knows`() {
        val dubbed = EpisodeGrouping.group(show, subtitled = false)
        assertEquals(listOf(1L, 4L, 5L, 7L, 6L), dubbed.map { it.episode.id })
        assertEquals(listOf(1L, 2L, 3L), dubbed.first().copies.map { it.id })
        assertEquals("A story", dubbed.first().episode.plot)
        assertEquals(listOf(3L, 4L, 5L, 7L, 6L), EpisodeGrouping.group(show, subtitled = true).map { it.episode.id })
    }

    @Test
    fun `a show filed as subtitled marks its episodes`() {
        val two = listOf(ep(1, 1, 1, "S01E01"), ep(2, 1, 1, "S01E01", series = 2))
        val names = mapOf(1L to "Show", 2L to "Show [L]")
        assertEquals(2L, EpisodeGrouping.group(two, subtitled = true) { names.getValue(it) }.single().episode.id)
    }

    @Test
    fun `the next episode is never the same one`() {
        assertEquals(listOf(2L, 4L, 5L, 7L, 6L), EpisodeGrouping.queue(show, emptyList(), show[1]) { "Show 100" }.map { it.id })
        assertEquals(listOf(3L, 4L, 5L, 7L, 6L), EpisodeGrouping.queue(show, emptyList(), show[2]) { "Show 100" }.map { it.id })
    }

    @Test
    fun `an episode only another playlist has plays from there`() {
        val own = listOf(ep(1, 1, 1, "S01E01"), ep(2, 1, 2, "S01E02"))
        val others = listOf(ep(11, 1, 1, "S01E01", series = 2), ep(12, 1, 2, "S01E02", series = 2), ep(13, 1, 3, "S01E03", series = 2))
        assertEquals(listOf(1L, 2L, 13L), EpisodeGrouping.queue(own, others, own[0]) { "Show" }.map { it.id })
        assertEquals(listOf(11L, 12L, 13L), EpisodeGrouping.queue(others, own, others[0]) { "Show" }.map { it.id })
    }

    @Test
    fun `the other copies of an episode speak its language`() {
        assertEquals(listOf(2L), EpisodeGrouping.otherCopies(show, show[0]) { "Show 100" }.map { it.id })
        assertEquals(emptyList<Long>(), EpisodeGrouping.otherCopies(show, show[2]) { "Show 100" }.map { it.id })
    }

    @Test
    fun `progress is the episode's, whichever copy was watched`() {
        val groups = EpisodeGrouping.group(show, subtitled = false)
        fun at(id: Long, position: Long, time: Long) = PlaybackProgressEntity(profileId = 1, mediaType = MediaType.EPISODE, itemId = id, positionMs = position, durationMs = 100, updatedAt = time)
        val progress = EpisodeGrouping.progress(groups, listOf(at(1, 10, 1), at(3, 60, 2), at(5, 5, 1)))
        assertEquals(setOf(1L, 5L), progress.keys)
        assertEquals(60L, progress.getValue(1).positionMs)
        assertEquals(1L, progress.getValue(1).itemId)
    }

    @Test
    fun `a mark is no title`() {
        assertNull(EpisodeGrouping.title(show.take(3), "Show 100 (2016)", "Show 100"))
        assertNull(EpisodeGrouping.title(show.take(3), "Show 100", "Show 100"))
        assertEquals("O começo", EpisodeGrouping.title(listOf(ep(1, 1, 1, "Show S01E01 [DUB]"), ep(2, 1, 1, "Show S01E01 - O começo [LEG]")), "Show", "Show"))
    }

    @Test
    fun `episodes without a number stay apart`() =
        assertEquals(2, EpisodeGrouping.group(listOf(ep(1, 1, 0, "Making of"), ep(2, 1, 0, "Entrevista")), subtitled = false).size)
}
