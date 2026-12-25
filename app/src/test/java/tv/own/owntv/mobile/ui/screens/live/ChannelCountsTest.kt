package tv.own.owntv.mobile.ui.screens.live

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelCountsTest {
    @Test
    fun `a copy counts once in its category and once in All`() {
        val counts = ChannelCounts()
        fun add(category: Long?, name: String) = counts.add(category, ChannelGrouping.keyOf(name))
        add(1, "Canal Exemplo")
        add(1, "Canal Exemplo FHD")
        add(1, "Outro Canal")
        add(2, "Canal Exemplo (720p)")
        add(null, "Sem Categoria")
        counts.add(2, null)
        assertEquals(2, counts.of(1))
        assertEquals(2, counts.of(2))
        assertEquals(0, counts.of(3))
        assertEquals(4, counts.all)
        // Shown as one category, the channel both carry is one row.
        assertEquals(3, counts.of(listOf(1L, 2L)))
    }
}
