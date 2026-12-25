package tv.own.owntv.mobile.sports

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.sports.SportsBoard
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.SportsGate
import tv.own.owntv.core.sports.SportsSource
import tv.own.owntv.core.sports.SportsTeams
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team

/**
 * ESPN's side of the guide's matches, whatever leagues are followed. One request answers all of
 * football's matches of the day; the other sports are asked by league, and only while the guide shows
 * one. Crests of matches ESPN does not have now (a repeat) come from its team lists, kept for a week.
 * Nothing runs unless collected.
 */
class GuideMatchData(private val source: SportsSource, private val gate: SportsGate, private val schedules: SportsTeams, private val dir: File) {

    private class Day(val matches: List<Match>, val at: Long)

    /** The sides as ESPN's team lists have them; [league] when its list has both. */
    private class Listed(val left: Team?, val right: Team?, val league: League?) {
        val sport: Sport? get() = league?.sport
    }

    private val days = ConcurrentHashMap<String, Day>()
    private val lists = ConcurrentHashMap<String, List<Team>>()

    /** Facts by programme title, better with every step: the board's matches, ESPN's day, then crests. */
    fun observe(asks: List<GuideAsk>, board: () -> List<Match>): Flow<Map<String, GuideFact>> = flow {
        if (asks.isEmpty()) { emit(emptyMap()); return@flow }
        val teams = HashMap<String, Listed>()
        // The match each repeat shows; null once looked for and not found.
        val played = HashMap<String, Match?>()
        fun facts(matches: List<Match>) = facts(asks, matches, teams, played)
        while (true) {
            emit(facts(board() + fetched()))
            val open = asks.filter { GuideMatches.matchFor(it, board()) == null && !it.pair.repeat }
            for (league in open.flatMap { GuideMatches.sportsOf(it.sport) }.distinct().flatMap(::dayLeagues)) refresh(league)
            emit(facts(board() + fetched()))
            val matches = board() + fetched()
            for (ask in asks) {
                if (ask.title in teams || GuideMatches.matchFor(ask, matches) != null) continue
                teams[ask.title] = teamsOf(ask)
                emit(facts(matches))
            }
            val known = facts(matches)
            for (ask in asks) {
                val listed = teams[ask.title] ?: continue
                if (known[ask.title]?.repeat != true || ask.title in played) continue
                played[ask.title] = playedOf(ask, listed)
                emit(facts(matches))
            }
            val live = asks.any { GuideMatches.matchFor(it, matches)?.isLive == true }
            delay(if (live) LIVE_MS else QUIET_MS)
        }
    }.flowOn(Dispatchers.Default)

    /** Old answers are left out: an old score is no live score. */
    private fun fetched(): List<Match> = System.currentTimeMillis().let { now -> days.values.filter { now - it.at < STALE_MS }.flatMap { it.matches } }

    private fun facts(asks: List<GuideAsk>, matches: List<Match>, teams: Map<String, Listed>, played: Map<String, Match?>): Map<String, GuideFact> = asks.associate { ask ->
        val match = GuideMatches.matchFor(ask, matches)
        val sides = match?.let { GuideMatches.sidesOf(ask, it) }
        val listed = teams[ask.title]
        // Until ESPN's lists are read, no sport: the crest search waits for them.
        val sport = match?.sport ?: if (listed == null) null else listed.sport ?: GuideMatches.sportsOf(ask.sport).firstOrNull()
        ask.title to GuideFact(
            sides?.first ?: listed?.left ?: unknown(ask.pair.left),
            sides?.second ?: listed?.right ?: unknown(ask.pair.right),
            sport, match, match?.sport ?: listed?.sport,
            repeat = match == null && (ask.pair.repeat || isRecording(ask, listed)),
            played = if (match == null) played[ask.title] else null,
        )
    }

    /**
     * Started, both clubs in one of ESPN's leagues, and today's scoreboards read without it: a repeat. Not
     * said of two Brazilian clubs, whose state championships ESPN mostly leaves out.
     */
    private fun isRecording(ask: GuideAsk, listed: Listed?): Boolean {
        val league = listed?.league ?: return false
        val now = System.currentTimeMillis()
        if (ask.startMs > now || league.slug.startsWith("bra.")) return false
        val boards = dayLeagues(league.sport)
        return boards.isNotEmpty() && boards.all { b -> days[b.key]?.let { now - it.at < STALE_MS } == true }
    }

    /** The finished match a repeat shows, from its first side's results. */
    private suspend fun playedOf(ask: GuideAsk, listed: Listed): Match? {
        val left = listed.left ?: return null
        val right = listed.right ?: return null
        val league = listed.league ?: return null
        val results = attempt { schedules.schedule(league, left.id, SportsBoard()).results } ?: return null
        return GuideMatches.lastMeeting(ask, left, right, results)
    }

    private fun unknown(name: String) = Team(id = "", name = name)

    private suspend fun refresh(league: League) {
        val now = System.currentTimeMillis()
        if (days[league.key]?.let { now - it.at < LIVE_MS - 5_000 } == true) return
        val matches = attempt { gate.call { source.scoreboard(league) } }
        if (matches != null) days[league.key] = Day(matches, now)
    }

    private suspend fun teamsOf(ask: GuideAsk): Listed {
        val read = ArrayList<List<Team>>()
        for (league in GuideMatches.sportsOf(ask.sport).flatMap(::listLeagues)) {
            val list = teamList(league) ?: continue
            read += list
            val (left, right) = GuideMatches.teamsFor(ask.pair, listOf(list))
            if (left != null && right != null) return Listed(left, right, league)
        }
        val (left, right) = GuideMatches.teamsFor(ask.pair, read)
        return Listed(left, right, null)
    }

    private suspend fun teamList(league: League): List<Team>? {
        lists[league.key]?.let { return it }
        val file = File(dir, league.key.replace('/', '_') + ".json")
        val now = System.currentTimeMillis()
        val kept = withContext(Dispatchers.IO) { runCatching { if (file.isFile) read(file) else null }.getOrNull() }
        if (kept != null && now - file.lastModified() < LIST_MS) { lists[league.key] = kept; return kept }
        val fresh = attempt { gate.call { source.teams(league) } }?.takeIf { it.isNotEmpty() } ?: return kept
        lists[league.key] = fresh
        withContext(Dispatchers.IO) { runCatching { dir.mkdirs(); file.writeText(write(fresh)) } }
        return fresh
    }

    private suspend fun <T> attempt(call: suspend () -> T): T? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun write(teams: List<Team>): String = JSONArray(
        teams.map { t ->
            JSONObject().put("id", t.id).put("n", t.name).put("s", t.shortName).put("a", t.abbreviation).put("l", t.location.orEmpty()).put("u", t.logoUrl.orEmpty())
        },
    ).toString()

    private fun read(file: File): List<Team> {
        val all = JSONArray(file.readText())
        return (0 until all.length()).map { all.getJSONObject(it) }.map { t ->
            Team(t.getString("id"), t.getString("n"), t.getString("s"), t.getString("a"), t.getString("l").ifEmpty { null }, t.getString("u").ifEmpty { null })
        }
    }

    private fun dayLeagues(sport: Sport): List<League> =
        if (sport == Sport.SOCCER) listOf(ALL_FOOTBALL) else DAY[sport].orEmpty().mapNotNull { SportsCatalog.league(League.keyOf(sport, it)) }

    private fun listLeagues(sport: Sport): List<League> = LISTS[sport].orEmpty().mapNotNull { SportsCatalog.league(League.keyOf(sport, it)) }

    private companion object {
        const val LIVE_MS = 2 * 60_000L
        const val QUIET_MS = 5 * 60_000L
        const val STALE_MS = 7 * 60_000L
        const val LIST_MS = 7 * 24 * 60 * 60_000L

        /** ESPN's scoreboard of every football competition at once. */
        val ALL_FOOTBALL = League(Sport.SOCCER, "all", "Football")

        val DAY = mapOf(
            Sport.BASKETBALL to listOf("nba", "wnba", "mens-college-basketball"),
            Sport.FOOTBALL to listOf("nfl", "college-football"),
            Sport.HOCKEY to listOf("nhl"),
            Sport.BASEBALL to listOf("mlb"),
        )

        /** Where a side's crest is looked for, the likeliest on a Brazilian guide first. */
        val LISTS = mapOf(
            Sport.SOCCER to listOf(
                "bra.1", "bra.2", "conmebol.libertadores", "conmebol.sudamericana", "arg.1", "eng.1", "esp.1", "ita.1", "ger.1", "fra.1",
                "por.1", "uefa.champions", "uefa.europa", "tur.1", "ksa.1", "usa.1", "mex.1", "fifa.world",
            ),
            Sport.BASKETBALL to listOf("nba", "wnba", "mens-college-basketball"),
            Sport.FOOTBALL to listOf("nfl", "college-football"),
            Sport.HOCKEY to listOf("nhl"),
            Sport.BASEBALL to listOf("mlb"),
        )
    }
}
