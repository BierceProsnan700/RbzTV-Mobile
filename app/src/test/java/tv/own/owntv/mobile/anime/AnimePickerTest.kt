package tv.own.owntv.mobile.anime

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimePickerTest {
    private fun day(date: String) = LocalDate.parse(date).toEpochDay()

    private fun anime(id: Int, from: String, to: String?, vararg titles: String, type: String = "TV", episodes: Int? = null) =
        MalAnime(id, titles.toList(), type, day(from), to?.let(::day), to == null, episodes, 8.0, id)

    private val naruto = anime(20, "2002-10-03", "2007-02-08", "Naruto", "NARUTO -ナルト-", episodes = 220)
    private val shippuden = anime(1735, "2007-02-15", "2017-03-23", "Naruto: Shippuuden", "Naruto Shippuden", "ナルト 疾風伝", episodes = 500)
    private val hunterOld = anime(136, "1999-10-16", "2001-03-31", "Hunter x Hunter", "HUNTER×HUNTER")
    private val hunterNew = anime(11061, "2011-10-02", "2014-09-24", "Hunter x Hunter (2011)", "Hunter x Hunter", "HUNTER×HUNTER（ハンター×ハンター）")
    private val slayer = anime(38000, "2019-04-06", "2019-09-28", "Kimetsu no Yaiba", "鬼滅の刃", "Demon Slayer: Kimetsu no Yaiba")
    private val slayerTwo = anime(47778, "2021-12-05", "2022-02-13", "Kimetsu no Yaiba: Yuukaku-hen", "鬼滅の刃 遊郭編")

    @Test
    fun `what counts as anime`() {
        assertTrue(AnimePicker.isAnime("ja", listOf("Animação", "Drama"), null))
        assertTrue(AnimePicker.isAnime(null, emptyList(), "Séries | Animes"))
        assertFalse(AnimePicker.isAnime("ja", listOf("Drama"), "Netflix"))
        assertFalse(AnimePicker.isAnime("en", listOf("Animação"), "Animação"))
    }

    @Test
    fun `the entry is the one of that name and year`() {
        assertEquals(20, AnimePicker.base(listOf("Naruto"), 2002, listOf(shippuden, naruto))?.id)
        assertEquals(11061, AnimePicker.base(listOf("Hunter x Hunter"), 2011, listOf(hunterOld, hunterNew))?.id)
        assertEquals(136, AnimePicker.base(listOf("Hunter x Hunter"), 1999, listOf(hunterOld, hunterNew))?.id)
        assertEquals(38000, AnimePicker.base(listOf("Demon Slayer"), 2019, listOf(slayerTwo, slayer))?.id)
        assertEquals(38000, AnimePicker.base(listOf("Matador de Demônios", "鬼滅の刃"), 2019, listOf(slayerTwo, slayer))?.id)
    }

    @Test
    fun `a Japanese name counts without its reading`() {
        val saint = anime(1254, "1986-10-11", "1989-04-01", "Saint Seiya", "聖闘士星矢(セイントセイヤ)")
        assertEquals(1254, AnimePicker.base(listOf("Os Cavaleiros do Zodíaco", "聖闘士星矢"), 1986, listOf(saint))?.id)
    }

    @Test
    fun `no entry rather than another show's`() {
        assertNull(AnimePicker.base(listOf("Hunter x Hunter"), null, listOf(hunterOld, hunterNew)))
        assertNull(AnimePicker.base(listOf("Naruto"), 2020, listOf(naruto, shippuden)))
        assertNull(AnimePicker.base(listOf("Boruto"), 2017, listOf(naruto, shippuden)))
    }

    @Test
    fun `a later season is the entry that aired then`() {
        val pool = listOf(slayer, slayerTwo, naruto)
        assertEquals(listOf(47778), AnimePicker.seasons(slayer, pool, listOf(day("2021-12-05"), day("2021-12-12"))).map { it.id })
        assertEquals(listOf(38000), AnimePicker.seasons(slayer, pool, listOf(day("2019-04-06"))).map { it.id })
        assertEquals(emptyList<Int>(), AnimePicker.seasons(slayer, pool, listOf(day("2005-01-01"))).map { it.id })
    }

    @Test
    fun `episodes are joined by the day they aired`() {
        val mal = listOf(
            MalEpisode(26, day("2003-04-02"), filler = true, recap = true),
            MalEpisode(27, day("2003-04-09"), filler = false, recap = false),
            MalEpisode(101, day("2004-09-15"), filler = true, recap = false),
            MalEpisode(102, day("2004-09-22"), filler = false, recap = true),
            MalEpisode(103, day("2004-09-22"), filler = true, recap = false),
        )
        val listed = listOf(
            ListedEpisode(1, 2, 1, day("2003-04-09")),
            ListedEpisode(2, 2, 2, day("2004-09-14")),
            ListedEpisode(3, 2, 3, day("2004-09-22")),
            ListedEpisode(4, 2, 4, day("2004-09-22")),
            ListedEpisode(5, 2, 26, null),
        )
        val marks = mapOf(2L to AnimeMark.FILLER, 3L to AnimeMark.RECAP, 4L to AnimeMark.FILLER)
        assertEquals(marks, AnimePicker.marks(listed, mal, byNumber = false))
        assertEquals(marks + (5L to AnimeMark.FILLER), AnimePicker.marks(listed, mal, byNumber = true))
        // One of a day's two episodes could be either.
        assertEquals(emptyMap<Long, AnimeMark>(), AnimePicker.marks(listOf(listed[2]), mal, byNumber = false))
    }

    @Test
    fun `numbers count only when the show runs on from season to season`() {
        val running = listOf(ListedEpisode(1, 1, 1, null), ListedEpisode(2, 2, 53, null))
        assertTrue(AnimePicker.sameNumbers(running, naruto))
        assertFalse(AnimePicker.sameNumbers(running + ListedEpisode(3, 2, 1, null), naruto))
        assertFalse(AnimePicker.sameNumbers(listOf(ListedEpisode(1, 1, 300, null)), naruto))
    }
}
