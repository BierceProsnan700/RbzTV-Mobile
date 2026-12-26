package tv.own.owntv.mobile.titles

import android.content.Context
import java.io.File
import java.time.Year
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.anime.objects
import tv.own.owntv.mobile.metadata.OwnTmdb
import tv.own.owntv.mobile.movies.MovieGenre
import tv.own.owntv.mobile.playback.DataSaverGate
import tv.own.owntv.mobile.series.SeriesGenre
import tv.own.owntv.mobile.ui.screens.library.MovieGrouping
import tv.own.owntv.mobile.ui.screens.library.MovieName

/** A category the app sorts titles into by itself. */
interface TitleGenre {
    /** Whether a title whose genres are the bits of [mask] is in it. */
    fun isIn(mask: Int): Boolean
}

/** A film or a show of the playlists, as listed: what its genre and its place in a list depend on. */
data class ListedTitle(val id: Long, val name: String, val year: Int?, val rating: Double?, val addedAt: Long?, val folder: Long? = null, val poster: String? = null)

/** The titles of each genre, in the playlists' order, and how many different ones they are. [isSettled]: read at least once. */
data class TitleShelves<G>(
    val titles: Map<G, List<ListedTitle>> = emptyMap(),
    val counts: Map<G, Int> = emptyMap(),
    val isSettled: Boolean = false,
)

/** What tells TMDB's films from its shows: where they are asked for and how an answer is written. */
internal class TitleKind<G : TitleGenre>(
    val folder: String,
    val genres: List<G>,
    val path: String,
    val slices: (thisYear: Int) -> List<TitleSlice>,
    val nameFields: List<String>,
    val dateField: String,
    val laterYears: Boolean,
    /** Whether TMDB keeps its titles in collections: a film and its sequels. */
    val collections: Boolean,
    val maskOf: (genres: List<Int>, language: String?) -> Int,
)

/** The films by [MovieGenre]. */
class MovieGenres(context: Context, tmdb: OwnTmdb, dataSaver: DataSaverGate, settings: SettingsRepository) : TitleGenres<MovieGenre>(
    context, tmdb, dataSaver, settings,
    TitleKind("films", MovieGenre.entries, "movie", TitleSlice::movies, listOf("title", "original_title"), "release_date", laterYears = false, collections = true) { ids, _ -> MovieGenre.maskOf(ids) },
) {
    init {
        // The list of the versions before, which did not keep TMDB's numbers.
        File(context.filesDir, "movies").listFiles().orEmpty().filter { it.name.endsWith(".bin") || it.name == "answers.json" }.forEach { it.delete() }
    }
}

/** The shows by [SeriesGenre]. */
class SeriesGenres(context: Context, tmdb: OwnTmdb, dataSaver: DataSaverGate, settings: SettingsRepository) : TitleGenres<SeriesGenre>(
    context, tmdb, dataSaver, settings,
    TitleKind("shows", SeriesGenre.entries, "tv", TitleSlice::series, listOf("name", "original_name"), "first_air_date", laterYears = true, collections = false, SeriesGenre::maskOf),
)

/**
 * Sorts the playlists' titles by TMDB's genres, and tells which of them are the same one under other names. Asking for
 * tens of thousands one by one would take hours, so the phone first downloads the titles people know, twenty to an
 * answer, and finds the playlists' names in them. Only the names left over are searched. All of it is kept, and goes
 * on while other screens are open.
 */
abstract class TitleGenres<G : TitleGenre> internal constructor(
    context: Context,
    private val tmdb: OwnTmdb,
    private val dataSaver: DataSaverGate,
    private val settings: SettingsRepository,
    private val kind: TitleKind<G>,
) {
    private val dir = File(File(context.filesDir, "tmdb"), kind.folder)
    private val answersFile = File(dir, "answers2.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Named(val title: ListedTitle, val folded: String, val year: Int?) {
        val key: String get() = TitleIndex.keyOf(folded, year)
    }

    /** What the genres are read from, replaced as more is learned; null until read from this phone. */
    private val known = MutableStateFlow<TitleIndex?>(null)

    private val gate = Mutex()
    private var learning: Job? = null
    private var learned: List<ListedTitle> = emptyList()
    private var named: List<Named> = emptyList()

    private val opening = lazy { scope.launch { index() } }

    /** What is known by now, as it changes; null until read from this phone. */
    fun current(): StateFlow<TitleIndex?> = known.also { opening.value }

    /** What is known by now, read from this phone the first time. */
    suspend fun index(): TitleIndex = known.value ?: withContext(Dispatchers.IO) { gate.withLock { opened() } }

    private fun opened(): TitleIndex = known.value ?: indexOf(readCatalogue(), readAnswers()).also { known.value = it }

    private fun indexOf(catalogue: TitleCatalogue, answers: Map<String, TitleAnswer>) = TitleIndex(catalogue, answers, kind.laterYears)

    /** The shelves of [titles]: what is known now, then again as TMDB tells more. */
    fun shelves(titles: List<ListedTitle>): Flow<TitleShelves<G>> = flow {
        val list = gate.withLock {
            opened()
            if (titles != learned) {
                learning?.cancelAndJoin()
                named = titles.map { Named(it, TitleCatalogue.fold(MovieName.clean(it.name)), TitleIndex.yearOf(it.name, it.year)) }
                learned = titles
            }
            if (learning?.isActive != true) learning = named.let { scope.launch { learn(it) } }
            named
        }
        emitAll(known.map { sorted(list, it!!) })
    }.flowOn(Dispatchers.IO)

    /** A title not looked for yet is on no shelf: only one TMDB does not know is among the others. */
    private fun sorted(titles: List<Named>, index: TitleIndex): TitleShelves<G> {
        val grouping = MovieGrouping(index, isFilm = kind.collections)
        val placed = titles.mapNotNull { t -> index.match(t.folded, t.year)?.let { Triple(t.title, it.mask, grouping.shows(t.title.id, t.title.name, t.title.year, t.title.poster)) } }
        val lists = kind.genres.associateWith { genre -> placed.filter { genre.isIn(it.second) } }.filterValues { it.isNotEmpty() }
        return TitleShelves(lists.mapValues { (_, l) -> l.map { it.first } }, lists.mapValues { (_, l) -> l.count { it.third } }, isSettled = true)
    }

    private suspend fun learn(titles: List<Named>) {
        if (titles.isEmpty() || !tmdb.isAvailable() || (dataSaver.isMetered() && settings.dataSaverNow())) return
        if (download()) search(titles)
    }

    /** Brings the parts of TMDB's list that are missing or old. False when TMDB does not answer. */
    private suspend fun download(): Boolean = coroutineScope {
        val now = System.currentTimeMillis()
        // The answers of the versions before, which did not keep the posters.
        File(dir, "answers.json").delete()
        val due = kind.slices(Year.now().value).filter { slice ->
            val file = fileOf(slice)
            now - file.lastModified() > (if (slice.isRecent) KEEP_RECENT_MS else KEEP_MS) || runCatching { !TitleCatalogue.isCurrent(file.inputStream()) }.getOrDefault(true)
        }
        val requests = Semaphore(AT_ONCE)
        val silent = AtomicInteger()
        val done = AtomicInteger()
        due.map { slice ->
            async {
                val titles = titlesOf(slice, requests, silent) ?: return@async
                write(fileOf(slice)) { TitleCatalogue.write(titles, it.outputStream()) }
                if (done.incrementAndGet() % TELL_EVERY_SLICES == 0) tellCatalogue()
            }
        }.awaitAll()
        if (done.get() % TELL_EVERY_SLICES != 0) tellCatalogue()
        silent.get() < MAX_SILENT
    }

    private fun tellCatalogue() {
        known.value = indexOf(readCatalogue(), known.value?.answers.orEmpty())
    }

    /** The titles of [slice], each under its name here and its original one. Null when a page is missing. */
    private suspend fun titlesOf(slice: TitleSlice, requests: Semaphore, silent: AtomicInteger): List<KnownTitle>? = coroutineScope {
        suspend fun page(number: Int): JSONObject? = requests.withPermit {
            // Offline, or TMDB is busy: the rest waits for the next visit.
            if (silent.get() >= MAX_SILENT) return@withPermit null
            ask("discover/${kind.path}", slice.query + mapOf("language" to LANGUAGE, "sort_by" to "vote_count.desc", "page" to "$number"))
                .also { if (it == null) silent.incrementAndGet() else silent.set(0) }
        }
        val first = page(1) ?: return@coroutineScope null
        val rest = (2..first.optInt("total_pages").coerceAtMost(MAX_PAGES)).map { async { page(it) } }.awaitAll()
        if (null in rest) return@coroutineScope null
        (listOf(first) + rest.filterNotNull()).flatMap { it.optJSONArray("results").objects() }.map(::titleOf)
    }

    /** Looks for the names the list does not have, a few at a time, each asked once. */
    private suspend fun search(titles: List<Named>) {
        val start = known.value ?: return
        val answers = HashMap(start.answers)
        val missing = titles.distinctBy { it.key }.filter { it.folded.isNotEmpty() && start.match(it.folded, it.year) == null }
        var untold = 0
        fun tell() {
            if (untold == 0) return
            untold = 0
            write(answersFile) { it.writeText(TitleAnswers.write(answers, missesSince())) }
            known.value = indexOf(known.value?.catalogue ?: start.catalogue, HashMap(answers))
        }
        try {
            for (some in missing.chunked(SEARCHES_AT_ONCE)) {
                val found = coroutineScope { some.map { f -> async { f.key to searched(f, start) } }.awaitAll() }
                found.forEach { (key, answer) -> if (answer != null) { answers[key] = answer; untold++ } }
                if (found.all { it.second == null }) break
                if (untold >= TELL_EVERY_NAMES) tell()
                delay(SPACING_MS)
            }
        } finally {
            tell()
        }
    }

    /** What [title] is by a search; null when TMDB did not answer. */
    private suspend fun searched(title: Named, index: TitleIndex): TitleAnswer? {
        // "BR | Duna 4K": what is before and after the title goes only here, where a few names are read.
        val query = TitleNormalizer.normalize(MovieName.clean(title.title.name)).query.ifBlank { return TitleAnswer.MISSING }
        val folded = TitleCatalogue.fold(query)
        index.catalogue.find(folded, title.year, kind.laterYears)?.let { return TitleAnswer(it, index.catalogue.namesOf(it.id), index.catalogue.posterOf(it.id).orEmpty()) }
        if (kind.collections) Sequels.split(query)?.let { (base, number) ->
            val parts = partsOf(base) ?: return null
            Sequels.pick(base, number, title.year, parts)?.let { return TitleAnswers.answerOf(it) }
        }
        val hits = ask("search/${kind.path}", mapOf("query" to query, "language" to LANGUAGE))?.let { it.optJSONArray("results").objects() } ?: return null
        return TitleAnswers.pick(folded, title.year, hits.map(::titleOf))
    }

    private val collections = ConcurrentHashMap<String, List<KnownTitle>>()

    /** The films of the collection called [base] in the order they came out, none without one; null when TMDB did not answer. */
    private suspend fun partsOf(base: String): List<KnownTitle>? {
        val key = TitleCatalogue.fold(base)
        collections[key]?.let { return it }
        // "Velozes e Furiosos" is "Velozes & Furiosos" there, and a search does not take one for the other.
        val id = listOf(base, base.replace(AND, " & ")).distinct().firstNotNullOfOrNull { query ->
            val hits = (ask("search/collection", mapOf("query" to query, "language" to LANGUAGE)) ?: return null).optJSONArray("results").objects()
            hits.firstOrNull { hit -> listOf("name", "original_name").any { Sequels.isCollection(hit.optString(it), base) } }?.optInt("id")
        }
        val parts = if (id == null) emptyList() else {
            (ask("collection/$id", mapOf("language" to LANGUAGE)) ?: return null).optJSONArray("parts").objects()
                .filter { yearOf(it) != null }.sortedBy { it.optString(kind.dateField) }.map(::titleOf)
        }
        return parts.also { collections[key] = it }
    }

    private suspend fun ask(path: String, query: Map<String, String>): JSONObject? = try {
        tmdb.get(path, query)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun titleOf(hit: JSONObject) = KnownTitle(
        hit.optInt("id"), yearOf(hit) ?: 0, maskOf(hit), hit.optInt("vote_count"), namesIn(hit),
        if (hit.isNull(POSTER)) "" else hit.optString(POSTER),
    )

    private fun namesIn(hit: JSONObject): List<String> =
        kind.nameFields.map { TitleCatalogue.spaced(hit.optString(it)) }.filter { it.isNotEmpty() }.distinct()

    private fun yearOf(hit: JSONObject): Int? = hit.optString(kind.dateField).take(4).toIntOrNull()

    private fun maskOf(hit: JSONObject): Int =
        kind.maskOf(hit.optJSONArray("genre_ids")?.let { a -> List(a.length()) { a.optInt(it) } }.orEmpty(), hit.optString("original_language"))

    private fun fileOf(slice: TitleSlice) = File(dir, slice.name + SLICE_FILE)

    /** The kept slices, one of a damaged file being asked for again. */
    private fun readCatalogue(): TitleCatalogue = TitleCatalogue(
        dir.listFiles().orEmpty().filter { it.name.endsWith(SLICE_FILE) }.flatMap { file ->
            runCatching { TitleCatalogue.read(file.inputStream()) }.getOrElse { file.delete(); emptyList() }
        },
    )

    private fun readAnswers(): Map<String, TitleAnswer> {
        val text = runCatching { answersFile.readText() }.getOrNull() ?: return emptyMap()
        // New titles reach TMDB: what was not there is asked again some day.
        return TitleAnswers.read(text) { since -> isOld(since) }
    }

    /** When the oldest of the kept misses may date from. */
    private fun missesSince(): Long =
        runCatching { JSONObject(answersFile.readText()).optLong("t") }.getOrNull()?.takeIf { !isOld(it) } ?: System.currentTimeMillis()

    private fun isOld(since: Long) = System.currentTimeMillis() - since > KEEP_MISS_MS

    /** Whole or not at all: the app may be closed at any moment. */
    private fun write(file: File, content: (File) -> Unit) {
        runCatching {
            dir.mkdirs()
            val part = File(dir, file.name + ".part")
            content(part)
            part.renameTo(file)
        }
    }

    private companion object {
        const val LANGUAGE = "pt-BR"
        const val POSTER = "poster_path"
        val AND = Regex(" e ", RegexOption.IGNORE_CASE)
        const val SLICE_FILE = ".bin"
        const val MAX_PAGES = 500

        /** TMDB takes about forty requests a second. */
        const val AT_ONCE = 6
        const val SEARCHES_AT_ONCE = 4
        const val SPACING_MS = 250L
        const val MAX_SILENT = 3

        /** Between two updates of the shelves, so they do not move under the finger all the time. */
        const val TELL_EVERY_SLICES = 40
        const val TELL_EVERY_NAMES = 400

        const val DAY_MS = 24 * 60 * 60_000L
        const val KEEP_RECENT_MS = 14 * DAY_MS
        const val KEEP_MS = 180 * DAY_MS
        const val KEEP_MISS_MS = 60 * DAY_MS
    }
}
