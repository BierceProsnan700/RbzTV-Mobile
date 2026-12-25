package tv.own.owntv.mobile.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.sports.model.Sport

/** The searches are Wikipedia's own answers of 2026-12-24, titles and file names only. */
class CrestPickerTest {
    private fun page(title: String, about: String, file: String) = CrestPage(title, about, file, file)

    private val capitaoPoco = listOf(
        page("Capitão Poço Esporte Clube", "", "Escudo_CPEC.png"),
        page("Campeonato Paraense de Futebol de 2025 - Série A", "", "Parazão_2025_logo.png"),
        page("Mauro Ramos (futebolista)", "futebolista brasileiro", "Mauro_Ramos_en_1962.jpg"),
        page("América Futebol Clube (Pernambuco)", "Clube desportivo brasileiro de Pernambuco", "America_FC_(PE).svg"),
        page("Associação Atlética Caldense", "", "LOGO-OFICIAL-DA-CALDENSE-contorno-verde.png"),
    )
    private val bataguassu = listOf(
        page("Bataguassu", "Município brasileiro de Mato Grosso do Sul", "Imagem_aérea_de_Bataguassu.jpg"),
        page("Associação Atlética Bataguassu", "clube brasileiro de futebol", "Bataguassu-MS.png"),
        page("Copa do Brasil de Futebol de 2027", "", "CopaDoBrasil.png"),
        page("Futebol no Brasil em 2026", "Visão geral da temporada de futebol de 2026 no Brasil", ""),
    )

    @Test
    fun `the club's own page gives the crest`() {
        assertEquals("Escudo_CPEC.png", CrestPicker.pick("CAPITÃO POÇO", capitaoPoco))
        assertEquals("Bataguassu-MS.png", CrestPicker.pick("Bataguassu", bataguassu))
        assertEquals("a.png", CrestPicker.pick("Marcílio Dias", listOf(page("Clube Náutico Marcílio Dias", "clube de futebol de Santa Catarina", "a.png"))))
        assertEquals("b.png", CrestPicker.pick("ATLÉTICO PIAUIENSE", listOf(page("Clube Atlético Piauiense", "clube de futebol sediado em Teresina, Piauí", "b.png"))))
        assertEquals("f.png", CrestPicker.pick("Franca", listOf(page("Franca Basquetebol Clube", "Brazilian basketball team", "f.png"))))
        assertEquals("m.svg", CrestPicker.pick("Minas", listOf(page("Minas Tênis Clube", "Brazilian sports club", "m.svg"))))
    }

    @Test
    fun `no crest rather than another club's`() {
        val several = listOf(
            page("Club Estudiantes de La Plata", "clube de futebol argentino", "lp.svg"),
            page("Club Atlético Estudiantes", "clube de futebol argentino", "ca.svg"),
        )
        assertNull(CrestPicker.pick("Estudiantes", several))
        assertNull(CrestPicker.pick("Independência", capitaoPoco))
        assertNull(CrestPicker.pick("Caldense", listOf(page("Associação Atlética Caldense", "", "foto.jpg"))))
        assertNull(CrestPicker.pick("Palmeiras", listOf(page("Sociedade Esportiva Palmeiras (futebol feminino)", "equipe", "p.svg"))))
    }

    @Test
    fun `whole searches of other sports`() {
        val volleyball = listOf(
            page("Voleibol Feminino do Minas Tênis Clube", "", "Escudo_do_Minas_Tenis_Clube.svg"),
            page("Minas Tênis Clube", "clube esportivo em Belo Horizonte, Brasil", "Minas.svg"),
            page("Voleibol", "jogo de bola e esporte de equipe", "ARG_vs_KOR.jpg"),
            page("Gabi Guimarães", "jogadora de voleibol brasileira", "2022.jpg"),
            page("Sada Cruzeiro Vôlei", "", "SadaCruzeiro2021.png"),
        )
        assertEquals("Minas.svg", CrestPicker.pick("Minas", volleyball))
        assertEquals("SadaCruzeiro2021.png", CrestPicker.pick("Sada Cruzeiro", volleyball))
        val basketball = listOf(
            page("Franca Basquetebol Clube", "", "Franca_Basquete.png"),
            page("Campeonato Brasileiro de Basquete Masculino", "torneio de basquetebol", ""),
            page("Franca", "município do estado de São Paulo", "Commons_franca_sp.jpg"),
        )
        assertEquals("Franca_Basquete.png", CrestPicker.pick("Franca", basketball))
        assertNull(CrestPicker.pick("Bauru", listOf(page("Bauru Basket", "equipe de basquete", "Flag_of_Bauru.svg"))))
    }

    @Test
    fun `a club and its basketball section are one club`() {
        val minas = listOf(
            page("Minas Tênis Clube", "clube esportivo em Belo Horizonte, Brasil", "Minas.svg"),
            page("Basquetebol do Minas Tênis Clube", "", "Minas.svg"),
        )
        assertEquals("Minas.svg", CrestPicker.pick("Minas", minas, Sport.BASKETBALL))
        val two = listOf(
            page("Basquetebol do Clube de Regatas do Flamengo", "", "rj.svg"),
            page("Esporte Clube Flamengo do Piauí", "clube de futebol", "pi.png"),
        )
        assertEquals("rj.svg", CrestPicker.pick("Flamengo", two, Sport.BASKETBALL))
        assertNull(CrestPicker.pick("Flamengo", two))
    }

    @Test
    fun `the league's clubs by the names guides use`() {
        assertEquals("Basquetebol do Sport Club Corinthians Paulista", BasketballClubs.pageOf("Corinthians"))
        assertEquals("Basquetebol do Minas Tênis Clube", BasketballClubs.pageOf("KTO Minas"))
        assertEquals("Franca Basquetebol Clube", BasketballClubs.pageOf("Sesi Franca Basquete"))
        assertEquals("Caxias do Sul Basquete", BasketballClubs.pageOf("Caxias do Sul"))
        assertEquals("Associação de Basquete Cearense", BasketballClubs.pageOf("Basquete Cearense"))
        assertNull(BasketballClubs.pageOf("União Corinthians"))
        assertNull(BasketballClubs.pageOf("Lakers"))
    }

    @Test
    fun `a fighter's photo, or the flag without one`() {
        val ball = FighterEntry("Nick Ball", "Fighting", "England", "ball.png")
        val cacace = FighterEntry("Anthony Cacace", "Fighting", "United Kingdom", "")
        assertEquals(FighterFace("ball.png", "\uD83C\uDDEC\uD83C\uDDE7"), FighterPicker.pick("Nick Ball", listOf(ball)))
        assertEquals(FighterFace(null, "\uD83C\uDDEC\uD83C\uDDE7"), FighterPicker.pick("ANTHONY CACACE", listOf(cacace)))
        assertEquals("c.png", FighterPicker.pick("Canelo Alvarez", listOf(FighterEntry("Canelo Álvarez", "Fighting", "Mexico", "c.png")))?.photo)
        assertNull(FighterPicker.pick("Nick Ball", listOf(ball.copy(sport = "Soccer"))))
        assertNull(FighterPicker.pick("Nick Ball", listOf(ball.copy(name = "Nick Balls"))))
    }
}
