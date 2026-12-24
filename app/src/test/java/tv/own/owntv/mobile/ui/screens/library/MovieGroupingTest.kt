package tv.own.owntv.mobile.ui.screens.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey

class MovieGroupingTest {

    /** Which of [names] a list in this order shows. */
    private fun shown(vararg names: String): List<String> {
        val grouping = MovieGrouping()
        return names.filterIndexed { i, name -> grouping.shows(i + 1L, name, null) }
    }

    @Test
    fun `copies of one film are shown once`() =
        assertEquals(listOf("A Viagem"), shown("A Viagem", "A Viagem (2010) [DUB]", "A Viagem (2010) [DUB]", "A viagem 4K [HDR]"))

    @Test
    fun `dubbed and subtitled are one film`() =
        assertEquals(
            listOf("No Gabinete de Crise do Presidente [DUB]"),
            shown("No Gabinete de Crise do Presidente [DUB]", "No Gabinete de Crise do Presidente (2021) (2021) [LEG]", "No gabinete de crise do presidente [L]", "No Gabinete de Crise do Presidente [843932]"),
        )

    @Test
    fun `a remake and a sequel stay apart`() =
        assertEquals(
            listOf("A Viagem (1980) [DUB]", "A Viagem (2010) [LEG]", "A Viagem 2 [DUB]", "[REC] [L]"),
            shown("A Viagem (1980) [DUB]", "A Viagem (2010) [LEG]", "A Viagem 2 [DUB]", "[REC] [L]"),
        )

    @Test
    fun `an answer is kept, and the user's own lists leave nothing out`() {
        val grouping = MovieGrouping()
        assertTrue(grouping.shows(1, "A Viagem", null))
        assertFalse(grouping.shows(2, "A Viagem", null))
        assertTrue(grouping.shows(1, "A Viagem", null))
        assertTrue(MovieGrouping.appliesTo(LiveKey.All))
        assertFalse(MovieGrouping.appliesTo(LiveKey.Favorites))
    }

    @Test
    fun `a title without its marks`() {
        assertEquals("14 Montanhas, 8 Mil Metros e 7 Meses", MovieName.clean("14 Montanhas, 8 Mil Metros e 7 Meses (2021) [DUB]"))
        assertEquals("137 Disparos", MovieName.clean("137 Disparos [L]"))
        assertEquals("[REC]", MovieName.clean("[REC] [Dublado]"))
        assertEquals("1964 - O Brasil Entre Armas e Livros", MovieName.clean("1964 - O Brasil Entre Armas e Livros"))
        assertEquals("(2021)", MovieName.clean("(2021)"))
        assertEquals("June", MovieName.clean("June 4K [HDR]"))
        assertEquals(2021, MovieName.year("X (2021) (2021) [LEG]"))
    }

    @Test
    fun `the language filter`() {
        val names = listOf("A [DUB]", "A [LEG]", "B", "C [L]")
        assertEquals(listOf("A [DUB]", "B"), names.filter(MovieLanguage.DUBBED::passes))
        assertEquals(listOf("A [LEG]", "C [L]"), names.filter(MovieLanguage.SUBTITLED::passes))
        assertEquals(names, names.filter(MovieLanguage.ALL::passes))
    }

    @Test
    fun `the page offers every copy, not the remake`() {
        val found = listOf("A Viagem (2010) [DUB]", "A Viagem [LEG]", "A Viagem (1980)", "A Viagem de Chihiro")
        assertEquals(found.take(2), MovieGrouping.copiesOf("A Viagem (2010) [DUB]", null, found, { it }, { null }))
    }

    @Test
    fun `a category without the section's name`() {
        assertEquals("Ação", shortCategoryName("Filmes | Ação"))
        assertEquals("Drama", shortCategoryName("SÉRIES - Drama"))
        assertEquals("Filmes de Natal", shortCategoryName("Filmes de Natal"))
        assertEquals("Doramas · Drama", shortCategoryName("Doramas | Drama"))
    }
}
