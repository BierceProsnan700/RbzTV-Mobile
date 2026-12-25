package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey

class UnionTest {
    private fun rows(vararg channels: Triple<Long, Long, String>) = Union.Rows(
        LongArray(channels.size) { channels[it].first },
        LongArray(channels.size) { channels[it].second },
        Array(channels.size) { ChannelGrouping.keyOf(channels[it].third) },
    )

    private fun folder(id: Long, source: Long) = LiveCategory(LiveKey.Folder(id), title = "$id", sourceId = source)

    private val main = rows(Triple(1, 10, "ESPN"), Triple(2, 10, "ESPN 2"), Triple(3, 11, "ESPN HD"))

    /** Category 20 has only known channels, 21 one new, 22 repeats that one. */
    private val other = rows(
        Triple(4, 20, "ESPN FHD H.265"), Triple(5, 20, "ESPN 2 HD"),
        Triple(6, 21, "ESPN"), Triple(7, 21, "Canal Novo"), Triple(8, 21, "Canal Novo HD"),
        Triple(9, 22, "Canal Novo FHD"),
    )

    @Test
    fun `another playlist adds only its new channels`() {
        val union = Union.of(listOf(main, other))
        assertEquals(setOf(4L, 5L, 6L, 9L), union.leftOut)
        assertEquals(setOf(20L, 22L), union.emptied)
        assertFalse(union.shows(folder(20, 2)))
        assertTrue(union.shows(folder(21, 2)))
        assertTrue(union.shows(LiveCategory(LiveKey.Favorites)))
        assertEquals(1, union.counts?.of(21))
    }

    @Test
    fun `the main playlist stays as it is, and either can lead`() {
        assertTrue(Union.of(listOf(main)).leftOut.isEmpty())
        val turned = Union.of(listOf(other, main))
        assertEquals(setOf(1L, 2L, 3L), turned.leftOut)
        assertEquals(setOf(10L, 11L), turned.emptied)
        assertEquals(listOf(3L, 1L, 2L), MainPlaylist.lead(listOf(1, 2, 3), 3))
        assertEquals(listOf(1L, 2L), MainPlaylist.lead(listOf(1, 2), 9))
    }

    @Test
    fun `a channel left out is looked for where its copy is listed`() {
        val union = Union.of(listOf(main, other))
        fun channel(id: Long, category: Long, name: String) =
            ChannelEntity(id = id, sourceId = 2, categoryId = category, name = name, streamUrl = "http://x/$id", remoteId = "$id")
        assertEquals(10L, union.folderOf(channel(4, 20, "ESPN FHD H.265")))
        assertEquals(21L, union.folderOf(channel(7, 21, "Canal Novo")))
    }

    @Test
    fun `a channel without a category or a telling name is never lost`() {
        val union = Union.of(listOf(main, rows(Triple(30, 40, "HD"), Triple(31, Union.NONE, "Sem Categoria"))))
        assertTrue(union.leftOut.isEmpty())
        assertTrue(union.emptied.isEmpty())
    }
}
