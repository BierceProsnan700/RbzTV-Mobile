package tv.own.owntv.mobile.ui.screens.sports

import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState

/** One list of the Scores tab that opens and closes: the live matches, one league's, or the finished ones. */
data class ScoreGroup(val kind: Kind, val matches: List<Match>, val feed: String? = null) {
    enum class Kind { LIVE, LEAGUE, DONE }

    /** Remembers whether the user opened or closed it, whatever the day. */
    val key: String get() = feed ?: kind.name
}

/** A day of the Scores tab: the followed team's match on top, then the lists. */
data class ScoreDay(val mine: Match?, val groups: List<ScoreGroup>) {
    val isEmpty: Boolean get() = mine == null && groups.isEmpty()
}

/** Puts a day's matches in the Scores tab's lists; no screen, no network. */
object ScoreGroups {

    /** Rows a list shows before "Show more". */
    const val ROWS = 4

    /** A day with no more matches than this opens every list. */
    private const val SHORT_DAY = 8

    /**
     * Live matches first, whatever their league, then one list per league of what is still to come, then what
     * is over. On a day with nothing left to play the results are by league too, so they can be told apart.
     */
    fun of(matches: List<Match>, order: Comparator<Match>, isMine: (Match) -> Boolean): ScoreDay {
        val all = matches.distinctBy { it.key }
        val mine = all.filter(isMine).minWithOrNull(compareBy<Match>({ rank(it) }, { if (rank(it) == OVER) -it.startMs else it.startMs }))
        val rest = all.filter { it.key != mine?.key }.sortedWith(order.thenBy { !isMine(it) }.thenBy { it.startMs })
        val live = rest.filter { it.isLive }
        val coming = rest.filter { it.state == MatchState.PRE && !it.isLive }
        // Over, postponed or called off.
        val done = rest.filter { it.state != MatchState.PRE && !it.isLive }
        val over = live.isEmpty() && coming.isEmpty() && mine?.let { rank(it) == OVER } != false
        val groups = buildList {
            if (live.isNotEmpty()) add(ScoreGroup(ScoreGroup.Kind.LIVE, live))
            addAll(byLeague(if (over) done else coming))
            if (!over && done.isNotEmpty()) add(ScoreGroup(ScoreGroup.Kind.DONE, done.sortedByDescending { it.startMs }))
        }
        return ScoreDay(mine, groups)
    }

    private fun byLeague(matches: List<Match>) = matches.groupBy { it.feed }.map { (feed, list) -> ScoreGroup(ScoreGroup.Kind.LEAGUE, list, feed) }

    /** The groups open before the user touches one: live, the first league, and everything on a short day. */
    fun openAtFirst(groups: List<ScoreGroup>): Set<String> {
        if (groups.sumOf { it.matches.size } <= SHORT_DAY) return groups.mapTo(HashSet()) { it.key }
        return setOfNotNull(
            groups.firstOrNull { it.kind == ScoreGroup.Kind.LIVE }?.key,
            groups.firstOrNull { it.kind == ScoreGroup.Kind.LEAGUE }?.key,
        )
    }

    /** The rows shown; one row alone is never hidden behind "Show 1 more". */
    fun shown(group: ScoreGroup, all: Boolean): List<Match> = if (all || group.matches.size <= ROWS + 1) group.matches else group.matches.take(ROWS)

    private const val OVER = 2

    /** Live, then still to come, then over. */
    private fun rank(m: Match): Int = when {
        m.isLive -> 0
        m.state == MatchState.PRE -> 1
        else -> OVER
    }
}

/** The filter sheet's choice as the hub keeps it: sports, and the leagues of a sport not wholly chosen. */
object LeagueChoice {

    fun toChips(followed: List<League>, chosen: Set<String>, myTeams: Boolean): Pair<Set<HubChip>, Set<String>> {
        val mine: Set<HubChip> = if (myTeams) setOf(HubChip.MyTeams) else emptySet()
        val on = followed.filter { it.key in chosen }
        if (on.isEmpty() || on.size == followed.size) return mine to emptySet()
        val part = on.groupBy { it.sport }.filter { (sport, list) -> list.size < followed.count { it.sport == sport } }
        return (mine + on.map { HubChip.One(it.sport) }) to part.values.flatten().mapTo(HashSet()) { it.key }
    }
}

/** Where a football league is played, for the page that follows leagues. */
enum class LeagueRegion {
    BRAZIL, SOUTH_AMERICA, EUROPE, NATIONS, WORLD;

    companion object {
        private val NATIONS_SLUGS = setOf(
            "uefa.nations", "uefa.euro", "uefa.weuro", "conmebol.america", "caf.nations", "afc.asian.cup", "concacaf.gold",
        )
        private val EUROPE_COUNTRIES = setOf("GB", "DE", "ES", "IT", "FR", "NL", "PT", "BE", "AT", "CH", "DK", "NO", "SE", "GR", "TR")
        private val SOUTH_COUNTRIES = setOf("AR", "UY", "CL", "CO", "PE", "EC", "PY", "BO", "VE")

        fun of(league: League): LeagueRegion = when {
            league.country == "BR" -> BRAZIL
            league.slug in NATIONS_SLUGS || (league.slug.startsWith("fifa.") && league.slug != "fifa.cwc") -> NATIONS
            league.slug.startsWith("conmebol.") || league.country in SOUTH_COUNTRIES -> SOUTH_AMERICA
            league.slug.startsWith("uefa.") || league.country in EUROPE_COUNTRIES -> EUROPE
            else -> WORLD
        }
    }
}

/** The order the profile gave its sports and leagues. */
internal fun orderOf(config: SportsConfig): Comparator<Match> = compareBy({ config.rankOf(it.sport, it.feed).first }, { config.rankOf(it.sport, it.feed).second })

/** The followed leagues, in the profile's order. */
internal fun followedInOrder(config: SportsConfig): List<League> = config.followedLeagues().mapNotNull(SportsCatalog::league)
    .sortedWith(compareBy({ config.rankOf(it.sport, it.key).first }, { config.rankOf(it.sport, it.key).second }))
