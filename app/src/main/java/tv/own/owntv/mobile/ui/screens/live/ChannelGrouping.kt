package tv.own.owntv.mobile.ui.screens.live

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.sports.ChannelFacets

/**
 * Shows a channel once per list when a playlist carries it several times (another server, another quality).
 * The others are not lost: the player's Sources button lists every version (core's ChannelVersions).
 *
 * The first one in the list's order stands for the group. Two rows are the same channel when their names
 * agree without the quality marks and the country prefix, and the prefix is the same. One instance serves
 * one paged list; asking twice about the same channel gives the same answer, so a page read again keeps its rows.
 */
internal class ChannelGrouping {
    private val shown = HashMap<String, Long>()

    @Synchronized
    fun shows(channel: ChannelEntity): Boolean {
        val facets = ChannelFacets.of(channel.matchName)
        val name = facets.portableKey
        // A very short name ("TV") says too little to join two channels.
        if (name.length < MIN_NAME) return true
        return shown.getOrPut("${facets.country.orEmpty()}|$name") { channel.id } == channel.id
    }

    companion object {
        private const val MIN_NAME = 3

        /** Favourites, History and the user's own categories hold what the user chose: nothing is left out there. */
        fun appliesTo(key: LiveKey): Boolean = key is LiveKey.All || key is LiveKey.Folder
    }
}
