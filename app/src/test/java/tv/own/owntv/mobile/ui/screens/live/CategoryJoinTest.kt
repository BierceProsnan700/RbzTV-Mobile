package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.live.LiveKey

class CategoryJoinTest {
    private fun folder(id: Long, title: String, source: Long, locked: Boolean = false) =
        LiveCategory(LiveKey.Folder(id), title = title, sourceId = source, locked = locked)

    @Test
    fun `one name written by different playlists is one category`() {
        val keys = listOf("CANAIS: ESPN ⚽", "Canais | ESPN", "ESPN FHD H.265", "⚽ TV ao vivo - Espn", "BR| ESPN").map(CategoryJoin::keyOf)
        assertEquals(keys.toString(), 1, keys.toSet().size)
        assertEquals(CategoryJoin.keyOf("CANAIS: NOTÍCIAS 📰"), CategoryJoin.keyOf("Noticia"))
        assertEquals(CategoryJoin.keyOf("4K"), CategoryJoin.keyOf("canais | 4K"))
    }

    @Test
    fun `other names stay apart`() {
        assertNotEquals(CategoryJoin.keyOf("CANAIS: ESPN"), CategoryJoin.keyOf("CANAIS: ESPORTES"))
        assertNotEquals(CategoryJoin.keyOf("ESPORTES | PREMIERE"), CategoryJoin.keyOf("PREMIERE"))
        assertNotEquals(CategoryJoin.keyOf("PT| Esportes"), CategoryJoin.keyOf("Esportes"))
        assertNotEquals(CategoryJoin.keyOf("4K"), CategoryJoin.keyOf("FHD"))
    }

    @Test
    fun `the first folder stands for the others, and a locked one stays by itself`() {
        val all = LiveCategory(LiveKey.All, builtIn = LiveCategory.BuiltIn.ALL)
        val strip = CategoryJoin.join(
            listOf(all, folder(1, "CANAIS: ESPN ⚽", 1), folder(2, "Filmes", 1), folder(3, "ESPN", 2), folder(4, "Filmes", 2, locked = true), folder(5, "espn", 1)),
        )
        assertEquals(listOf(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(2), LiveKey.Folder(4)), strip.map { it.key })
        assertEquals(listOf(3L, 5L), strip[1].also)
        assertNull(strip[1].sourceId)
        assertEquals(1L, strip[2].sourceId)
        assertEquals(LiveKey.Folder(1), strip.showing(LiveKey.Folder(5))?.key)
        assertNull(strip.showing(LiveKey.Folder(9)))
    }

    @Test
    fun `a rule puts a category under the one it was joined to, whatever the order`() {
        val strip = listOf(folder(3, "Canais | LUTAS", 2), folder(1, "CANAIS: UFC FIGHT ⚡", 1), folder(4, "Canais | NOVELAS", 2))
        val rules = mapOf(CategoryJoin.keyOf("Canais | LUTAS")!! to "CANAIS: UFC FIGHT ⚡")
        val joined = CategoryJoin.join(strip, rules)
        assertEquals(listOf(LiveKey.Folder(1), LiveKey.Folder(4)), joined.map { it.key })
        assertEquals(listOf(3L), joined[0].also)
        assertEquals("CANAIS: UFC FIGHT ⚡", joined[0].title)
    }

    @Test
    fun `a new name gathers its categories, and a circle changes nothing`() {
        val strip = listOf(folder(3, "GLOBO", 2), folder(4, "RECORD TV", 2))
        val a = CategoryJoin.keyOf("GLOBO")!!
        val b = CategoryJoin.keyOf("RECORD TV")!!
        val joined = CategoryJoin.join(strip, mapOf(a to "Abertos BR", b to "Abertos BR"))
        assertEquals(listOf("Abertos BR"), joined.map { it.title })
        assertEquals(listOf(4L), joined[0].also)
        assertEquals(2, CategoryJoin.join(strip, mapOf(a to "RECORD TV", b to "GLOBO")).size)
    }
}
