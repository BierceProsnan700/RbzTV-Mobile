package tv.own.owntv.mobile.ui.screens.sports

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.sports.WatchOption
import tv.own.owntv.core.sports.WatchTier
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.mobile.ui.screens.live.ChannelGrouping
import tv.own.owntv.mobile.ui.screens.live.SourceHealthStore
import tv.own.owntv.mobile.ui.screens.live.SourceQualities

/** What this phone knows of a channel's streams, for [MatchChannels]. */
internal interface KnownSources {
    fun isOffline(channel: ChannelEntity): Boolean

    /** The rank of its measured picture, 0 when it was never measured. */
    fun rank(channel: ChannelEntity): Int

    /** The id of the best source of the channel [key] names. */
    fun best(key: String): Long?
}

internal class PhoneSources(private val health: SourceHealthStore, private val qualities: SourceQualities) : KnownSources {
    override fun isOffline(channel: ChannelEntity): Boolean = health.isOffline(channel.streamUrl)
    override fun rank(channel: ChannelEntity): Int = qualities.of(channel)?.rank ?: 0
    override fun best(key: String): Long? = health.best(key)
}

/** The channels a match is on, as the Sports pages list them. */
internal object MatchChannels {

    /**
     * One row per channel, on the copy that will play: the best source known, else the best measured, else the
     * first. A channel with every copy offline is left out, unless nothing else would be listed. The reason
     * for the row (its tier and guide title) is the strongest of the copies'.
     */
    fun onePerChannel(options: List<WatchOption>, known: KnownSources): List<WatchOption> {
        val rows = options.groupBy { ChannelGrouping.keyOf(it.channel.matchName) ?: it.channel.id }.map { (key, copies) ->
            val best = (key as? String)?.let(known::best)
            val working = copies.filterNot { known.isOffline(it.channel) }
            val pick = working.firstOrNull { it.channel.id == best } ?: working.maxByOrNull { known.rank(it.channel) }
            // A better source outside this list may still play it: the tuner goes there by itself.
            val row = copies.first().copy(channel = (pick ?: copies.first()).channel)
            row to (pick != null || best != null)
        }
        return rows.filter { it.second }.ifEmpty { rows }.map { measured(it.first, known) }
    }

    /** The picture filter goes by what was measured, where it was. */
    fun measured(option: WatchOption, known: KnownSources): WatchOption {
        val rank = known.rank(option.channel)
        return if (rank == 0 || rank == option.facets.qualityRank) option else option.copy(facets = option.facets.copy(qualityRank = rank))
    }

    /** The channel a card names: what the guide, the channel's own name or the user says, never a guess. */
    fun certain(options: List<WatchOption>): WatchOption? = options.firstOrNull { it.tier != WatchTier.LIKELY }

    /** "Watch" is offered while the match is on, and from half an hour before. */
    fun canWatch(match: Match, now: Long): Boolean =
        match.isLive || (match.state == MatchState.PRE && match.startMs - now in -LATE_START_MS..BEFORE_MS)

    private const val BEFORE_MS = 30 * 60_000L

    /** Kick-off delayed, or ESPN slow to say it began. */
    private const val LATE_START_MS = 60 * 60_000L
}
