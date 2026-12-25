package tv.own.owntv.mobile.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.model.Competitor
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Score
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team

class GuideMatchesTest {
    private val hour = 60 * 60_000L

    private fun sides(title: String) = GuideMatches.pairOf(title)?.let { "${it.left}/${it.right}/${it.competition}" }

    @Test
    fun `sides and competition come off the title`() {
        assertEquals("Palmeiras/Estudiantes/null", sides("Palmeiras x Estudiantes"))
        assertEquals("UTSA/Air Force/Futebol Americano Universitário", sides("Futebol Americano Universitário: UTSA x Air Force"))
        assertEquals("Galatasaray/Alanyaspor/Campeonato Turco", sides("Galatasaray x Alanyaspor - Campeonato Turco"))
        assertEquals("Palmeiras/Santos/Campeonato Paulista", sides("Campeonato Paulista - Palmeiras x Santos (Ao Vivo)"))
        assertEquals("Texas-San Antonio/Air Force/Armed Forces Bowl", sides("Armed Forces Bowl: Texas-San Antonio vs. Air Force"))
        assertEquals("Flamengo/Vasco/null", sides("AO VIVO: Flamengo 2 x 1 Vasco"))
    }

    @Test
    fun `what is no match has no sides`() {
        assertNull(sides("SportsCenter"))
        assertNull(sides("LaLiga - Os gols da rodada"))
        assertNull(sides("Tudo o que você precisa saber hoje sobre a rodada x o que mais aconteceu"))
    }

    private fun match(home: String, away: String, start: Long, state: MatchState = MatchState.IN, sport: Sport = Sport.SOCCER) = Match(
        id = "$home$start", sport = sport, feed = "f", leagueSlug = "all", leagueName = "x", startMs = start, state = state, statusText = "", title = "$home x $away",
        competitors = listOf(Competitor(Team("1$home", home), true, null, null), Competitor(Team("2$away", away), false, null, null)),
    )

    private fun ask(title: String, start: Long, sport: GuideSport = GuideSport.FOOTBALL) = GuideAsk(title, start, sport, GuideMatches.pairOf(title)!!)

    @Test
    fun `a score only for the match being played, never for a repeat`() {
        val live = match("Palmeiras", "Estudiantes", 10 * hour)
        assertEquals(live, GuideMatches.matchFor(ask("Palmeiras x Estudiantes", 10 * hour), listOf(live)))
        assertEquals(live, GuideMatches.matchFor(ask("Estudiantes x Palmeiras", 9 * hour), listOf(live)))
        assertEquals(live, GuideMatches.matchFor(ask("Palmeiras x Estudiantes - ao vivo", 12 * hour), listOf(live)))
        assertNull(GuideMatches.matchFor(ask("Palmeiras x Estudiantes", 14 * hour), listOf(match("Palmeiras", "Estudiantes", 10 * hour, MatchState.POST))))
        assertNull(GuideMatches.matchFor(ask("Palmeiras x Estudiantes - VT", 10 * hour), listOf(live)))
        assertNull(GuideMatches.matchFor(ask("Palmeiras x Santos", 10 * hour), listOf(live)))
        assertNull(GuideMatches.matchFor(ask("Palmeiras x Estudiantes", 10 * hour, GuideSport.BASKETBALL), listOf(live)))
    }

    @Test
    fun `an American team goes by its place too`() {
        val jax = Team("55", "Jacksonville State Gamecocks", "Jax State", "JXST", "Jacksonville State")
        val louisiana = Team("309", "Louisiana Ragin' Cajuns", "Louisiana", "UL", "Louisiana")
        val college = listOf(jax, louisiana, Team("2", "Los Angeles Lakers", "Lakers", "LAL", "Los Angeles"), Team("3", "LA Clippers", "Clippers", "LAC", "Los Angeles"))
        assertEquals(jax, GuideMatches.teamCalled("Jacksonville State", college))
        assertNull(GuideMatches.teamCalled("Los Angeles", college))
        val game = match("a", "b", 0, sport = Sport.FOOTBALL).copy(competitors = listOf(Competitor(jax, true, null, null), Competitor(louisiana, false, null, null)))
        val asked = ask("Futebol Americano Universitário: Louisiana x Jacksonville State", 0, GuideSport.AMERICAN_FOOTBALL)
        assertEquals(game, GuideMatches.matchFor(asked, listOf(game)))
        assertEquals(louisiana, GuideMatches.sidesOf(asked, game)?.first)
    }

    @Test
    fun `teams keep the title's order`() {
        val m = match("Palmeiras", "Estudiantes", 0)
        assertEquals("Estudiantes", GuideMatches.sidesOf(ask("Estudiantes x Palmeiras", 0), m)?.first?.name)
        assertEquals("Palmeiras", GuideMatches.sidesOf(ask("Palmeiras x Estudiantes", 0), m)?.first?.name)
    }

    @Test
    fun `a list with both sides wins, and a name two clubs share is left alone`() {
        val ecuador = Team("9", "Barcelona SC", "Barcelona")
        val spain = Team("8", "Barcelona")
        val libertadores = listOf(ecuador, Team("1", "Flamengo"))
        val laLiga = listOf(spain, Team("2", "Sevilla"))
        assertEquals("9" to "1", GuideMatches.teamsFor(GuidePair("Barcelona", "Flamengo", null, false), listOf(laLiga, libertadores)).let { it.first?.id to it.second?.id })
        assertNull(GuideMatches.teamsFor(GuidePair("Barcelona", "Porto", null, false), listOf(laLiga, libertadores)).first)
    }

    private val day = 24 * hour
    private val fla = Team("1", "Flamengo")
    private val vas = Team("2", "Vasco")

    private fun played(home: Team, away: Team, at: Long, goals: Int) = Match(
        id = "$at", sport = Sport.SOCCER, feed = "f", leagueSlug = "bra.1", leagueName = "x", startMs = at, state = MatchState.POST, statusText = "FT", title = "",
        competitors = listOf(Competitor(home, true, null, Score("$goals", goals)), Competitor(away, false, null, Score("0", 0))),
    )

    private fun shown(title: String, vararg results: Match) = GuideMatches.lastMeeting(ask(title, 1_000 * day), fla, vas, results.toList())?.home?.score?.value

    @Test
    fun `a repeat shows the last time the two met, at the first side's home`() {
        assertEquals(3, shown("Flamengo x Vasco - Reprise", played(fla, vas, 990 * day, 3), played(vas, fla, 995 * day, 1), played(fla, Team("9", "Santos"), 998 * day, 5)))
        assertEquals(1, shown("Flamengo x Vasco - Reprise", played(vas, fla, 995 * day, 1)))
    }

    @Test
    fun `no score where it could be another match's`() {
        assertNull(shown("Flamengo x Vasco - VT", played(fla, vas, 900 * day, 3)))
        assertNull(shown("Flamengo x Vasco - VT", played(fla, vas, 1_001 * day, 3)))
        assertNull(shown("Clássicos: Flamengo x Vasco", played(fla, vas, 990 * day, 3)))
        assertNull(shown("Final 1958: Flamengo x Vasco", played(fla, vas, 990 * day, 3)))
        assertNull(shown("Flamengo x Vasco - VT", played(fla, vas, 990 * day, 3), played(fla, vas, 988 * day, 1)))
    }
}
