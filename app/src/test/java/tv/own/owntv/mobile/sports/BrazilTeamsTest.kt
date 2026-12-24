package tv.own.owntv.mobile.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.sports.TeamNames
import tv.own.owntv.core.sports.model.Broadcast
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team

class BrazilTeamsTest {
    private fun named(espn: String, title: String): Boolean {
        val tokens = TeamNames.tokens(title).toSet()
        return BrazilTeams.variants(emptyList(), Team("1", espn)).any { tokens.containsAll(it) }
    }

    @Test
    fun `a club is found as a Brazilian guide writes it`() {
        listOf("Athletico x Coritiba", "Athletico Paranaense x Santos", "Atlético-PR x Remo").forEach { assertTrue(it, named("Athletico-PR", it)) }
        listOf("Atlético Mineiro x Flamengo", "Atlético-MG x Bahia", "Futebol: Atlético x Flamengo").forEach { assertTrue(it, named("Atlético-MG", it)) }
        assertTrue("Vasco", named("Vasco da Gama", "Bragantino x Vasco"))
        assertTrue("Ponte", named("Ponte Preta", "Paulistão: Ponte Preta x Guarani"))
    }

    @Test
    fun `initials and look-alikes are not the club`() {
        assertFalse(named("Athletico-PR", "Boletim PR: trânsito em São Paulo"))
        assertFalse(named("Athletico-PR", "Atlético-MG x Bahia"))
        assertFalse(named("São Paulo", "São José x São Bernardo"))
        assertFalse(named("Botafogo-SP", "Botafogo x Santos"))
    }

    @Test
    fun `another country's team keeps core's names`() {
        val core = listOf(setOf("bayern", "munich"))
        assertEquals(core, BrazilTeams.variants(core, Team("2", "Bayern Munich")))
    }

    @Test
    fun `broadcasters are filled only where ESPN names none`() {
        val match = Match("1", Sport.SOCCER, "soccer/bra.1", "bra.1", "Brazilian Serie A", 0, MatchState.PRE, "", "")
        assertTrue(BrazilBroadcasters.fill(match).broadcasts.any { it.name == "Premiere" })
        val named = match.copy(broadcasts = listOf(Broadcast("X")))
        assertEquals(named, BrazilBroadcasters.fill(named))
        val other = match.copy(leagueSlug = "eng.1")
        assertEquals(other, BrazilBroadcasters.fill(other))
    }
}
