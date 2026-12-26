package tv.own.owntv.mobile.series

import android.content.Context
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.metadata.MetadataProvider

/**
 * Corrects a show's seasons when it is opened, in the app's own database: the playlist can change as often as it
 * likes, and an episode keeps its id, so progress and downloads stay. A refresh that writes the playlist's numbers
 * back is corrected the next time the show opens. Only the season and the number are written.
 */
class SeasonFixer(
    context: Context,
    private val seriesDao: SeriesDao,
    private val tmdb: MetadataProvider,
) {
    private val dir = File(context.filesDir, "seasons")

    /** Whether anything moved in the shows [seriesIds], all copies of TMDB's [tmdbId]. */
    suspend fun fix(seriesIds: List<Long>, tmdbId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val strange = seriesIds.map { seriesDao.episodesBySeriesOnce(it) }.filter { rows ->
                EpisodeNumbers.isStrange(rows.filter { it.episodeNumber > 0 }.groupBy({ it.seasonNumber }, { it.episodeNumber }).mapValues { it.value.toSet() })
            }
            if (strange.isEmpty()) return@withContext false
            val right = seasonsOf(tmdbId) ?: return@withContext false
            val moved = strange.flatMap { rows ->
                val moves = EpisodeNumbers.moves(rows.map { NumberedEpisode(it.id, it.seasonNumber, it.episodeNumber) }, right)
                rows.mapNotNull { row -> moves[row.id]?.let { row.copy(seasonNumber = it.season, episodeNumber = it.number) } }
            }
            if (moved.isNotEmpty()) seriesDao.updateEpisodes(moved)
            moved.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** TMDB's seasons with their episode numbers, kept for [KEEP_MS]; an older copy answers when TMDB does not. */
    private suspend fun seasonsOf(tmdbId: Int): Map<Int, List<Int>>? {
        val file = File(dir, "$tmdbId.json")
        val kept = runCatching { JSONObject(file.readText()) }.getOrNull()
        val age = System.currentTimeMillis() - (kept?.optLong("t") ?: 0)
        if (kept != null && age in 0 until KEEP_MS) return read(kept)
        val found = HashMap<Int, MutableList<Int>>()
        var first = 1
        while (first < MAX_SEASONS) {
            val asked = (first until first + AT_ONCE).toList()
            val episodes = tmdb.tvSeasonBundle(tmdbId, asked)
            if (episodes == null) {
                // No answer to the first is no answer; after that it may be a show of exactly 20 seasons.
                if (first == 1) return kept?.let(::read)
                break
            }
            episodes.filter { it.seasonNumber > 0 && it.episodeNumber > 0 }.forEach { found.getOrPut(it.seasonNumber) { ArrayList() } += it.episodeNumber }
            if (asked.last() !in found) break
            first += AT_ONCE
        }
        if (found.isEmpty()) return null
        val seasons = JSONObject()
        found.forEach { (season, numbers) -> seasons.put(season.toString(), JSONArray(numbers.distinct().sorted())) }
        runCatching {
            dir.mkdirs()
            file.writeText(JSONObject().put("t", System.currentTimeMillis()).put("s", seasons).toString())
        }
        return found.mapValues { it.value.distinct().sorted() }
    }

    private fun read(kept: JSONObject): Map<Int, List<Int>>? = kept.optJSONObject("s")?.let { s ->
        s.keys().asSequence().associate { key -> key.toInt() to s.getJSONArray(key).let { a -> (0 until a.length()).map(a::getInt) } }
    }

    private companion object {
        const val KEEP_MS = 3 * 24 * 60 * 60_000L

        /** The most seasons TMDB gives in one answer. */
        const val AT_ONCE = 20
        const val MAX_SEASONS = 60
    }
}
