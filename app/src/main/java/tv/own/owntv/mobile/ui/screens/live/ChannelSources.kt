package tv.own.owntv.mobile.ui.screens.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.live.ChannelVersion
import tv.own.owntv.core.live.ChannelVersionRules
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sports.ChannelFacets
import tv.own.owntv.mobile.ui.AdultContent

/**
 * Adds to core's versions of a channel the copies [ChannelGrouping] left out of the lists, in every playlist
 * in use, so every row a list hides can be picked in the player's Sources and is tried when another fails.
 * The two rules read names differently ("BandNews" and "Band News" are one channel here), so core alone
 * would miss some. They come best first ([SourceRanking]), those offline last.
 */
class ChannelSources(
    private val channelDao: ChannelDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val qualities: SourceQualities,
    private val health: SourceHealthStore,
) {
    suspend fun withCopies(channel: ChannelEntity, versions: List<ChannelVersion>): List<ChannelVersion> = withContext(Dispatchers.IO) {
        val key = ChannelGrouping.keyOf(channel.matchName) ?: return@withContext versions
        val active = activeProfileSources(settings, sourceDao).first()
        val ids = active.liveSourceIds.ifEmpty { return@withContext versions }
        val cust = customize.observeVisible(active.profileId, MediaType.LIVE).first()
        val categories = categoryDao.observe(ids, MediaType.LIVE).first()
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(categories, cust.hiddenCategories, AdultContent.hides(profileDao.getById(active.profileId)))
        val names = categories.associate { it.id to ProviderTags.parse(it.name).name }
        val playlists = active.sources.associate { it.id to it.name }

        // Its own folder is read whole, for the spellings a search by word does not reach.
        val near = channel.categoryId?.let { channelDao.snapshotByCategoryManual(it, -1L, "", false, FOLDER_MAX) }.orEmpty()
        val known = versions.mapTo(HashSet()) { it.channel.id }
        val copies = (near + named(channel, ids))
            .filter { known.add(it.id) && CustomizeKeys.channel(it) !in cust.hiddenItems && (it.categoryId == null || it.categoryId !in hidden) }
            .filter { ChannelGrouping.keyOf(it.matchName) == key }
            .map {
                val shown = cust.itemNames[CustomizeKeys.channel(it)] ?: it.name
                ChannelVersion(
                    channel = it,
                    name = channelTitle(shown),
                    tags = ProviderTags.parse(it.name).tags,
                    qualityRank = ChannelFacets.of(it.matchName).qualityRank,
                    categoryName = it.categoryId?.let(names::get),
                    playlistName = playlists[it.sourceId],
                )
            }
        val now = System.currentTimeMillis()
        val chosen = health.chosen(key)
        // Core's order settles what the scores leave equal: the playlists' own order, then the provider's.
        val ranked = ChannelVersionRules.ordered((versions + copies).map { it.copy(qualityRank = 0) }, ids).map { v ->
            val source = RankedSource(qualities.of(v.channel), ChannelFacets.of(v.channel.matchName).qualityRank, health.of(v.channel.streamUrl), v.channel.id == chosen)
            v to SourceRanking.score(source, now)
        }.sortedByDescending { it.second }.map { it.first }
        // Only what is known makes a best: a name alone does not move the user off the copy they opened.
        health.setBest(key, ranked.firstOrNull { !health.isOffline(it.channel.streamUrl) && (qualities.of(it.channel) != null || it.channel.id == chosen) }?.channel?.id)
        ranked
    }

    /** Channels of any playlist whose name has this one's words. A number is left to the key: "01" is not found by "1". */
    private suspend fun named(channel: ChannelEntity, sourceIds: List<Long>): List<ChannelEntity> {
        val written = ChannelGrouping.keyOf(channel.matchName)?.let(ChannelAliases::spellings).orEmpty()
        return (written + channel.matchName).flatMap { namedLike(it, sourceIds) }
    }

    private suspend fun namedLike(name: String, sourceIds: List<Long>): List<ChannelEntity> {
        val words = ChannelGrouping.wordsOf(ProviderTags.parse(name).name)
        val telling = words.filter { w -> w != "plus" && !w.all(Char::isDigit) }.ifEmpty { words }
        val joined = words.joinToString("").takeIf { words.size > 1 }
        return listOfNotNull(telling.joinToString(" "), joined).mapNotNull { SearchReader.ftsQuery(it) }.distinct().flatMap { query ->
            runCatching { channelDao.searchListDetailedFts(query, sourceIds, NAMED_MAX).map { it.channel } }.getOrDefault(emptyList())
        }
    }

    private companion object {
        const val FOLDER_MAX = 5_000

        /** "espn" alone names every ESPN of every playlist. */
        const val NAMED_MAX = 2_000
    }
}
