package tv.own.owntv.mobile.picks

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.titles.MovieGenres
import tv.own.owntv.mobile.titles.SeriesGenres
import tv.own.owntv.mobile.ui.AdultContent
import tv.own.owntv.mobile.ui.screens.library.MovieName

/** A title of a row that the playlists have: the copy to open, and its nomination on the Oscars row. */
data class PickedTitle(
    val type: MediaType,
    val itemId: Long,
    val name: String,
    val posterUrl: String?,
    val rating: Double?,
    val year: Int?,
    val oscar: OscarFilm? = null,
)

/**
 * RbzTV's own rows on Home: the titles each one wants, as far as the playlists have them.
 *
 * Reading tens of thousands of names takes seconds, so each playlist is read once after it was updated, for all the
 * rows of its films or of its shows together, and what was found is kept. It is only a hint: ids change when a playlist is
 * updated, so every entry shown is matched again.
 */
class HomePicks(
    private val context: Context,
    private val topRated: TopRated,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
    private val movieGenres: MovieGenres,
    private val seriesGenres: SeriesGenres,
) {
    /** An entry of a playlist, a film or a show alike. */
    private class Entry(
        val id: Long, val name: String, val year: Int?, val poster: String?, val rating: Double?,
        val categoryId: Long?, val customizeKey: String, val quality: Int,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val oneAtATime = Mutex()
    private val dir = File(context.filesDir, "picks")
    private val found = ConcurrentHashMap<String, Map<Int, List<Long>>>()
    private val nominees by lazy { context.assets.open("oscars.tsv").bufferedReader().useLines(OscarFilm::read) }

    /** The titles of [row] for the active profile, in its order, [limit] at most. */
    suspend fun titles(row: PickRow, limit: Int = Int.MAX_VALUE): List<PickedTitle> = withContext(Dispatchers.Default) {
        val nominated = if (row == PickRow.OSCARS) nominees.associateBy { it.title.id } else emptyMap()
        val wanted = if (row == PickRow.OSCARS) nominees.map { it.title } else topRated.titles(row)
        val type = if (row == PickRow.TOP_SHOWS) MediaType.SERIES else MediaType.MOVIE
        val active = activeProfileSources(settings, sourceDao).first()
        val ids = active.sourceIdsFor(type)
        if (wanted.isEmpty() || ids.isEmpty()) return@withContext emptyList()
        val profile = profileDao.getById(active.profileId)
        val shown = if (profile?.isKids == true) wanted.filter { it.family } else wanted

        // A category a lock keeps shut counts as hidden here.
        val customized = customize.observeVisible(active.profileId, type).first()
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(
            categoryDao.observe(ids, type).first(), customized.hiddenCategories, AdultContent.hides(profile),
        )
        // After [wanted], so that titles just downloaded are among them. Both rows of films look for the same.
        val sought = if (type == MediaType.MOVIE) (nominees.map { it.title } + topRated.kept(PickRow.TOP_FILMS)).distinctBy { it.id } else wanted
        val matcher = WantedTitles(sought, isFilm = type == MediaType.MOVIE)
        val index = if (type == MediaType.MOVIE) movieGenres.index() else seriesGenres.index()
        val copies = active.sources.filter { it.id in ids }.map { copiesIn(it, type, sought, matcher) }

        val picked = mutableListOf<PickedTitle>()
        for (some in shown.filter { t -> copies.any { t.id in it } }.chunked(READ_AT_ONCE)) {
            val entries = read(type, some.flatMap { t -> copies.flatMap { it[t.id].orEmpty() } })
                .filter { it.customizeKey !in customized.hiddenItems && (it.categoryId == null || it.categoryId !in hidden) }
                .groupBy { matcher.match(it.name, it.year, it.poster, index)?.id }
            some.mapNotNullTo(picked) { t ->
                val best = entries[t.id]?.minWithOrNull(compareBy<Entry> { MovieName.isSubtitled(it.name) }.thenByDescending { it.quality }) ?: return@mapNotNullTo null
                PickedTitle(type, best.id, MovieName.clean(best.name), best.poster, best.rating, best.year ?: t.year, nominated[t.id])
            }
            if (picked.size >= limit) break
        }
        picked.take(limit)
    }

    /** The entries of [source] that are each title [sought], by its number. */
    private suspend fun copiesIn(source: SourceEntity, type: MediaType, sought: List<WantedTitle>, matcher: WantedTitles): Map<Int, List<Long>> {
        val synced = source.lastSyncAt ?: return emptyMap()
        val stamp = "$synced ${sought.map { it.id }.hashCode()}"
        val key = "${type.name.lowercase()}_${source.id}"
        found["$key $stamp"]?.let { return it }
        // In this class's own scope: leaving Home does not throw the reading away.
        return scope.async {
            oneAtATime.withLock {
                found["$key $stamp"]?.let { return@withLock it }
                val file = File(dir, key)
                val copies = runCatching { FoundFile.read(file.readText(), stamp) }.getOrNull() ?: scan(source, type, matcher).also { fresh ->
                    // Not while the playlist is being written: what was read may be half of it.
                    if (sourceDao.getById(source.id)?.lastSyncAt == synced) runCatching { dir.mkdirs(); file.writeText(FoundFile.write(fresh, stamp)) }
                }
                found.keys.removeAll { it.startsWith("$key ") }
                copies.also { found["$key $stamp"] = it }
            }
        }.await()
    }

    private suspend fun scan(source: SourceEntity, type: MediaType, matcher: WantedTitles): Map<Int, List<Long>> {
        val index = if (type == MediaType.MOVIE) movieGenres.index() else seriesGenres.index()
        val copies = HashMap<Int, MutableList<Long>>()
        categoryDao.observe(listOf(source.id), type).first().forEach { folder ->
            val entries = if (type == MediaType.MOVIE) movieDao.snapshotByCategoryManual(folder.id, NO_PROFILE, "", false, Int.MAX_VALUE).map(::entry)
            else seriesDao.snapshotByCategoryManual(folder.id, NO_PROFILE, "", false, Int.MAX_VALUE).map(::entry)
            entries.forEach { e -> matcher.match(e.name, e.year, e.poster, index)?.let { copies.getOrPut(it.id) { mutableListOf() } += e.id } }
        }
        return copies
    }

    private suspend fun read(type: MediaType, ids: List<Long>): List<Entry> = ids.chunked(IDS_AT_ONCE).flatMap { some ->
        if (type == MediaType.MOVIE) movieDao.getByIds(some).map(::entry) else seriesDao.getSeriesByIds(some).map(::entry)
    }

    private fun entry(m: MovieEntity) =
        Entry(m.id, m.name, m.year, m.posterUrl, m.rating, m.categoryId, CustomizeKeys.movie(m), m.qualityRank)

    private fun entry(s: SeriesEntity) =
        Entry(s.id, s.name, s.year, s.posterUrl, s.rating, s.categoryId, CustomizeKeys.series(s), s.qualityRank)

    private companion object {
        /** Titles whose copies are read together: a row on Home is one or two of these. */
        const val READ_AT_ONCE = 30

        /** SQLite takes 999 values in one question. */
        const val IDS_AT_ONCE = 500
        const val NO_PROFILE = -1L
    }
}

/** What was found in a playlist, as text: the stamp, then a title's number and its entries on each line. */
internal object FoundFile {
    fun write(copies: Map<Int, List<Long>>, stamp: String): String =
        (listOf(stamp) + copies.map { (id, entries) -> "$id ${entries.joinToString(" ")}" }).joinToString("\n")

    /** Null when it was written for another [stamp]. */
    fun read(text: String, stamp: String): Map<Int, List<Long>>? {
        val lines = text.lines()
        if (lines.first() != stamp) return null
        return lines.drop(1).filter { it.isNotBlank() }.associate { line -> line.split(' ').let { p -> p[0].toInt() to p.drop(1).map(String::toLong) } }
    }
}
