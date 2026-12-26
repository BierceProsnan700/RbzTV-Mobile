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
        val copies = MovieGrouping.copiesOf(found[0], found, { it }, { null })
        assertEquals(found.take(1), copies.same)
        assertEquals("with two years about, one without is not placed by guess", listOf("A Viagem [LEG]"), copies.unsure)
        val alone = found - "A Viagem (1980)"
        assertEquals(TitleCopies(alone.take(2)), MovieGrouping.copiesOf(alone[0], alone, { it }, { null }))
        val open = MovieGrouping.copiesOf(found[1], found, { it }, { null })
        assertEquals("its own page does not mix the two either", TitleCopies(listOf(found[1]), isDoubtful = true), open)
        val told = MovieGrouping.copiesOf(found[0], found, { it }, { null }, numberOf = { if ("1980" in it) 1 else if ("Chihiro" in it) 3 else 2 })
        assertEquals("its number places it", TitleCopies(found.take(2)), told)
    }

    @Test
    fun `sources by language, those without an answer last`() {
        val copies = TitleCopies(listOf("a [L]", "b", "c", "d"), listOf("e"))
        val groups = sourceGroups(copies, MovieName::isSubtitled, best = { if (it == "c") 3 else 1 }, without = { it == "b" })
        assertEquals(listOf("c", "d", "b"), groups[SourceGroup.DUBBED])
        assertEquals(listOf(SourceGroup.DUBBED, SourceGroup.SUBTITLED, SourceGroup.NO_YEAR), groups.keys.toList())
        assertEquals(setOf(SourceGroup.DUBBED), sourceGroups(TitleCopies(listOf("b")), MovieName::isSubtitled, { 1 }, { false }).keys)
    }

    @Test
    fun `a category without the section's name`() {
        assertEquals("Ação", shortCategoryName("Filmes | Ação"))
        assertEquals("Drama", shortCategoryName("SÉRIES - Drama"))
        assertEquals("Filmes de Natal", shortCategoryName("Filmes de Natal"))
        assertEquals("Doramas · Drama", shortCategoryName("Doramas | Drama"))
    }
}
