package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey

class ChannelGroupingTest {

    private fun channel(id: Long, name: String) =
        ChannelEntity(id = id, sourceId = 1, categoryId = 3, name = name, streamUrl = "http://x/$id.ts", remoteId = "c$id")

    private fun same(vararg names: String) =
        assertEquals(names.toList().toString(), 1, names.map(ChannelGrouping::keyOf).toSet().size)

    private fun apart(a: String, b: String) =
        assertNotEquals("$a / $b", ChannelGrouping.keyOf(a), ChannelGrouping.keyOf(b))

    @Test
    fun `quality, accents, spacing and alternatives are copies`() {
        same("Canal Exemplo", "CANAL EXEMPLO FHD", "Canal Exemplo (1080p)", "Canal Exemplo | BR", "Canal Exemplo (BR) alt H265")
        same("TV Notícias", "TV Noticias (720p) [Not 24/7]", "TVNoticias")
        same("Esportes 1", "Esportes 01", "Esportes 1 (ALT 2)", "Esportes 1 | link 2")
        same("Mais+", "Mais Plus")
    }

    @Test
    fun `states, numbers, plus and countries are other channels`() {
        apart("Rede Exemplo", "Rede Exemplo PE")
        apart("Rede Exemplo", "Rede Exemplo ES")
        apart("Rede Exemplo SP", "Rede Exemplo (PA)")
        apart("Esportes 1", "Esportes 2")
        apart("Mais", "Mais+")
        apart("Canal", "Canal Brasil")
        apart("Evento (Jogo 1)", "Evento (Jogo 2)")
        apart("Esportes 1", "PT| Esportes 1")
    }

    @Test
    fun `the first copy is shown and stays shown when its page is read again`() {
        val grouping = ChannelGrouping()
        val first = channel(1, "Canal Exemplo HD")
        assertTrue(grouping.shows(first))
        assertFalse(grouping.shows(channel(2, "Canal Exemplo")))
        assertTrue(grouping.shows(first))
    }

    @Test
    fun `a name that says nothing is never joined, and lists the user made are left alone`() {
        assertNull(ChannelGrouping.keyOf("HD"))
        assertTrue(ChannelGrouping.appliesTo(LiveKey.All))
        assertFalse(ChannelGrouping.appliesTo(LiveKey.Favorites))
    }
}
