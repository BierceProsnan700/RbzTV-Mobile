package tv.own.owntv.mobile.playlist

import androidx.paging.PagingSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.flatMapLatest
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.SyncActivityTracker
import tv.own.owntv.core.sync.TrendingActivityTracker
import tv.own.owntv.mobile.ui.AdultContent

/** What Home shows while the playlists are read and Now Trending is built: [ready] of [total] playlists, and posters. */
data class PreparingLibrary(val ready: Int, val total: Int, val posters: List<String> = emptyList())

/** Follows the playlists of the active profile until they are in and Now Trending has had its turn. */
class LibraryPreparation(
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val categoryDao: CategoryDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val customize: CustomizationStore,
    private val catalog: SyncActivityTracker,
    private val trending: TrendingActivityTracker,
) {
    /** Null when nothing is being prepared. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<PreparingLibrary?> = busy().flatMapLatest { busy ->
        if (!busy) flowOf(null) else combine(progress(), posters()) { (ready, total), posters -> PreparingLibrary(ready, total, posters) }
    }.distinctUntilChanged()

    /** One playlist follows another, and the trending build waits a little after the last: a short pause is not the end. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun busy(): Flow<Boolean> {
        var wasBusy = false
        return combine(catalog.active, trending.active) { syncs, builds -> syncs.isNotEmpty() || builds.isNotEmpty() }
            .distinctUntilChanged()
            .transformLatest { busy ->
                if (!busy && wasBusy) delay(PAUSE_MS)
                wasBusy = busy
                emit(busy)
            }
            .distinctUntilChanged()
    }

    private fun progress(): Flow<Pair<Int, Int>> = combine(activeProfileSources(settings, sourceDao), catalog.active) { active, syncs ->
        val ids = active.sources.map { it.id }.toSet()
        active.sources.count { it.lastSyncAt != null && it.id !in syncs } to ids.size
    }.distinctUntilChanged()

    /** Asked again until there are enough, and then left alone, so the row does not jump. */
    private fun posters(): Flow<List<String>> = flow {
        emit(emptyList())
        while (true) {
            val found = try {
                find()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            if (found.size >= MIN_POSTERS) emit(found)
            if (found.size >= ENOUGH) break
            delay(AGAIN_MS)
        }
    }

    /** A few posters of each category, films and shows in turn, without what the profile hides. */
    private suspend fun find(): List<String> {
        val active = activeProfileSources(settings, sourceDao).first()
        val ids = active.sources.map { it.id }
        val profile = profileDao.getById(settings.activeProfileIdNow()) ?: return emptyList()
        if (ids.isEmpty()) return emptyList()
        val perCategory = listOf(MediaType.MOVIE, MediaType.SERIES).flatMap { type ->
            val categories = categoryDao.observe(ids, type).first()
            val hiddenKeys = customize.observeVisible(profile.id, type).first().hiddenCategories
            val hidden = AdultCategoryClassifier.hiddenCategoryIds(categories, hiddenKeys, AdultContent.hides(profile))
            categories.filter { it.id !in hidden }.shuffled().take(CATEGORIES).map { category ->
                val skip = (0..SKIP).random()
                if (type == MediaType.MOVIE) page(movieDao.pagingByCategoryRating(category.id), skip) { it.posterUrl }
                else page(seriesDao.pagingByCategoryRating(category.id), skip) { it.posterUrl }
            }
        }
        return interleave(perCategory).take(MAX_POSTERS)
    }

    private suspend fun <T : Any> page(source: PagingSource<Int, T>, skip: Int, poster: (T) -> String?): List<String> {
        suspend fun from(key: Int) = (source.load(PagingSource.LoadParams.Refresh(key, PER_CATEGORY, false)) as? PagingSource.LoadResult.Page)?.data.orEmpty()
        return from(skip).ifEmpty { from(0) }.mapNotNull(poster)
    }

    internal companion object {
        private const val PAUSE_MS = 20_000L
        private const val AGAIN_MS = 4_000L
        private const val CATEGORIES = 10
        private const val PER_CATEGORY = 6
        private const val SKIP = 60
        const val MIN_POSTERS = 6
        private const val ENOUGH = 18
        private const val MAX_POSTERS = 40

        /** The first of each list, then the second of each…, web pictures only and each once. */
        fun interleave(lists: List<List<String>>): List<String> {
            val longest = lists.maxOfOrNull { it.size } ?: 0
            return (0 until longest).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
                .filter { it.startsWith("http", ignoreCase = true) }
                .distinct()
        }
    }
}
