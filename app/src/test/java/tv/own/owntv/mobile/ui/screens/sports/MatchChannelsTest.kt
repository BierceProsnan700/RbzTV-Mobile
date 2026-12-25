package tv.own.owntv.mobile.ui.screens.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.sports.ChannelFacets
import tv.own.owntv.core.sports.WatchOption
import tv.own.owntv.core.sports.WatchTier
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport

class MatchChannelsTest {
    private fun option(id: Long, name: String, tier: WatchTier = WatchTier.GUIDE) = WatchOption(
        ChannelEntity(id = id, sourceId = 1, categoryId = null, name = name, streamUrl = "http://x/$id"), tier, null, ChannelFacets(name, null, null, 0),
    )

    private class Known(val offline: Set<Long> = emptySet(), val ranks: Map<Long, Int> = emptyMap(), val best: Long? = null) : KnownSources {
        override fun isOffline(channel: ChannelEntity) = channel.id in offline
        override fun rank(channel: ChannelEntity) = ranks[channel.id] ?: 0
        override fun best(key: String) = best
    }

    private val options = listOf(option(1, "ESPN SD"), option(2, "ESPN FHD", WatchTier.LIKELY), option(3, "SporTV"))

    @Test
    fun `a channel once, on its best working copy`() {
        assertEquals(listOf(1L, 3L), MatchChannels.onePerChannel(options, Known()).map { it.channel.id })
        val measured = MatchChannels.onePerChannel(options, Known(ranks = mapOf(1L to 1, 2L to 3)))
        assertEquals(listOf(2L, 3L), measured.map { it.channel.id })
        assertEquals(WatchTier.GUIDE, measured[0].tier)
        assertEquals(3, measured[0].facets.qualityRank)
        assertEquals(1L, MatchChannels.onePerChannel(options, Known(ranks = mapOf(2L to 3), best = 1)).first().channel.id)
        assertEquals(1L, MatchChannels.onePerChannel(options, Known(offline = setOf(2), ranks = mapOf(2L to 3))).first().channel.id)
    }

    @Test
    fun `an offline channel is left out while there is another`() {
        assertEquals(listOf(1L), MatchChannels.onePerChannel(options, Known(offline = setOf(3))).map { it.channel.id })
        assertEquals(2, MatchChannels.onePerChannel(options, Known(offline = setOf(1, 2, 3))).size)
    }

    @Test
    fun `a card names no guess, and offers Watch around the match`() {
        assertNull(MatchChannels.certain(listOf(option(1, "ESPN", WatchTier.LIKELY))))
        fun match(state: MatchState) = Match("1", Sport.SOCCER, "f", "x", "x", 100 * 60_000L, state, "", "")
        assertTrue(MatchChannels.canWatch(match(MatchState.IN), 0))
        assertTrue(MatchChannels.canWatch(match(MatchState.PRE), 75 * 60_000L))
        assertFalse(MatchChannels.canWatch(match(MatchState.PRE), 0))
        assertFalse(MatchChannels.canWatch(match(MatchState.POST), 100 * 60_000L))
    }
}
