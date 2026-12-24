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
    fun `the subtitled copy keeps its place`() =
        assertEquals(listOf("A Viagem [L]", "A Viagem (2010) [DUB]"), shown("A Viagem [L]", "A Viagem (2010) [DUB]", "A Viagem (2010) [LEG]"))

    @Test
    fun `a remake and a sequel stay apart`() =
        assertEquals(
            listOf("A Viagem (1980) [DUB]", "A Viagem (2010) [DUB]", "A Viagem 2 [DUB]"),
            shown("A Viagem (1980) [DUB]", "A Viagem (2010) [DUB]", "A Viagem 2 [DUB]"),
        )

    @Test
    fun `an answer is kept, and a search leaves nothing out`() {
        val grouping = MovieGrouping()
        assertTrue(grouping.shows(1, "A Viagem", null))
        assertFalse(grouping.shows(2, "A Viagem", null))
        assertTrue(grouping.shows(1, "A Viagem", null))
        assertFalse(MovieGrouping.appliesTo(LiveKey.All, "viagem"))
    }
}
