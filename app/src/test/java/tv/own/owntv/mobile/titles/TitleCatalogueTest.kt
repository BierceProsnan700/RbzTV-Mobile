package tv.own.owntv.mobile.titles

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.anime.AnimeGenre
import tv.own.owntv.mobile.movies.MovieGenre
import tv.own.owntv.mobile.movies.isGenre
import tv.own.owntv.mobile.series.SeriesGenre
import tv.own.owntv.mobile.ui.screens.library.MovieGrouping

class TitleCatalogueTest {
    private var last = 0

    private fun title(name: String, year: Int, mask: Int, votes: Int = 100, original: String = name) =
        KnownTitle(++last, year, mask, votes, listOf(name, original).map(TitleCatalogue::spaced).distinct())

    private fun TitleCatalogue.named(title: String, year: Int? = null) = find(TitleCatalogue.fold(title), year)

    private val catalogue = TitleCatalogue(
        listOf(
            title("Duna", 1984, 1, 4000), title("Duna", 2021, 2, 13000), title("Missão: Impossível 2", 2000, 4),
            title("Velozes & Furiosos 9", 2021, 8, original = "F9"), title("Sem data", 0, 16),
        ),
    )
    private val index = TitleIndex(catalogue, emptyMap())

    /** Which of [names] a list in this order shows. */
    private fun shown(vararg names: String): List<String> {
        val grouping = MovieGrouping(index)
        return names.filterIndexed { i, name -> grouping.shows(i + 1L, name, null) }
    }

    @Test
    fun aNameIsFoundHoweverItIsWritten() {
        assertEquals(4, catalogue.named("MISSAO IMPOSSIVEL 2")?.mask)
        assertEquals(8, catalogue.named("Velozes e Furiosos 9", 2021)?.mask)
        assertEquals(catalogue.named("Velozes e Furiosos 9"), catalogue.named("F9"))
        assertNull(catalogue.named("Missão Impossível 3"))
        assertNull(catalogue.named(""))
    }

    @Test
    fun theYearTellsARemakeApart() {
        assertEquals(TitleMatch(1, 1), catalogue.named("Duna", 1984))
        assertEquals(TitleMatch(1, 1), catalogue.named("Duna", 1985))
        assertEquals(TitleMatch(2, 2), catalogue.named("Duna", 2022))
        assertNull(catalogue.named("Duna", 2000))
        assertEquals(16, catalogue.named("Sem data", 1999)?.mask)
    }

    @Test
    fun aNameOfTwoFilmsHasGenresButNoNumber() {
        assertEquals("the better known's genres", TitleMatch(2, 0), catalogue.named("Duna"))
        assertEquals(0, index.idOf("Duna [DUB]", null))
        assertEquals(2, index.idOf("Duna (2021) [DUB]", null))
    }

    @Test
    fun aShowMayBeDatedByItsNewestSeason() {
        assertEquals(TitleMatch(4, 0), catalogue.find("missaoimpossivel2", 2006, laterYears = true))
        assertNull(catalogue.find("missaoimpossivel2", 1990, laterYears = true))
    }

    @Test
    fun aSliceIsReadAsItWasWritten() {
        val bytes = ByteArrayOutputStream().also { TitleCatalogue.write(listOf(title("Velozes & Furiosos", 2001, 2, 13000, "The Fast and the Furious")), it) }.toByteArray()
        val read = TitleCatalogue.read(ByteArrayInputStream(bytes)).single()
        assertEquals(listOf(last, 2001, 2, 13000), listOf(read.id, read.year, read.mask, read.votes))
        assertEquals(listOf("velozes e furiosos", "the fast and the furious"), read.names)
    }

    @Test
    fun copiesUnderOtherNamesAreOneFilm() {
        assertEquals(listOf("F9 (2021)"), shown("F9 (2021)", "Velozes & Furiosos 9 [DUB]", "Velozes e Furiosos 9 (2021) 4K"))
        assertEquals(listOf("Duna (1984)", "Duna (2021)"), shown("Duna (1984)", "Duna (2021)", "Duna (2021) [LEG]"))
        val found = listOf("F9", "Velozes & Furiosos 9 [L]", "Velozes & Furiosos 8")
        assertEquals(found.take(2), MovieGrouping.copiesOf("Velozes e Furiosos 9", null, found, { it }, { null }, index))
        assertEquals("the names to look for, without the word the playlist may write as &", listOf("velozes furiosos 9", "f9"), index.searchesFor(4))
    }

    @Test
    fun aSearchGivesANumberOnlyForTheVeryName() {
        val play = title("Minha Mãe é uma Peça: O Filme", 2013, 32)
        assertEquals(TitleMatch(32, 0), TitleAnswers.pick("minhamaeeumapeca", null, listOf(play)).match)
        assertEquals(TitleMatch(32, play.id), TitleAnswers.pick("minhamaeeumapecaofilme", 2013, listOf(play, title("Outro", 2013, 1))).match)
        val twins = listOf(title("Gêmeos", 2010, 1), title("Gêmeos", 2010, 2))
        assertEquals(TitleMatch(1, 0), TitleAnswers.pick("gemeos", 2010, twins).match)
        assertEquals(TitleAnswer.MISSING, TitleAnswers.pick("nada", 2010, emptyList()))
    }

    @Test
    fun aFilmIsInAllItsGenres() {
        val mask = MovieGenre.maskOf(listOf(28, 53, 10770))
        assertEquals(listOf(MovieGenre.ACTION, MovieGenre.SUSPENSE), MovieGenre.entries.filter { it.isIn(mask) })
        assertEquals(listOf(MovieGenre.OTHERS), MovieGenre.entries.filter { it.isIn(MovieGenre.maskOf(emptyList())) })
    }

    @Test
    fun aShowIsInItsGenresAndItsKind() {
        fun genres(ids: List<Int>, language: String) = SeriesGenre.entries.filter { it.isIn(SeriesGenre.maskOf(ids, language)) }
        assertEquals(listOf(SeriesGenre.CRIME, SeriesGenre.DRAMA, SeriesGenre.MYSTERY), genres(listOf(80, 18, 9648), "fr"))
        assertEquals(listOf(SeriesGenre.DRAMA, SeriesGenre.SOAPS), genres(listOf(10766, 18), "pt"))
        assertEquals(listOf(SeriesGenre.DRAMA, SeriesGenre.TURKISH), genres(listOf(18), "tr"))
        assertEquals(listOf(SeriesGenre.DRAMA, SeriesGenre.ASIAN_DRAMAS), genres(listOf(18), "ko"))
        assertEquals(listOf(SeriesGenre.REALITY), genres(listOf(10764), "ko"))
        assertEquals("an anime is in the anime categories alone", listOf(SeriesGenre.ANIME), genres(listOf(16, 10759), "ja"))
        assertEquals(listOf(SeriesGenre.OTHERS), genres(emptyList(), "en"))
    }

    @Test
    fun aGenreIsKnownByItsKey() {
        MovieGenre.entries.forEach { assertEquals(it, MovieGenre.of(it.key)) }
        SeriesGenre.shown.forEach { assertEquals(it, SeriesGenre.of(it.key)) }
        assertNull(MovieGenre.of(AnimeGenre.ACTION.key))
        assertNull(SeriesGenre.of(MovieGenre.DRAMA.key))
        assertTrue(AnimeGenre.ACTION.key.isGenre && SeriesGenre.DRAMA.key.isGenre && MovieGrouping.appliesTo(MovieGenre.ACTION.key))
        assertFalse(LiveKey.Custom("mine").isGenre || LiveKey.All.isGenre)
    }

    @Test
    fun theSlicesCoverEveryYearOnce() {
        val films = TitleSlice.movies(2026)
        val shows = TitleSlice.series(2026)
        listOf(films, shows).forEach { slices -> assertEquals(slices.size, slices.map { it.name }.toSet().size) }
        assertEquals((1915..2026).toList(), films.mapNotNull { it.query["primary_release_year"]?.toInt() }.sorted())
        assertEquals((1950..2026).toList(), shows.mapNotNull { it.query["first_air_date_year"]?.toInt() }.sorted())
        assertEquals("1915-01-01", films.mapNotNull { it.query["primary_release_date.gte"] }.min())
        assertEquals("2026-12-31", shows.mapNotNull { it.query["first_air_date.lte"] }.max())
        assertEquals(listOf("pt-2020", "world-2026", "world-2025"), films.filter { it.isRecent }.map { it.name })
        assertEquals(listOf("pt-2020", "tr-2020", "ko-2020", "soap-2020", "world-2026", "world-2025"), shows.filter { it.isRecent }.map { it.name })
    }
}
