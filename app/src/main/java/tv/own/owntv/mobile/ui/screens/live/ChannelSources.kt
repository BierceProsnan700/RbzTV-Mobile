package tv.own.owntv.mobile.ui.screens.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.live.ChannelVersion
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Adds to core's versions of a channel the copies [ChannelGrouping] left out of its category, so every row
 * the list hides can be picked in the player's Sources. The two rules read names differently ("BandNews" and
 * "Band News" are one channel here), so core alone would miss some.
 */
class ChannelSources(
    private val channelDao: ChannelDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
) {
    suspend fun withCopies(channel: ChannelEntity, versions: List<ChannelVersion>): List<ChannelVersion> = withContext(Dispatchers.IO) {
        val categoryId = channel.categoryId ?: return@withContext versions
        val key = ChannelGrouping.keyOf(channel.matchName) ?: return@withContext versions
        val hidden = customize.observeVisible(settings.activeProfileId.first(), MediaType.LIVE).first().hiddenItems
        val known = versions.mapTo(HashSet()) { it.channel.id }
        val category = versions.firstOrNull { it.channel.id == channel.id }?.categoryName
        val copies = channelDao.snapshotByCategoryManual(categoryId, -1L, "", false, Int.MAX_VALUE)
            .filter { it.id !in known && CustomizeKeys.channel(it) !in hidden && ChannelGrouping.keyOf(it.matchName) == key }
            .map {
                val parsed = ProviderTags.parse(it.name)
                ChannelVersion(it, parsed.name, parsed.tags, qualityRank = 0, categoryName = category, playlistName = null)
            }
        versions + copies
    }
}
