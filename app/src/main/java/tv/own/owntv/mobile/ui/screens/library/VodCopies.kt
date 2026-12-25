package tv.own.owntv.mobile.ui.screens.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

/** The other copies of a film or a show, in every playlist in use, that the profile may see. */
class VodCopies(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
) {
    /** The other copies of [film] in its language, best picture first. */
    suspend fun ofFilm(film: MovieEntity): List<MovieEntity> {
        val subtitled = MovieName.isSubtitled(film.name)
        return find(MediaType.MOVIE, film.name, { words, ids -> movieDao.searchListFts(words, ids, LOOKED_AT) }, { CustomizeKeys.movie(it) }, { it.categoryId })
            .let { MovieGrouping.copiesOf(film.name, film.year, it, { m -> m.name }, { m -> m.year }) }
            .filter { it.id != film.id && MovieName.isSubtitled(it.name) == subtitled }
            .sortedByDescending { it.qualityRank }
    }

    /** The other entries of [show] ("Show" and "Show [L]"), in any language. */
    suspend fun ofShow(show: SeriesEntity): List<SeriesEntity> =
        find(MediaType.SERIES, show.name, { words, ids -> seriesDao.searchListFts(words, ids, LOOKED_AT) }, { CustomizeKeys.series(it) }, { it.categoryId })
            .let { MovieGrouping.copiesOf(show.name, show.year, it, { s -> s.name }, { s -> s.year }) }
            .filter { it.id != show.id }

    private suspend fun <T> find(
        type: MediaType,
        name: String,
        search: suspend (words: String, sourceIds: List<Long>) -> List<T>,
        itemKey: (T) -> String,
        categoryOf: (T) -> Long?,
    ): List<T> = withContext(Dispatchers.IO) {
        val active = activeProfileSources(settings, sourceDao).first()
        val ids = active.sourceIdsFor(type).ifEmpty { return@withContext emptyList() }
        val words = SearchReader.ftsQuery(MovieName.clean(name)) ?: return@withContext emptyList()
        // A category a lock keeps shut counts as hidden here.
        val cust = customize.observeVisible(active.profileId, type).first()
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(
            categoryDao.observe(ids, type).first(), cust.hiddenCategories, profileDao.getById(active.profileId)?.isKids == true,
        )
        search(words, ids).filter { itemKey(it) !in cust.hiddenItems && (categoryOf(it) == null || categoryOf(it) !in hidden) }
    }

    private companion object {
        /** Names starting with the title's words that are read to find its copies. */
        const val LOOKED_AT = 400
    }
}
