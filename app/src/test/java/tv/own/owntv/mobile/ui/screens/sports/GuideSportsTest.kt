package tv.own.owntv.mobile.ui.screens.sports

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.GuideSportItem
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team
import tv.own.owntv.mobile.sports.GuideFact
import tv.own.owntv.mobile.sports.SportGuide

class GuideSportsTest {
    private var id = 0L
    private fun channel(name: String) = ChannelEntity(id = ++id, sourceId = 1, categoryId = null, name = name, streamUrl = "http://x/$id")
    private fun item(sport: GuideSport, title: String, vararg channels: String, start: Long = 0) =
        GuideSportItem(sport, title, start, 100, channels.map(::channel))

    /** What the reader makes of the guide's rows. */
    private fun read(items: List<GuideSportItem>) = items.mapNotNull { i ->
        SportGuide.read(i.title, null, i.channels.map { it.name })?.let { SportProgramme(i.copy(sport = it.sport), it.kind) }
    }

    private val guide = read(listOf(
        item(GuideSport.FOOTBALL, "LaLiga", "Top Barça"),
        item(GuideSport.FOOTBALL, "Os trapalhões e o rei do futebol", "Pluto TV Cine Trapalhões"),
        item(GuideSport.FOOTBALL, "All Goals FIFA Women's World Cup", "FIFA+"),
        item(GuideSport.FOOTBALL, "Futebol Americano Universitário: UTSA x Air Force", "ESPN 3"),
        item(GuideSport.FOOTBALL, "Armed Forces Bowl: Texas-San Antonio vs. Air Force", "ESPN 3 FHD"),
        item(GuideSport.FOOTBALL, "Galatasaray x Alanyaspor - Campeonato Turco", "ESPN 4", "ESPN 4 HD"),
        item(GuideSport.FOOTBALL, "Futebol: Flamengo x Vasco", "SporTV", start = 60),
    ))

    @Test
    fun `each channel once, matches first, films out`() {
        val rows = GuideSports.rows(guide, now = 50, limit = 6)
        assertEquals(listOf("ESPN 4", "ESPN 3", "FIFA+", "SporTV"), rows.map { it.channel.name })
        assertEquals(GuideSport.AMERICAN_FOOTBALL, rows[1].sport)
    }

    @Test
    fun `the football chip leaves American football out`() {
        val rows = GuideSports.rows(guide, now = 50, limit = 6) { GuideSports.chipOf(it) == Sport.SOCCER }
        assertEquals(listOf("ESPN 4", "FIFA+", "SporTV"), rows.map { it.channel.name })
    }

    @Test
    fun `clubs are named, not abbreviated`() {
        fun shown(name: String, short: String) = Team("1", name, short).shownName
        assertEquals("Capitão Poço", shown("CAPITÃO POÇO", "CPEC"))
        assertEquals("Atlético Piauiense", shown("ATLÉTICO PIAUIENSE", "Piauiense"))
        assertEquals("CRB", shown("CRB", "CRB"))
        assertEquals("Bragantino", shown("Red Bull Bragantino", "Bragantino"))
    }

    @Test
    fun `a match on two channels is one card, on the local guide's`() {
        fun row(title: String, channel: String) = OnNowRow(item(GuideSport.AMERICAN_FOOTBALL, title, channel), GuideSport.AMERICAN_FOOTBALL, channel(channel))
        val rows = listOf(
            row("Isleta New Mexico Bowl: Wyoming vs. Tulane", "ESPN"),
            row("SportsCenter", "ESPN 4"),
            row("NFL: Wyoming x Tulane", "ESPN 2"),
        )
        val before = GuideSports.oncePerMatch(rows, emptyMap())
        assertEquals(listOf("ESPN 2", "ESPN 4"), before.map { it.channel.name })
        val match = Match(
            id = "1", sport = Sport.FOOTBALL, feed = "f", leagueSlug = "college-football", leagueName = "College Football", startMs = 0,
            state = MatchState.IN, statusText = "", title = "",
        )
        val facts = listOf(rows[0], rows[2]).associate { it.item.title to GuideFact(Team("1", "Wyoming"), Team("2", "Tulane"), Sport.FOOTBALL, match) }
        val after = GuideSports.oncePerMatch(rows, facts)
        assertEquals(listOf("ESPN 2", "ESPN 4"), after.map { it.channel.name })
        assertEquals("Isleta New Mexico Bowl", after.first().heading)
    }
}
