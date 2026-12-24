package tv.own.owntv.mobile.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelLogosTest {
    private fun file(name: String) = ChannelLogos.pathFor(name)?.substringAfter('/')

    @Test
    fun `quality, spacing and stations do not hide the channel`() {
        assertEquals("sportv2-br", file("SporTV 2 FHD"))
        assertEquals("espn-3-lam", file("ESPN 3 (1080p)"))
        assertEquals("tele-cine-action-br", file("Telecine Action HD"))
        assertEquals("globo-br", file("Globo RJ HD"))
        assertEquals("globo-br", file("TV Globo Brasilia"))
        assertEquals("sbt-br", file("SBT Campinas"))
        assertEquals("band-br", file("Band MG"))
        assertEquals("premiere-br", file("Premiere 4"))
        assertEquals("golf-channel-ar", file("Golf Channel"))
        assertEquals("a-and-e-br", file("A&E"))
    }

    @Test
    fun `another channel or another country keeps its own logo`() {
        assertNull(file("Globo Esporte Clube"))
        assertNull(file("SporTV 9"))
        assertNull(file("Band FM"))
        assertNull(file("Globo Internacional"))
        assertEquals("record-news-br", file("Record News SP".removeSuffix(" SP")))
        assertNull(file("US| ESPN"))
        assertNull(file("TV Brusque"))
        assertNull(file("Bandeira 2"))
    }
}
