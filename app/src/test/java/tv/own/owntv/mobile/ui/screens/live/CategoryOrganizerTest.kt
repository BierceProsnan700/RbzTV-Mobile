package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.live.LiveKey

class CategoryOrganizerTest {
    private fun folder(id: Long, title: String, source: Long) = LiveCategory(LiveKey.Folder(id), title = title, sourceId = source)

    private val main = listOf(folder(1, "CANAIS: UFC FIGHT ⚡", 1), folder(2, "CANAIS: RECORD", 1), folder(3, "CANAIS: ABERTOS", 1))

    /** The main playlist has "a" to "d"; the other one repeats three of them and brings three new. */
    private val union = Union.of(
        listOf(
            Union.Rows(longArrayOf(1, 2, 3, 4), longArrayOf(1, 2, 3, 3), arrayOf("a", "b", "c", "d"), 1),
            Union.Rows(longArrayOf(11, 12, 13, 14, 15, 16), longArrayOf(10, 11, 12, 12, 12, 13), arrayOf("x", "y", "c", "d", "z", "b"), 2),
        ),
    )
    private val strip = main + folder(10, "Canais | LUTAS", 2) + folder(11, "Canais | RECORD TV", 2) + folder(12, "Canais | GLOBO", 2) + folder(14, "ATUALIZADO", 2)

    @Test
    fun `the plan tells known channels from new ones and suggests a home`() {
        val plan = CategoryOrganizer.plan(strip, 1, emptyMap(), union)
        assertEquals(listOf(AddedChannels(2, 6, 3)), plan.playlists)
        assertEquals(3, plan.playlists[0].joined)
        assertEquals(
            listOf("CANAIS: UFC FIGHT ⚡", "CANAIS: RECORD", "CANAIS: ABERTOS", null),
            plan.categories.map { it.suggestion },
        )
        assertEquals(listOf(1, 1, 1, 0), plan.categories.map { it.channels })
        assertEquals(4, plan.undecided)
    }

    @Test
    fun `a placed category says where, and a name of the user is a place too`() {
        val plan = CategoryOrganizer.plan(strip, 1, mapOf(CategoryJoin.keyOf("ATUALIZADO")!! to "Diversos"), union)
        assertEquals("Diversos", plan.categories.last().home)
        assertEquals(3, plan.undecided)
        assertEquals(true, "Diversos" in plan.homes)
    }

    @Test
    fun `nothing alike, no suggestion`() {
        assertNull(CategoryOrganizer.suggest("Canais | NOVELAS", main, emptyList()))
    }
}
