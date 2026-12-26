package tv.own.owntv.mobile.anime

import android.content.Context
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.MetadataSearchResult
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.ui.screens.library.MovieName

/** A show of the playlist's anime folders, as listed. */
data class ListedAnime(val id: Long, val name: String, val year: Int?)

/** The shows of each genre, in the playlist's order, and how many different ones they are. */
data class GenreShelves(val shows: Map<AnimeGenre, List<Long>> = emptyMap(), val counts: Map<AnimeGenre, Int> = emptyMap())

/**
 * Sorts the playlist's anime by genre without asking anyone: the names and genres come with the app. Only a name
 * MyAnimeList does not know, usually the Brazilian one, is asked of TMDB for its original title, once, slowly and
 * with the answer kept, so the shelves are there at once and fill up over the first minutes.
 */
class AnimeGenres(
    private val context: Context,
    private val tmdb: MetadataProvider,
    private val settings: SettingsRepository,
) {
    private val catalogue by lazy { GenreCatalogue.read(context.assets.open("anime_genres.bin")) }
    private val file = File(File(context.filesDir, "mal"), "genres.json")
    private val gate = Mutex()
    private var kept: HashMap<String, Int>? = null

    /** The shelves of [shows]: what is known now, then again as TMDB tells more. */
    fun shelves(shows: List<ListedAnime>): Flow<GenreShelves> = flow {
        gate.withLock {
            val answers = kept ?: read().also { kept = it }
            val queries = shows.associate { it.id to TitleNormalizer.normalize(MovieName.clean(it.name)).query }
            val folded = queries.values.distinct().associateWith(AnimePicker::fold)
            val known = HashMap<String, Int?>()
            queries.values.forEach { q -> if (q !in known) known[q] = catalogue.find(GenreCatalogue.spellings(q)) }
            fun maskOf(query: String): Int = known[query] ?: answers[folded.getValue(query)]?.takeIf { it >= 0 } ?: 0
            fun sorted(): GenreShelves {
                val masks = shows.map { it.id to maskOf(queries.getValue(it.id)) }
                val lists = AnimeGenre.entries.associateWith { genre -> masks.filter { genre.isIn(it.second) }.map { it.first } }.filterValues { it.isNotEmpty() }
                return GenreShelves(lists, lists.mapValues { (_, ids) -> ids.mapTo(HashSet()) { folded.getValue(queries.getValue(it)) }.size })
            }
            emit(sorted())
            if (!settings.metadataMode.first().enrich) return@withLock
            val missing = shows.filter { known[queries.getValue(it.id)] == null }
                .distinctBy { folded.getValue(queries.getValue(it.id)) }
                .filter { s -> folded.getValue(queries.getValue(s.id)).let { it.isNotEmpty() && it !in answers } }
            var asked = 0
            var silent = 0
            try {
                for (show in missing) {
                    val query = queries.getValue(show.id)
                    val hits = ask(query, show.year ?: MovieName.year(show.name))
                    if (hits == null) {
                        // Offline, or TMDB is busy: the rest waits for the next visit.
                        if (++silent == MAX_SILENT) break
                        continue
                    }
                    silent = 0
                    answers[folded.getValue(query)] = original(query, hits)?.let { catalogue.find(it) } ?: MISS
                    if (++asked % TELL_EVERY == 0) {
                        write(answers)
                        emit(sorted())
                    }
                    delay(SPACING_MS)
                }
            } finally {
                if (asked > 0) write(answers)
            }
            if (asked % TELL_EVERY != 0) emit(sorted())
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun ask(query: String, year: Int?): List<MetadataSearchResult>? = try {
        tmdb.searchTv(query, year)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** The names of the result called [query], in the language of either; of the only result when there is one. */
    private fun original(query: String, hits: List<MetadataSearchResult>): List<String>? {
        val wanted = AnimePicker.fold(query)
        val hit = hits.firstOrNull { h -> listOfNotNull(h.title, h.originalTitle).any { AnimePicker.fold(it) == wanted } } ?: hits.singleOrNull()
        return hit?.let { listOfNotNull(it.originalTitle, it.title) }
    }

    private fun read(): HashMap<String, Int> {
        val saved = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return HashMap()
        // New anime come out: what was not one is asked again some day.
        val old = System.currentTimeMillis() - saved.optLong("t") > KEEP_MISS_MS
        val names = saved.optJSONObject("n") ?: return HashMap()
        return names.keys().asSequence().map { it to names.optInt(it, MISS) }.filter { !old || it.second != MISS }.toMap(HashMap())
    }

    private fun write(answers: Map<String, Int>) {
        runCatching {
            val since = runCatching { JSONObject(file.readText()).optLong("t") }.getOrDefault(0L)
                .takeIf { System.currentTimeMillis() - it < KEEP_MISS_MS } ?: System.currentTimeMillis()
            file.parentFile?.mkdirs()
            file.writeText(JSONObject().put("t", since).put("n", JSONObject(answers)).toString())
        }
    }

    private companion object {
        const val MISS = -1
        const val SPACING_MS = 250L
        const val MAX_SILENT = 3

        /** Between two updates of the shelves, so they do not move under the finger all the time. */
        const val TELL_EVERY = 200
        const val KEEP_MISS_MS = 60 * 24 * 60 * 60_000L
    }
}
