package tv.own.owntv.mobile.ui.screens.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.model.Competitor
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team

class ScoreGroupsTest {
    private val config = SportsConfig(
        leagues = listOf("soccer/eng.1", "soccer/ita.1", "basketball/nba"),
        teams = listOf(FollowedTeam(Sport.SOCCER, "ars", "Arsenal")),
    )
    private val plain = ChipFilter(config, emptySet(), emptySet())

    private fun match(id: String, feed: String, state: MatchState, start: Long, home: String = "h$id") = Match(
        id = id, sport = if (feed.startsWith("basketball")) Sport.BASKETBALL else Sport.SOCCER, feed = feed,
        leagueSlug = feed.substringAfter('/'), leagueName = feed, startMs = start, state = state, statusText = "", title = id,
        subtitle = null, clock = null,
        competitors = listOf(Competitor(team = Team(home, home), home = true, winner = null, score = null), Competitor(team = Team("a$id", "a$id"), home = false, winner = null, score = null)),
        venue = null, broadcasts = emptyList(), events = emptyList(),
    )

    private fun day(vararg matches: Match) = ScoreGroups.of(matches.toList(), orderOf(config), plain::isMine)

    @Test fun `live first whatever the league, then each league, then the finished ones`() {
        val d = day(
            match("1", "soccer/eng.1", MatchState.PRE, 50), match("2", "basketball/nba", MatchState.IN, 40),
            match("3", "soccer/ita.1", MatchState.IN, 30), match("4", "soccer/ita.1", MatchState.PRE, 60),
            match("5", "soccer/eng.1", MatchState.POST, 10), match("6", "soccer/ita.1", MatchState.POSTPONED, 20),
        )
        assertEquals(listOf("LIVE", "soccer/eng.1", "soccer/ita.1", "DONE"), d.groups.map { it.key })
        assertEquals(listOf("3", "2"), d.groups[0].matches.map { it.id })
        assertEquals("a match put off is not lost", listOf("6", "5"), d.groups[3].matches.map { it.id })
        assertNull(d.mine)
    }

    @Test fun `a day that is over lists its results by league`() {
        val d = day(match("1", "soccer/ita.1", MatchState.POST, 5), match("2", "soccer/eng.1", MatchState.POST, 9))
        assertEquals(listOf("soccer/eng.1", "soccer/ita.1"), d.groups.map { it.key })
    }

    @Test fun `the followed team's match is on top and in no list`() {
        val d = day(
            match("1", "soccer/eng.1", MatchState.POST, 5, home = "ars"), match("2", "soccer/eng.1", MatchState.PRE, 90, home = "ars"),
            match("3", "soccer/eng.1", MatchState.PRE, 10),
        )
        assertEquals("2", d.mine?.id)
        assertEquals(listOf("3", "1"), d.groups.flatMap { it.matches }.map { it.id })
    }

    @Test fun `a full day opens live and the first league, a short one everything`() {
        val short = day(match("1", "soccer/eng.1", MatchState.PRE, 5), match("2", "basketball/nba", MatchState.PRE, 9)).groups
        assertEquals(setOf("soccer/eng.1", "basketball/nba"), ScoreGroups.openAtFirst(short))
        val full = day(*(1..9).map { match("$it", "soccer/ita.1", MatchState.PRE, it.toLong()) }.toTypedArray(), match("x", "basketball/nba", MatchState.PRE, 1), match("y", "basketball/nba", MatchState.IN, 1)).groups
        assertEquals(setOf("LIVE", "soccer/ita.1"), ScoreGroups.openAtFirst(full))
        val nine = full.first { it.key == "soccer/ita.1" }
        assertEquals(ScoreGroups.ROWS, ScoreGroups.shown(nine, all = false).size)
        assertEquals(9, ScoreGroups.shown(nine, all = true).size)
        assertEquals("one more row takes the place of its button", 5, ScoreGroups.shown(nine.copy(matches = nine.matches.take(5)), all = false).size)
    }

    @Test fun `the sheet's choice comes back as it was made`() {
        val followed = plain.followed
        for (chosen in listOf(setOf("soccer/ita.1"), setOf("soccer/eng.1", "soccer/ita.1"), setOf("soccer/eng.1", "basketball/nba"), followed.map { it.key }.toSet())) {
            val (chips, leagues) = LeagueChoice.toChips(followed, chosen, myTeams = false)
            assertEquals(chosen, ChipFilter(config, chips, leagues).chosenLeagues.map { it.key }.toSet())
        }
        assertTrue("everything is no filter", LeagueChoice.toChips(followed, followed.map { it.key }.toSet(), myTeams = false).first.isEmpty())
    }

    @Test fun `My teams narrows what the leagues let through`() {
        val mine = match("1", "soccer/eng.1", MatchState.PRE, 1, home = "ars")
        val other = match("2", "soccer/eng.1", MatchState.PRE, 1)
        val nba = ChipFilter(config, setOf(HubChip.MyTeams, HubChip.One(Sport.BASKETBALL)), emptySet())
        val teams = ChipFilter(config, setOf(HubChip.MyTeams), emptySet())
        assertTrue(teams.passes(mine))
        assertFalse(teams.passes(other))
        assertFalse(nba.passes(mine))
        assertFalse(teams.passesGuide(GuideSport.FOOTBALL))
        assertTrue(plain.passesGuide(GuideSport.FOOTBALL))
    }

    @Test fun `one league chosen leaves out the others of its sport`() {
        val f = ChipFilter(config, setOf(HubChip.One(Sport.SOCCER)), setOf("soccer/ita.1"))
        assertTrue(f.passes(match("1", "soccer/ita.1", MatchState.PRE, 1)))
        assertFalse(f.passes(match("2", "soccer/eng.1", MatchState.PRE, 1)))
        assertEquals(listOf("soccer/ita.1"), f.leagueKeys)
    }

    @Test fun `football's leagues fall in their regions`() {
        fun region(slug: String) = LeagueRegion.of(SportsCatalog.league("soccer/$slug")!!)
        assertEquals(LeagueRegion.BRAZIL, region("bra.1"))
        assertEquals(LeagueRegion.SOUTH_AMERICA, region("conmebol.libertadores"))
        assertEquals(LeagueRegion.NATIONS, region("conmebol.america"))
        assertEquals(LeagueRegion.NATIONS, region("fifa.world"))
        assertEquals(LeagueRegion.EUROPE, region("uefa.champions"))
        assertEquals(LeagueRegion.EUROPE, region("eng.1"))
        assertEquals(LeagueRegion.WORLD, region("usa.1"))
        assertEquals(LeagueRegion.WORLD, region("fifa.cwc"))
    }

    @Test fun `a league is found without its accents or capitals`() {
        val turkish = SportsCatalog.league("soccer/tur.1")!!
        assertTrue(leagueMatches(turkish, "super lig"))
        assertTrue(leagueMatches(SportsCatalog.league("soccer/bra.1")!!, "brasileirao"))
        assertFalse(leagueMatches(turkish, "nba"))
    }
}
