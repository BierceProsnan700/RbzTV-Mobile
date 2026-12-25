package tv.own.owntv.mobile.sports

import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.TeamNames
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team

/** A guide title read as a match: its two sides, the competition it names, and whether it says it is a repeat. */
data class GuidePair(val left: String, val right: String, val competition: String?, val repeat: Boolean)

/** A programme to look up: [title] and when it starts, with the sport its row is filed under. */
data class GuideAsk(val title: String, val startMs: Long, val sport: GuideSport, val pair: GuidePair)

/** What is known of a guide's match: its sides in the title's order, and [match] when ESPN has it at that hour. */
data class GuideFact(
    val left: Team,
    val right: Team,
    val sport: Sport?,
    val match: Match?,
    /** The sport ESPN confirms, by the match or by a list with both sides; null while only the guide says. */
    val confirmed: Sport? = match?.sport,
    /** ESPN knows both sides and has no such match now: what is on is a recording. */
    val repeat: Boolean = false,
    /** For a repeat, the finished match it shows, as far as can be told: the sides' last meeting. */
    val played: Match? = null,
)

/** Reads matches off guide titles and compares them with ESPN's; no network. */
object GuideMatches {

    /** "Futebol Americano: UTSA x Air Force", "Galatasaray x Alanyaspor - Campeonato Turco" → the two sides; null when it is no match. */
    fun pairOf(title: String): GuidePair? {
        val repeat = REPEAT.containsMatchIn(title)
        val clean = title.replace(NOTES, " ").replace(SPACES, " ").trim()
        val at = VERSUS.findAll(clean).toList().singleOrNull() ?: return null
        val before = clean.substring(0, at.range.first)
        val after = clean.substring(at.range.last + 1)
        val cut = BREAK.findAll(before).lastOrNull()
        val end = BREAK.find(after)
        val left = side(before.substring(cut?.let { it.range.last + 1 } ?: 0))
        val right = side(after.substring(0, end?.range?.first ?: after.length))
        if (!isName(left) || !isName(right) || left.equals(right, ignoreCase = true)) return null
        val competition = listOfNotNull(cut?.let { before.substring(0, it.range.first) }, end?.let { after.substring(it.range.last + 1) })
            .map { it.trim(' ', '-', '–', '—', ':', '|', ',', '(', ')', '.') }.firstOrNull { it.length > 2 }
        return GuidePair(left, right, competition, repeat)
    }

    private fun side(text: String): String = text.trim().replace(EDGE_SCORE, "").trim(' ', '-', '–', '—', ':', '|', ',', '.', '"')

    private fun isName(text: String): Boolean = text.length in 2..34 && text.count { it == ' ' } <= 4 && text.any(Char::isLetter)

    /** The sports a guide's row may be, in the order they are tried. */
    fun sportsOf(sport: GuideSport): List<Sport> = when (sport) {
        GuideSport.FOOTBALL -> listOf(Sport.SOCCER)
        GuideSport.BASKETBALL -> listOf(Sport.BASKETBALL)
        GuideSport.AMERICAN_FOOTBALL -> listOf(Sport.FOOTBALL)
        GuideSport.ICE_HOCKEY -> listOf(Sport.HOCKEY)
        GuideSport.BASEBALL -> listOf(Sport.BASEBALL)
        GuideSport.VOLLEYBALL -> listOf(Sport.VOLLEYBALL)
        GuideSport.RUGBY -> listOf(Sport.RUGBY)
        // A bare "A x B" on a sports channel: football far more often than not.
        GuideSport.OTHER -> listOf(Sport.SOCCER, Sport.BASKETBALL, Sport.FOOTBALL)
        else -> emptyList()
    }

    /**
     * ESPN's match for this programme: both sides, each on its own name, and a kick-off around the
     * programme's start. A title that says it is a repeat has none.
     */
    fun matchFor(ask: GuideAsk, matches: List<Match>): Match? {
        if (ask.pair.repeat) return null
        val left = TeamNames.tokens(ask.pair.left).toSet()
        val right = TeamNames.tokens(ask.pair.right).toSet()
        val sports = sportsOf(ask.sport)
        return matches.filter { m ->
            m.sport in sports && !m.off() && inTime(ask, m) && run {
                val home = m.home?.team ?: return@run false
                val away = m.away?.team ?: return@run false
                (named(home, left) && named(away, right)) || (named(home, right) && named(away, left))
            }
        }.minWithOrNull(compareBy({ !it.isLive }, { kotlin.math.abs(ask.startMs - it.startMs) }))
    }

    /**
     * Around kick-off; a match being played also takes a programme that began well into it, since guides cut
     * a long game in two ("Wyoming x Tulane - ao vivo", an hour after the start).
     */
    private fun inTime(ask: GuideAsk, match: Match): Boolean {
        val after = ask.startMs - match.startMs
        return after >= -EARLY_MS && (match.isLive || after <= LATE_MS)
    }

    /**
     * The match a repeat shows: the last one these two played before the programme, at the first side's home
     * when they met there, since a Brazilian guide names the home side first. None for an old classic, for a
     * match of months ago, or when they met twice in a week (a play-off series), where a score could be wrong.
     */
    fun lastMeeting(ask: GuideAsk, left: Team, right: Team, results: List<Match>): Match? {
        if (CLASSIC.containsMatchIn(ask.title) || namesAnOldYear(ask)) return null
        val met = results.filter { m ->
            val ids = setOf(m.home?.team?.id, m.away?.team?.id)
            m.state == MatchState.POST && ids == setOf(left.id, right.id) && m.home?.score != null &&
                ask.startMs - m.startMs in 0..REPEAT_MS
        }.sortedByDescending { it.startMs }
        val there = met.filter { it.home?.team?.id == left.id }.ifEmpty { met }
        val last = there.firstOrNull() ?: return null
        return last.takeIf { there.size < 2 || last.startMs - there[1].startMs > SERIES_MS }
    }

    /** "Final 1995: A x B". The season on now, or the one before it, is no old year. */
    private fun namesAnOldYear(ask: GuideAsk): Boolean {
        val year = java.time.Instant.ofEpochMilli(ask.startMs).atZone(java.time.ZoneOffset.UTC).year
        return YEAR.findAll(ask.title).any { it.value.toInt() < year - 1 }
    }

    private fun Match.off(): Boolean = state == MatchState.POSTPONED || state == MatchState.CANCELLED

    /** [match]'s teams in the order the title names them. */
    fun sidesOf(ask: GuideAsk, match: Match): Pair<Team, Team>? {
        val home = match.home?.team ?: return null
        val away = match.away?.team ?: return null
        return if (named(home, TeamNames.tokens(ask.pair.left).toSet())) home to away else away to home
    }

    /** American teams go by their place too: "Jacksonville State" is ESPN's "Jacksonville State Gamecocks", "Jax State". */
    private fun placeOf(team: Team): Set<String> = team.location?.let { TeamNames.tokens(it).toSet() }.orEmpty()

    private fun named(team: Team, side: Set<String>): Boolean = TeamNames.keyOf(team).foundIn(side) || (side.isNotEmpty() && placeOf(team) == side)

    /** The one team of [teams] called [name], by any of its names; null when none or several are. */
    fun teamCalled(name: String, teams: List<Team>): Team? {
        val wanted = TeamNames.tokens(name).toSet()
        if (wanted.isEmpty()) return null
        return teams.filter { t -> TeamNames.variantsOf(t).any { it == wanted } || placeOf(t) == wanted }.distinctBy { it.id }.singleOrNull()
    }

    /** Both sides from the first list that has both; else each where every list agrees on the club. */
    fun teamsFor(pair: GuidePair, lists: List<List<Team>>): Pair<Team?, Team?> {
        lists.forEach { list ->
            val left = teamCalled(pair.left, list)
            val right = teamCalled(pair.right, list)
            if (left != null && right != null && left.id != right.id) return left to right
        }
        fun alone(name: String) = lists.mapNotNull { teamCalled(name, it) }.distinctBy { it.id }.singleOrNull()
        return alone(pair.left) to alone(pair.right)
    }

    private const val EARLY_MS = 2 * 60 * 60_000L
    private const val LATE_MS = 100 * 60_000L
    private const val REPEAT_MS = 45L * 24 * 60 * 60_000
    private const val SERIES_MS = 8L * 24 * 60 * 60_000

    private val VERSUS = Regex("""\s+(?:x|vs?\.?|versus)\s+""", RegexOption.IGNORE_CASE)
    private val BREAK = Regex(""":\s|\s[-–—]\s?|\s?\||,\s|\s?[(\[]|\.\s(?=\p{Lu}\p{L}{3})""")
    private val EDGE_SCORE = Regex("""^\d{1,3}\s+(?=\p{L})|(?<=\p{L})\s+\d{1,3}$""")
    private val REPEAT = Regex("""\b(?:vt|reprise|replay|reapresenta[cç][aã]o|melhores momentos|compacto|gravado|cl[aá]ssicos?|highlights)\b""", RegexOption.IGNORE_CASE)
    private val CLASSIC = Regex("""\bcl[aá]ssicos?\b""", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("""\b(?:19|20)\d\d\b""")
    private val NOTES = Regex("""[(\[]?\b(?:ao vivo|live|vt|reprise|replay|melhores momentos|compacto|in[eé]dito|gravado)\b[)\]]?:?""", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("""\s+""")
}
