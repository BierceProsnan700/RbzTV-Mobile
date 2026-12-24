package tv.own.owntv.mobile.ui.screens.sports

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.GuideSportItem
import tv.own.owntv.core.sports.SportOnChannels
import tv.own.owntv.core.sports.TeamNames
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team
import tv.own.owntv.mobile.sports.GuideFact
import tv.own.owntv.mobile.sports.GuideMatches
import tv.own.owntv.mobile.sports.GuidePair
import tv.own.owntv.mobile.ui.screens.live.ChannelGrouping

/** One card of "Sport on your channels": the programme and the one channel to open. */
data class OnNowRow(
    val item: GuideSportItem,
    val sport: GuideSport,
    val channel: ChannelEntity,
    /** The competition another guide names for this match, better than this row's own. */
    val heading: String? = null,
) {
    /** The two sides, when the programme is a match. */
    val pair: GuidePair? = GuideMatches.pairOf(item.title)
}

/**
 * Core reads "sport on your channels" off the words of a guide's titles, in the languages it knows. This
 * tidies its answer for a Brazilian guide: American football is not football, a film about football is no
 * match, and a channel is listed once, whatever two guides call its programme.
 */
object GuideSports {

    fun rows(items: List<GuideSportItem>, now: Long, limit: Int, passes: (GuideSport) -> Boolean = { true }): List<OnNowRow> {
        val shown = HashSet<Any>()
        return items.asSequence()
            .map { it to sportOf(it) }
            .filter { (item, sport) -> passes(sport) && isSport(item, sport) }
            // What is on before what is about to start, matches before magazine programmes.
            .sortedWith(compareBy({ (item, _) -> item.startMs > now }, { (item, _) -> !SportOnChannels.isFixture(item.title) }, { (_, sport) -> sport.ordinal }, { (item, _) -> item.startMs }))
            .mapNotNull { (item, sport) ->
                val channel = item.channels.firstOrNull { keyOf(it) !in shown } ?: return@mapNotNull null
                shown += keyOf(channel)
                OnNowRow(item, sport, channel)
            }
            .take(limit).toList()
    }

    /**
     * A match once, on the channel the local guide names. A list's channels may also be read against a foreign
     * guide of the same name (ESPN's American one), which puts the match on a channel that shows something
     * else here; its titles say "vs.", where a Brazilian guide says "x".
     */
    fun oncePerMatch(rows: List<OnNowRow>, facts: Map<String, GuideFact>): List<OnNowRow> =
        rows.groupBy { row -> matchKey(row, facts[row.item.title]) ?: row.channel.id }.values.map { same ->
            val best = same.minBy { FOREIGN.containsMatchIn(it.item.title) }
            val fact = facts[best.item.title]
            val names = (listOf(best) + same).mapNotNull { it.pair?.competition }
            best.copy(heading = names.firstOrNull { fits(it, fact?.match) })
        }

    private fun matchKey(row: OnNowRow, fact: GuideFact?): Any? {
        val pair = row.pair ?: return null
        fact?.match?.let { return it.key }
        val sides = listOf(fact?.left?.id.orEmpty(), fact?.right?.id.orEmpty())
        if (sides.none { it.isEmpty() }) return sides.sorted() to fact?.confirmed
        return setOf(TeamNames.tokens(pair.left), TeamNames.tokens(pair.right))
    }

    /** A guide files college games under "NFL"; ESPN knows better. */
    private fun fits(competition: String, match: Match?): Boolean =
        !(match?.leagueSlug == "college-football" && competition.equals("NFL", ignoreCase = true))

    private val FOREIGN = Regex("""\s(?:vs?\.?|at)\s""", RegexOption.IGNORE_CASE)

    /** Copies of a channel share a key, as in the TV list. */
    private fun keyOf(channel: ChannelEntity): Any = ChannelGrouping.keyOf(channel.matchName) ?: channel.id

    internal fun sportOf(item: GuideSportItem): GuideSport =
        if ((item.sport == GuideSport.FOOTBALL || item.sport == GuideSport.OTHER) && AMERICAN.containsMatchIn(item.title)) GuideSport.AMERICAN_FOOTBALL else item.sport

    /** On a sports channel; elsewhere only what is plainly an event: two sides, "live", or a Grand Prix. */
    private fun isSport(item: GuideSportItem, sport: GuideSport): Boolean =
        item.channels.any { SportOnChannels.isSportsChannel(it.name) || BRAZILIAN.containsMatchIn(it.name) } ||
            SportOnChannels.isFixture(item.title) || LIVE.containsMatchIn(item.title) ||
            (sport == GuideSport.MOTORSPORT && GRAND_PRIX.containsMatchIn(item.title))

    /** The chip a guide's sport belongs to; null for the ones ESPN does not cover. */
    fun chipOf(sport: GuideSport): Sport? = when (sport) {
        GuideSport.FOOTBALL -> Sport.SOCCER
        GuideSport.BASKETBALL -> Sport.BASKETBALL
        GuideSport.TENNIS -> Sport.TENNIS
        GuideSport.ICE_HOCKEY -> Sport.HOCKEY
        GuideSport.MOTORSPORT -> Sport.RACING
        GuideSport.CRICKET -> Sport.CRICKET
        GuideSport.COMBAT -> Sport.MMA
        GuideSport.AMERICAN_FOOTBALL -> Sport.FOOTBALL
        GuideSport.BASEBALL -> Sport.BASEBALL
        GuideSport.GOLF -> Sport.GOLF
        GuideSport.RUGBY -> Sport.RUGBY
        GuideSport.VOLLEYBALL -> Sport.VOLLEYBALL
        else -> null
    }

    private val AMERICAN = Regex("""futebol americano|american football|college football|\b(?:nfl|ncaa|ncaaf|bowl|superbowl)\b""", RegexOption.IGNORE_CASE)
    private val BRAZILIAN = Regex("""premiere|combate|\bfifa\b|\bge ?tv\b|caz[eé] ?tv|\bgoat\b|nosso futebol|golf""", RegexOption.IGNORE_CASE)
    private val LIVE = Regex("""ao vivo|\blive\b""", RegexOption.IGNORE_CASE)
    private val GRAND_PRIX = Regex("""\bgp\b|grande pr[eê]mio|grand prix|f[oó]rmula|motogp|stock car""", RegexOption.IGNORE_CASE)
}

/**
 * A club as a row names it: ESPN's short name, unless that is only initials ("CPEC") or its full name
 * comes in capitals ("ATLÉTICO PIAUIENSE"): then the full one, written as a name.
 */
internal val Team.shownName: String
    get() {
        val shouted = name.length > 4 && name == name.uppercase() && name != name.lowercase()
        val full = if (!shouted) name else name.lowercase().split(' ').joinToString(" ") { word ->
            if (word in SMALL_WORDS) word else word.replaceFirstChar { it.uppercase() }
        }
        val initials = shortName.length in 2..5 && shortName == shortName.uppercase() && shortName != name
        return if (shouted || initials) full else shortName
    }

private val SMALL_WORDS = setOf("de", "da", "do", "das", "dos", "e")
