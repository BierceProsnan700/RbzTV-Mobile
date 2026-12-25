package tv.own.owntv.mobile.ui.screens.sports

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import tv.own.owntv.core.sports.CompetitionNames
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.GuideSportItem
import tv.own.owntv.core.sports.TeamNames
import tv.own.owntv.core.sports.WatchData
import tv.own.owntv.core.sports.WatchMatcher
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.mobile.sports.SportGuide
import tv.own.owntv.mobile.sports.SportKind
import tv.own.owntv.mobile.sports.SportRead

/** A programme of sport on now or about to start, and the sport as finely as it is known. */
data class SportProgramme(val item: GuideSportItem, val kind: SportKind?)

/**
 * "Sport on your channels", in place of core's reader: the same programmes, told apart by [SportGuide], which
 * knows a Brazilian guide's words, the channel and, last, the synopsis. Local only, no network.
 */
class SportProgrammes(private val data: WatchData) {

    fun observe(matches: () -> List<Match>): Flow<List<SportProgramme>> = flow {
        while (true) {
            emit(read(matches(), System.currentTimeMillis()))
            delay(REFRESH_MS)
        }
    }.flowOn(Dispatchers.Default)

    private suspend fun read(matches: List<Match>, now: Long): List<SportProgramme> {
        val on = data.programmes(now - LOOKBACK_MS, now + SOON_MS, minStop = now)
        // Read as on a sports channel first, the wider of the two rules, so only those channels are looked up.
        val may = on.filter { SportGuide.read(it.title, it.categories, ANY_SPORTS_CHANNEL) != null }
        if (may.isEmpty()) return emptyList()
        val keys = matches.map { WatchMatcher.Keys(it) }
        val channels = data.channelsForGuideKeys(may.map { it.epgChannelId }.toSet())
        val found = may.mapNotNull { p ->
            val showing = channels[p.epgChannelId].orEmpty().ifEmpty { return@mapNotNull null }
            val read = SportGuide.read(p.title, p.categories, showing.map { it.name } + p.epgChannelId) ?: return@mapNotNull null
            // The page already shows this one as a live match.
            if (keys.isNotEmpty()) {
                val tokens = TeamNames.tokens(p.title).toSet()
                val words = CompetitionNames.words(p.title)
                if (keys.any { WatchMatcher.hit(it, tokens, words) == WatchMatcher.Hit.CONFIRMED }) return@mapNotNull null
            }
            Triple(p, read, showing)
        }
        val unnamed = found.filter { (_, read, _) -> read.sport == GuideSport.OTHER && read.kind == null }.map { it.first.id }.take(SYNOPSES)
        val told = if (unnamed.isEmpty()) emptyMap() else data.descriptions(unnamed).mapValues { SportKind.onlyOneIn(it.value) }
        return found
            // One feed carried by two playlists, or two guides for one channel: one card.
            .groupBy { (p, _, _) -> p.title.trim().lowercase() to p.startMs }.values
            .map { same ->
                val p = same.first().first
                val read = same.map { (q, r, _) -> told[q.id]?.let { SportRead(it.sport, it) } ?: r }.let { all -> all.firstOrNull { it.kind != null } ?: all.first() }
                SportProgramme(GuideSportItem(read.sport, p.title.trim(), p.startMs, p.stopMs, same.flatMap { it.third }.distinctBy { it.id }), read.kind)
            }
            .sortedWith(compareBy({ it.item.sport.ordinal }, { it.item.startMs }))
    }

    private companion object {
        const val REFRESH_MS = 5 * 60_000L
        const val SOON_MS = 30 * 60_000L
        const val LOOKBACK_MS = 8 * 60 * 60_000L

        /** Synopses read at once: the database takes no longer list. */
        const val SYNOPSES = 400
        val ANY_SPORTS_CHANNEL = listOf("ESPN")
    }
}
