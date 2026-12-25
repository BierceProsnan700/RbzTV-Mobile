package tv.own.owntv.mobile.playlist

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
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
 *
 * It also asks TMDB for Brazilian titles, once, where no language was chosen: core's default is English, and
 * a playlist that says "Duna: Parte Dois" never matches "Dune: Part Two". The rows are then built again.
 */
class FirstTrendingBuild(
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val trendingDao: TrendingDao,
    private val scheduler: CatalogSyncScheduler,
    private val prefs: SharedPreferences,
) {
    private val asked = HashSet<Long>()

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun watch() {
        val newLanguage = !prefs.getBoolean(LANGUAGE_KEY, false) && settings.metadataLanguage.first().isBlank()
        if (newLanguage) settings.setMetadataLanguage(BRAZILIAN)
        settings.activeProfileId.flatMapLatest { profileId ->
            if (profileId < 0) emptyFlow<List<Long>>() else combine(
                sourceDao.observeForProfile(profileId),
                settings.homeConfig(profileId),
                settings.metadataConfigFlow,
            ) { sources, home, metadata ->
                if (HomeRow.TRENDING in home.hidden || !metadata.enabled) emptyList<Long>()
                else sources.filter { it.lastSyncAt != null }.map { it.id }
            }
        }.distinctUntilChanged().collectLatest { sourceIds: List<Long> ->
            // The import that has just stamped the playlist is still finishing; a sync may also start the build.
            delay(SETTLE_MS)
            sourceIds.forEach { id ->
                if (id !in asked && (newLanguage || trendingDao.getState(id) == null)) {
                    asked += id
                    scheduler.enqueueTrendingRefresh(id, force = newLanguage)
                }
            }
            if (sourceIds.isNotEmpty()) prefs.edit { putBoolean(LANGUAGE_KEY, true) }
        }
    }

    private companion object {
        const val SETTLE_MS = 15_000L
        const val LANGUAGE_KEY = "trending_pt_br"
        const val BRAZILIAN = "pt-BR"
    }
}
