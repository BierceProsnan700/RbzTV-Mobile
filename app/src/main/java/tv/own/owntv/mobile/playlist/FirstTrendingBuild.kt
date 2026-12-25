package tv.own.owntv.mobile.playlist

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.TrendingDao
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.work.CatalogSyncScheduler

/**
 * Builds Now Trending for a playlist that has none yet.
 *
 * Core starts the build only at the end of a background sync. Adding an M3U playlist downloads it on the
 * spot, outside that sync, and switching the row on starts nothing, so the row stayed empty until the
 * playlist was next updated. A playlist with any recorded attempt, failed ones included, is left to core.
 */
class FirstTrendingBuild(
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val trendingDao: TrendingDao,
    private val scheduler: CatalogSyncScheduler,
) {
    private val asked = HashSet<Long>()

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun watch() {
        settings.activeProfileId.flatMapLatest { profileId ->
            if (profileId < 0) emptyFlow() else combine(
                sourceDao.observeForProfile(profileId),
                settings.homeConfig(profileId),
                settings.metadataConfigFlow,
            ) { sources, home, metadata ->
                if (HomeRow.TRENDING in home.hidden || !metadata.enabled) emptyList()
                else sources.filter { it.lastSyncAt != null }.map { it.id }
            }
        }.distinctUntilChanged().collectLatest { sourceIds ->
            // The import that has just stamped the playlist is still finishing; a sync may also start the build.
            delay(SETTLE_MS)
            sourceIds.forEach { id ->
                if (id !in asked && trendingDao.getState(id) == null) {
                    asked += id
                    scheduler.enqueueTrendingRefresh(id)
                }
            }
        }
    }

    private companion object {
        const val SETTLE_MS = 15_000L
    }
}
