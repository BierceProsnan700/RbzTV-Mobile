package tv.own.owntv.mobile.movies

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.mobile.anime.AnimeGenre
import tv.own.owntv.mobile.anime.GenreCatalogue
import tv.own.owntv.mobile.ui.screens.library.MovieGrouping

class MovieCatalogueTest {
    private fun movie(title: String, year: Int, mask: Int, votes: Int = 100) =
        NamedMovie(GenreCatalogue.hash(MovieCatalogue.fold(title)), year, mask, votes)

    private fun MovieCatalogue.named(title: String, year: Int? = null) = find(MovieCatalogue.fold(title), year)

    private val catalogue = MovieCatalogue(
        listOf(movie("Duna", 1984, 1, 4000), movie("Duna", 2021, 2, 13000), movie("Missão: Impossível 2", 2000, 4), movie("Velozes & Furiosos", 2001, 8), movie("Sem data", 0, 16)),
    )

    @Test
    fun aNameIsFoundHoweverItIsWritten() {
        assertEquals(4, catalogue.named("MISSAO IMPOSSIVEL 2"))
        assertEquals(8, catalogue.named("Velozes e Furiosos", 2001))
        assertNull(catalogue.named("Missão Impossível 3"))
        assertNull(catalogue.named(""))
    }

    @Test
    fun theYearTellsARemakeApart() {
        assertEquals(1, catalogue.named("Duna", 1984))
        assertEquals(1, catalogue.named("Duna", 1985))
        assertEquals(2, catalogue.named("Duna", 2022))
        assertNull(catalogue.named("Duna", 2000))
        assertEquals("without a year, the better known", 2, catalogue.named("Duna"))
        assertEquals(16, catalogue.named("Sem data", 1999))
    }

    @Test
    fun aSliceIsReadAsItWasWritten() {
        val bytes = ByteArrayOutputStream().also { MovieCatalogue.write(listOf(movie("Duna", 2021, 2, 13000)), it) }.toByteArray()
        val read = MovieCatalogue.read(ByteArrayInputStream(bytes)).single()
        assertEquals(listOf(2021, 2, 13000), listOf(read.year, read.mask, read.votes))
        assertEquals(2, MovieCatalogue(listOf(read)).named("duna", 2021))
    }

    @Test
    fun aFilmIsInAllItsGenres() {
        val mask = MovieGenre.maskOf(listOf(28, 53, 10770))
        assertEquals(listOf(MovieGenre.ACTION, MovieGenre.SUSPENSE), MovieGenre.entries.filter { it.isIn(mask) })
        assertEquals(listOf(MovieGenre.OTHERS), MovieGenre.entries.filter { it.isIn(MovieGenre.maskOf(emptyList())) })
    }

    @Test
    fun aGenreIsKnownByItsKey() {
        MovieGenre.entries.forEach { assertEquals(it, MovieGenre.of(it.key)) }
        assertNull(MovieGenre.of(AnimeGenre.ACTION.key))
        assertTrue(AnimeGenre.ACTION.key.isGenre && MovieGrouping.appliesTo(MovieGenre.ACTION.key))
        assertFalse(LiveKey.Custom("mine").isGenre || LiveKey.All.isGenre)
    }

    @Test
    fun theSlicesCoverEveryYearOnce() {
        val slices = MovieSlice.all(2026)
        assertEquals(slices.size, slices.map { it.name }.toSet().size)
        assertEquals((1915..2026).toList(), slices.mapNotNull { it.query["primary_release_year"]?.toInt() }.sorted())
        assertEquals("1915-01-01", slices.mapNotNull { it.query["primary_release_date.gte"] }.min())
        assertEquals("2026-12-31", slices.mapNotNull { it.query["primary_release_date.lte"] }.max())
        assertEquals(listOf("pt-2020", "world-2026", "world-2025"), slices.filter { it.isRecent }.map { it.name })
    }
}
