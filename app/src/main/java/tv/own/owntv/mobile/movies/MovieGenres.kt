package tv.own.owntv.mobile.movies

import android.content.Context
import java.io.File
import java.time.Year
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.anime.GenreCatalogue
import tv.own.owntv.mobile.anime.objects
import tv.own.owntv.mobile.metadata.OwnTmdb
import tv.own.owntv.mobile.playback.DataSaverGate
import tv.own.owntv.mobile.ui.screens.library.MovieGrouping
import tv.own.owntv.mobile.ui.screens.library.MovieName

/** A film of the playlists, as listed: what its genre and its place in a list depend on. */
data class ListedMovie(val id: Long, val name: String, val year: Int?, val rating: Double?, val addedAt: Long?)

/** The films of each genre, in the playlists' order, and how many different ones they are. [isSettled]: read at least once. */
data class MovieShelves(
    val films: Map<MovieGenre, List<ListedMovie>> = emptyMap(),
    val counts: Map<MovieGenre, Int> = emptyMap(),
    val isSettled: Boolean = false,
)

/**
 * Sorts the playlists' films by TMDB's genres. Asking for tens of thousands of films one by one would take hours, so
 * the phone first downloads the films people know, twenty to an answer, and finds the playlists' names in them. Only
 * the names left over are searched. All of it is kept, and goes on while other screens are open.
 */
class MovieGenres(
    context: Context,
    private val tmdb: OwnTmdb,
    private val dataSaver: DataSaverGate,
    private val settings: SettingsRepository,
) {
    private val dir = File(context.filesDir, "movies")
    private val answersFile = File(dir, "answers.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Known(val catalogue: MovieCatalogue, val answers: Map<String, Int>)

    private class Named(val film: ListedMovie, val folded: String, val year: Int?, val isFirst: Boolean) {
        /** What the answer of a search is kept under. */
        val key: String get() = folded + "|" + (year ?: "")
    }

    /** What the genres are read from, replaced as more is learned; null until read from this phone. */
    private val known = MutableStateFlow<Known?>(null)

    private val gate = Mutex()
    private var learning: Job? = null
    private var learned: List<ListedMovie> = emptyList()
    private var named: List<Named> = emptyList()

    /** The shelves of [films]: what is known now, then again as TMDB tells more. */
    fun shelves(films: List<ListedMovie>): Flow<MovieShelves> = flow {
        val list = gate.withLock {
            if (known.value == null) known.value = Known(readCatalogue(), readAnswers())
            if (films != learned) {
                learning?.cancelAndJoin()
                named = namesOf(films)
                learned = films
            }
            if (learning?.isActive != true) learning = named.let { scope.launch { learn(it) } }
            named
        }
        emitAll(known.map { sorted(list, it!!) })
    }.flowOn(Dispatchers.IO)

    private fun namesOf(films: List<ListedMovie>): List<Named> {
        val grouping = MovieGrouping()
        return films.map { f ->
            Named(f, MovieCatalogue.fold(MovieName.clean(f.name)), MovieName.year(f.name) ?: f.year?.takeIf { it > 0 }, grouping.shows(f.id, f.name, f.year))
        }
    }

    /** A film not looked for yet is on no shelf: only one TMDB does not know is among the others. */
    private fun sorted(films: List<Named>, known: Known): MovieShelves {
        val masks = films.mapNotNull { f -> (known.catalogue.find(f.folded, f.year) ?: known.answers[f.key])?.let { f to maxOf(it, 0) } }
        val lists = MovieGenre.entries.associateWith { genre -> masks.filter { genre.isIn(it.second) }.map { it.first } }.filterValues { it.isNotEmpty() }
        return MovieShelves(lists.mapValues { (_, l) -> l.map { it.film } }, lists.mapValues { (_, l) -> l.count { it.isFirst } }, isSettled = true)
    }

    private suspend fun learn(films: List<Named>) {
        if (films.isEmpty() || !tmdb.isAvailable() || (dataSaver.isMetered() && settings.dataSaverNow())) return
        if (download()) search(films)
    }

    /** Brings the parts of TMDB's list that are missing or old. False when TMDB does not answer. */
    private suspend fun download(): Boolean = coroutineScope {
        val now = System.currentTimeMillis()
        val due = MovieSlice.all(Year.now().value).filter { now - fileOf(it).lastModified() > if (it.isRecent) KEEP_RECENT_MS else KEEP_MS }
        val requests = Semaphore(AT_ONCE)
        val silent = AtomicInteger()
        val done = AtomicInteger()
        due.map { slice ->
            async {
                val films = filmsOf(slice, requests, silent) ?: return@async
                write(fileOf(slice)) { MovieCatalogue.write(films, it.outputStream()) }
                if (done.incrementAndGet() % TELL_EVERY_SLICES == 0) tellCatalogue()
            }
        }.awaitAll()
        if (done.get() % TELL_EVERY_SLICES != 0) tellCatalogue()
        silent.get() < MAX_SILENT
    }

    private fun tellCatalogue() {
        val catalogue = readCatalogue()
        known.update { Known(catalogue, it?.answers.orEmpty()) }
    }

    /** The films of [slice], each under its name here and its original one. Null when a page is missing. */
    private suspend fun filmsOf(slice: MovieSlice, requests: Semaphore, silent: AtomicInteger): List<NamedMovie>? = coroutineScope {
        suspend fun page(number: Int): JSONObject? = requests.withPermit {
            // Offline, or TMDB is busy: the rest waits for the next visit.
            if (silent.get() >= MAX_SILENT) return@withPermit null
            ask("discover/movie", slice.query + mapOf("language" to LANGUAGE, "sort_by" to "vote_count.desc", "page" to "$number"))
                .also { if (it == null) silent.incrementAndGet() else silent.set(0) }
        }
        val first = page(1) ?: return@coroutineScope null
        val rest = (2..first.optInt("total_pages").coerceAtMost(MAX_PAGES)).map { async { page(it) } }.awaitAll()
        if (null in rest) return@coroutineScope null
        (listOf(first) + rest.filterNotNull()).flatMap { it.optJSONArray("results").objects() }.flatMap { film ->
            val year = yearOf(film)
            val mask = maskOf(film)
            namesIn(film).map { NamedMovie(GenreCatalogue.hash(it), year ?: 0, mask, film.optInt("vote_count")) }
        }
    }

    /** Looks for the names the list does not have, a few at a time, each asked once. */
    private suspend fun search(films: List<Named>) {
        val start = known.value ?: return
        val answers = HashMap(start.answers)
        val missing = films.distinctBy { it.key }.filter { it.folded.isNotEmpty() && it.key !in answers && start.catalogue.find(it.folded, it.year) == null }
        var untold = 0
        fun tell() {
            if (untold == 0) return
            untold = 0
            write(answersFile) { it.writeText(JSONObject().put("t", missesSince()).put("n", JSONObject(answers as Map<*, *>)).toString()) }
            val now = HashMap(answers)
            known.update { Known(it?.catalogue ?: start.catalogue, now) }
        }
        try {
            for (some in missing.chunked(SEARCHES_AT_ONCE)) {
                val found = coroutineScope { some.map { f -> async { f.key to searched(f, start.catalogue) } }.awaitAll() }
                found.forEach { (key, mask) -> if (mask != null) { answers[key] = mask; untold++ } }
                if (found.all { it.second == null }) break
                if (untold >= TELL_EVERY_NAMES) tell()
                delay(SPACING_MS)
            }
        } finally {
            tell()
        }
    }

    /** The genres of [film] by a search, [MISS] when TMDB has no such film, null when it did not answer. */
    private suspend fun searched(film: Named, catalogue: MovieCatalogue): Int? {
        // "BR | Duna 4K": what is before and after the title goes only here, where a few names are read.
        val query = TitleNormalizer.normalize(MovieName.clean(film.film.name)).query.ifBlank { return MISS }
        val folded = MovieCatalogue.fold(query)
        catalogue.find(folded, film.year)?.let { return it }
        val hits = ask("search/movie", mapOf("query" to query, "language" to LANGUAGE))?.let { it.optJSONArray("results").objects() } ?: return null
        val inYear = hits.filter { hit -> film.year != null && yearOf(hit)?.let { abs(it - film.year) <= MovieCatalogue.YEARS_APART } == true }
        val called = { hit: JSONObject -> folded in namesIn(hit) }
        // "Minha Mãe é uma Peça" is "Minha Mãe é uma Peça: O Filme" there.
        val begunBy = { hit: JSONObject -> folded.length >= MIN_START && namesIn(hit).any { it.startsWith(folded) } }
        val hit = inYear.firstOrNull(called) ?: hits.firstOrNull(called) ?: if (film.year != null) inYear.firstOrNull() else hits.firstOrNull(begunBy) ?: hits.singleOrNull()
        return hit?.let(::maskOf) ?: MISS
    }

    private suspend fun ask(path: String, query: Map<String, String>): JSONObject? = try {
        tmdb.get(path, query)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun namesIn(film: JSONObject): List<String> =
        listOf(film.optString("title"), film.optString("original_title")).map(MovieCatalogue::fold).filter { it.isNotEmpty() }.distinct()

    private fun yearOf(film: JSONObject): Int? = film.optString("release_date").take(4).toIntOrNull()

    private fun maskOf(film: JSONObject): Int = MovieGenre.maskOf(film.optJSONArray("genre_ids")?.let { a -> List(a.length()) { a.optInt(it) } }.orEmpty())

    private fun fileOf(slice: MovieSlice) = File(dir, slice.name + SLICE_FILE)

    /** The kept slices, one of a damaged file being asked for again. */
    private fun readCatalogue(): MovieCatalogue = MovieCatalogue(
        dir.listFiles().orEmpty().filter { it.name.endsWith(SLICE_FILE) }.flatMap { file ->
            runCatching { MovieCatalogue.read(file.inputStream()) }.getOrElse { file.delete(); emptyList() }
        },
    )

    private fun readAnswers(): Map<String, Int> {
        val saved = runCatching { JSONObject(answersFile.readText()) }.getOrNull() ?: return emptyMap()
        val names = saved.optJSONObject("n") ?: return emptyMap()
        // New films reach TMDB: what was not there is asked again some day.
        val old = isOld(saved.optLong("t"))
        return names.keys().asSequence().map { it to names.optInt(it, MISS) }.filter { !old || it.second != MISS }.toMap()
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
        const val SLICE_FILE = ".bin"
        const val MISS = -1
        const val MAX_PAGES = 500

        /** Letters that are enough to know a film by the start of its name. */
        const val MIN_START = 8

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
