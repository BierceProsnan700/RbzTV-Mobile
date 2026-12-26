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
import tv.own.owntv.mobile.titles.FilmLengths
import tv.own.owntv.mobile.titles.KnownTitle
import tv.own.owntv.mobile.titles.MovieGenres
import tv.own.owntv.mobile.titles.SeriesGenres
import tv.own.owntv.mobile.titles.TitleIndex
import tv.own.owntv.mobile.ui.AdultContent
import tv.own.owntv.mobile.ui.screens.live.SourceQualities

/** The other copies of a film or a show, in every playlist in use, that the profile may see. */
class VodCopies(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
    private val movieGenres: MovieGenres,
    private val seriesGenres: SeriesGenres,
    private val qualities: SourceQualities,
    private val lengths: FilmLengths,
) {
    /** The other copies of [film] in its language, best picture first. One that may be another film is none. */
    suspend fun ofFilm(film: MovieEntity): List<MovieEntity> {
        val subtitled = MovieName.isSubtitled(film.name)
        return allOf(film).same.filter { it.id != film.id && MovieName.isSubtitled(it.name) == subtitled }.sortedByDescending { it.qualityRank }
    }

    /** Every copy of [film], itself included. */
    suspend fun allOf(film: MovieEntity): TitleCopies<MovieEntity> {
        val index = movieGenres.index()
        val found = find(MediaType.MOVIE, film.name, film.year, index, { words, ids -> movieDao.searchListFts(words, ids, LOOKED_AT) }, { it.id }, { CustomizeKeys.movie(it) }, { it.categoryId })
            .let { list -> if (list.any { it.id == film.id }) list else list + film }
        val namesakes = found.associate { it.id to index.namesakesOf(it.name, it.year) }
        val numbers = found.associate { it.id to (index.idOf(it.name, it.year, it.posterUrl).takeIf { id -> id != 0 } ?: byLength(it, namesakes.getValue(it.id))) }
        return MovieGrouping.copiesOf(film, found, { it.name }, { it.year }, { numbers[it.id] ?: 0 }, { namesakes[it.id].orEmpty().isNotEmpty() })
    }

    private suspend fun byLength(film: MovieEntity, namesakes: List<KnownTitle>): Int {
        if (namesakes.isEmpty()) return 0
        val seconds = film.durationSecs?.takeIf { it > 0 } ?: qualities.lengthOf(film.streamUrl) ?: return 0
        return lengths.idOf(seconds, namesakes)
    }

    /** The other entries of [show] ("Show" and "Show [L]"), in any language. */
    suspend fun ofShow(show: SeriesEntity): List<SeriesEntity> {
        val index = seriesGenres.index()
        return find(MediaType.SERIES, show.name, show.year, index, { words, ids -> seriesDao.searchListFts(words, ids, LOOKED_AT) }, { it.id }, { CustomizeKeys.series(it) }, { it.categoryId })
            .let { found ->
                MovieGrouping.copiesOf(show, found, { it.name }, { it.year }, { index.idOf(it.name, it.year, it.posterUrl) }, { index.namesakesOf(it.name, it.year).isNotEmpty() }).same
            }
            .filter { it.id != show.id }
    }

    private suspend fun <T> find(
        type: MediaType,
        name: String,
        year: Int?,
        index: TitleIndex,
        search: suspend (words: String, sourceIds: List<Long>) -> List<T>,
        itemId: (T) -> Long,
        itemKey: (T) -> String,
        categoryOf: (T) -> Long?,
    ): List<T> = withContext(Dispatchers.IO) {
        val active = activeProfileSources(settings, sourceDao).first()
        val ids = active.sourceIdsFor(type).ifEmpty { return@withContext emptyList() }
        val searches = searchesFor(name, year, index).ifEmpty { return@withContext emptyList() }
        // A category a lock keeps shut counts as hidden here.
        val cust = customize.observeVisible(active.profileId, type).first()
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(
            categoryDao.observe(ids, type).first(), cust.hiddenCategories, AdultContent.hides(profileDao.getById(active.profileId)),
        )
        searches.flatMap { search(it, ids) }.distinctBy(itemId).filter { itemKey(it) !in cust.hiddenItems && (categoryOf(it) == null || categoryOf(it) !in hidden) }
    }

    companion object {
        /** Names starting with the title's words that are read to find its copies. */
        private const val LOOKED_AT = 400

        /** The searches that bring every copy of [name]: its own words, then its other names on TMDB. */
        fun searchesFor(name: String, year: Int?, index: TitleIndex): List<String> =
            (listOf(MovieName.clean(name)) + index.searchesFor(index.idOf(name, year))).mapNotNull(SearchReader::ftsQuery).distinct()
    }
}
