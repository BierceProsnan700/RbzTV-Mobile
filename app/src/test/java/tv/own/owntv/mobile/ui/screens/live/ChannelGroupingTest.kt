package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey

class ChannelGroupingTest {

    private fun channel(id: Long, name: String) =
        ChannelEntity(id = id, sourceId = 1, categoryId = 3, name = name, streamUrl = "http://x/$id.ts", remoteId = "c$id")

    @Test
    fun `a repeated channel is shown once, whatever its quality`() {
        val grouping = ChannelGrouping()
        assertTrue(grouping.shows(channel(1, "Canal Exemplo HD")))
        assertFalse(grouping.shows(channel(2, "Canal Exemplo")))
        assertFalse(grouping.shows(channel(3, "Canal Exemplo FHD")))
    }

    @Test
    fun `numbered channels and other countries stay apart`() {
        val grouping = ChannelGrouping()
        assertTrue(grouping.shows(channel(1, "Esportes 1")))
        assertTrue(grouping.shows(channel(2, "Esportes 2")))
        assertTrue(grouping.shows(channel(3, "PT| Esportes 1")))
    }

    @Test
    fun `a page read again keeps its rows`() {
        val grouping = ChannelGrouping()
        val first = channel(1, "Canal Exemplo")
        assertTrue(grouping.shows(first))
        assertFalse(grouping.shows(channel(2, "Canal Exemplo")))
        assertTrue(grouping.shows(first))
    }

    @Test
    fun `lists the user made are left alone`() {
        assertTrue(ChannelGrouping.appliesTo(LiveKey.All))
        assertFalse(ChannelGrouping.appliesTo(LiveKey.Favorites))
    }
}
