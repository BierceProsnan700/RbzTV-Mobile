package tv.own.owntv.mobile.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.sports.GuideSport

class SportGuideTest {
    private fun kind(title: String, channel: String = "SporTV 3", categories: String? = null) = SportGuide.read(title, categories, listOf(channel))?.kind

    @Test
    fun `the cards that were wrong`() {
        assertEquals(SportKind.SKATE, kind("Super Crown: São Paulo – Final Masculina"))
        assertEquals(SportKind.BOXING, kind("ESPN KnockOut: Anthony Cacace x Nick Ball", "ESPN 3"))
        assertNull(SportGuide.read("Jiraya – O incrível Ninja", "Wrestling", listOf("Tokusato")))
        assertNull(SportGuide.read("Jiraya – O incrível Ninja", "Esportes", listOf("Tokusato")))
    }

    @Test
    fun `the longer name wins over the word inside it`() {
        assertEquals(SportKind.AMERICAN_FOOTBALL, kind("Futebol Americano: Chiefs x Patriots"))
        assertEquals(SportKind.TABLE_TENNIS, kind("Tênis de Mesa - WTT Champions"))
        assertEquals(SportKind.FUTSAL, kind("Liga Nacional de Futsal: Joinville x Jaraguá"))
        assertEquals(SportKind.BASKETBALL, kind("Campeonato Paulista de Basquete: Franca x Bauru"))
        assertEquals(SportKind.WINTER, kind("Copa do Mundo de Esqui - Descida"))
        assertEquals(SportKind.VOLLEYBALL, kind("Superliga de Vôlei: Minas x Praia Clube"))
        assertEquals(SportKind.COMBAT, kind("World Kickboxing - Final"))
        assertEquals(SportKind.FOOTBALL, kind("Campeonato Turco: Galatasaray x Alanyaspor"))
    }

    @Test
    fun `the category names it when the title does not, then the channel`() {
        assertEquals(SportKind.SURF, kind("Etapa de Saquarema - Dia 2", categories = "Surfe"))
        assertEquals(SportKind.FOOTBALL, kind("Flamengo x Vasco", "Premiere 2"))
        val bare = SportGuide.read("Flamengo x Vasco", null, listOf("SporTV"))
        assertEquals(SportRead(GuideSport.OTHER, null), bare)
    }

    @Test
    fun `on another kind of channel only an event is sport`() {
        assertNotNull(SportGuide.read("Futebol: Flamengo x Vasco", null, listOf("Globo RJ")))
        assertNotNull(SportGuide.read("Flamengo x Vasco", "Esporte", listOf("Globo RJ")))
        assertNotNull(SportGuide.read("Fórmula 1: GP de São Paulo", null, listOf("Band")))
        assertNull(SportGuide.read("Alien x Predador", "Filme", listOf("Telecine Action")))
        assertNull(SportGuide.read("O Rei do Futebol", null, listOf("Pluto TV")))
        assertNull(SportGuide.read("Karatê Kid - Ao vivo na sessão", "Filme", listOf("Globo RJ")))
    }

    @Test
    fun `a synopsis counts only when it speaks of one sport`() {
        assertEquals(SportKind.SKATE, SportKind.onlyOneIn("Os melhores skatistas do mundo. A final do street no skate."))
        assertNull(SportKind.onlyOneIn("As notícias do futebol, do vôlei e do basquete."))
    }
}
