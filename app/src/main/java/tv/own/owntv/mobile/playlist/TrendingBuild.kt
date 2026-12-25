package tv.own.owntv.mobile.playlist

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.TrendingDao
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.TrendingActivityTracker
import tv.own.owntv.core.trending.TrendingRefreshOutcome
import tv.own.owntv.core.trending.TrendingRepository

/**
 * Builds Now Trending inside the app whenever a playlist has been synced and core has not built it since.
 *
 * Core leaves the build to a WorkManager job that asks for `CONNECTED`, which waits for a network Android has
 * validated. Behind some VPNs that never comes: the playlist sync asks for any network and runs, and the row
 * stays "waiting for a sync" for good. Adding an M3U playlist, or switching the row on, starts no build at all.
 *
 * It also asks TMDB for Brazilian titles, once, where no language was chosen: core's default is English, and
 * a playlist that says "Duna: Parte Dois" never matches "Dune: Part Two".
 */
class TrendingBuild(
    private val repository: TrendingRepository,
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val trendingDao: TrendingDao,
    private val tracker: TrendingActivityTracker,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val oneAtATime = Mutex()
    private val _step = MutableStateFlow<String?>(null)

    /** The step a build is on, or the error that ended the last one; null when there is nothing to say. */
    val step: StateFlow<String?> = _step.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun watch(prefs: SharedPreferences) {
        if (!prefs.getBoolean(LANGUAGE_KEY, false)) {
            if (settings.metadataLanguage.first().isBlank()) settings.setMetadataLanguage(BRAZILIAN)
            prefs.edit { putBoolean(LANGUAGE_KEY, true) }
        }
        settings.activeProfileId.flatMapLatest { profileId ->
            if (profileId < 0) emptyFlow<Map<Long, Long>>() else combine(
                sourceDao.observeForProfile(profileId),
                settings.homeConfig(profileId),
                settings.metadataConfigFlow,
            ) { sources, home, metadata ->
                if (HomeRow.TRENDING in home.hidden || !metadata.enabled) emptyMap<Long, Long>()
                else sources.mapNotNull { source -> source.lastSyncAt?.let { source.id to it } }.toMap()
            }
        }.distinctUntilChanged().collectLatest { synced: Map<Long, Long> ->
            // The sync that has just stamped the playlist is still finishing, and core's own job may be starting.
            delay(SETTLE_MS)
            synced.forEach { (id, syncedAt) ->
                val state = trendingDao.getState(id)
                if (state == null || state.lastAttemptAt < syncedAt) build(id, newTitles = false)
            }
        }
    }

    /** Asks TMDB again and matches [sourceIds], without waiting for core's timer. */
    fun rebuild(sourceIds: List<Long>) {
        sourceIds.forEach { build(it, newTitles = true) }
    }

    /** Runs in this class's own scope, so neither a closed page nor another sync cuts a build short. */
    private fun build(sourceId: Long, newTitles: Boolean) {
        scope.launch {
            oneAtATime.withLock {
                val source = sourceDao.getById(sourceId) ?: return@withLock
                if (sourceId in tracker.active.value) return@withLock
                // A changed language only counts once the titles are asked for again.
                val stored = trendingDao.getState(sourceId)?.metadataLanguage
                val force = newTitles || (stored != null && stored != settings.metadataConfig().resolvedLanguage)
                tracker.started(sourceId, source.name)
                _step.value = null
                val outcome = try {
                    repository.refresh(sourceId, force = force) { _step.value = it.toString() }
                        .also { _step.value = null }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _step.value = listOfNotNull(_step.value, error.toString()).joinToString()
                    repository.recordUnexpectedFailure(sourceId)
                } finally {
                    tracker.dismiss(sourceId)
                }
                val built = outcome as? TrendingRefreshOutcome.Replaced ?: return@withLock
                if (built.eligible) {
                    tracker.finished(sourceId, source.name, itemCount = built.itemCount, eligible = true)
                }
            }
        }
    }

    private companion object {
        const val SETTLE_MS = 15_000L
        const val LANGUAGE_KEY = "trending_pt_br"
        const val BRAZILIAN = "pt-BR"
    }
}
