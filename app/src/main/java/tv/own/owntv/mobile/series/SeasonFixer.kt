package tv.own.owntv.mobile.series

import android.content.Context
import java.io.File
import java.net.URLEncoder
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.metadata.MetadataConfig
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.TmdbProvider
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Corrects a show's seasons when it is opened, in the app's own database: the playlist can change as often as it
 * likes, and an episode keeps its id, so progress and downloads stay. A refresh that writes the playlist's numbers
 * back is corrected the next time the show opens. Only the season and the number are written.
 */
class SeasonFixer(
    context: Context,
    private val seriesDao: SeriesDao,
    private val tmdb: MetadataProvider,
    private val settings: SettingsRepository,
    private val http: HttpClient,
) {
    private val dir = File(context.filesDir, "seasons")

    /**
     * Whether anything moved in the shows [seriesIds], all copies of TMDB's [tmdbId]. An [anime] is also shown in the
     * order it aired: by TMDB's group for that, or where the broadcast stopped for long.
     */
    suspend fun fix(seriesIds: List<Long>, tmdbId: Int, anime: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val copies = seriesIds.map { id ->
                val rows = seriesDao.episodesBySeriesOnce(id)
                rows to rows.map { EpisodeNumbers.asListed(NumberedEpisode(it.id, it.seasonNumber, it.episodeNumber)) }.filter { it.season > 0 && it.number > 0 }
            }
            val strange = copies.filter { (_, listed) -> EpisodeNumbers.isStrange(listed.groupBy({ it.season }, { it.number }).mapValues { it.value.toSet() }) }
            if (strange.isEmpty() && !anime) return@withContext false
            val (right, days) = seasonsOf(tmdbId) ?: return@withContext false
            // Without an answer the order known from before stands.
            val parts = if (anime) partsOf(tmdbId) else null
            val group = parts?.let { AiredOrder.of(it, right, days) }
            val aired = when {
                !anime || (group != null && group.seasons > 1) -> group
                parts == null && seriesIds.any { it in AiredOrders.known.value } -> AiredOrders.known.value.getValue(seriesIds.first { it in AiredOrders.known.value })
                else -> AiredOrder.ofBreaks(right, days) ?: group
            }
            // A playlist in good seasons that TMDB joins in one has to be told which episodes those are.
            val toFix = if (!anime) strange else copies.filter { copy -> copy in strange || copy.second.any { it.number !in right[it.season].orEmpty() } }
            val moved = toFix.flatMap { (rows, _) ->
                val moves = EpisodeNumbers.moves(rows.map { NumberedEpisode(it.id, it.seasonNumber, it.episodeNumber) }, right, aired)
                rows.mapNotNull { row -> moves[row.id]?.let { row.copy(seasonNumber = it.season, episodeNumber = it.number) } }
            }
            if (moved.isNotEmpty()) seriesDao.updateEpisodes(moved)
            val reordered = anime && AiredOrders.learn(seriesIds, aired)
            moved.isNotEmpty() || reordered
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** TMDB's seasons with their episode numbers, and the day each aired, kept for [KEEP_MS]; an older copy answers when TMDB does not. */
    private suspend fun seasonsOf(tmdbId: Int): Pair<Map<Int, List<Int>>, Map<EpisodePlace, Long>>? {
        val file = File(dir, "$tmdbId.seasons.json")
        val kept = runCatching { JSONObject(file.readText()) }.getOrNull()
        val age = System.currentTimeMillis() - (kept?.optLong("t") ?: 0)
        if (kept != null && age in 0 until KEEP_MS) return read(kept)
        val found = HashMap<Int, MutableList<Int>>()
        val days = HashMap<EpisodePlace, Long>()
        var first = 1
        while (first < MAX_SEASONS) {
            val asked = (first until first + AT_ONCE).toList()
            val episodes = tmdb.tvSeasonBundle(tmdbId, asked)
            if (episodes == null) {
                // Half a show would leave the rest without a place, so it is all or what was known.
                return kept?.let(::read)
            }
            episodes.filter { it.seasonNumber > 0 && it.episodeNumber > 0 }.forEach {
                found.getOrPut(it.seasonNumber) { ArrayList() } += it.episodeNumber
                dayOf(it.details.airDate)?.let { day -> days[EpisodePlace(it.seasonNumber, it.episodeNumber)] = day }
            }
            if (asked.last() !in found) break
            // The last one again: an answer without any season would look like no answer.
            first += AT_ONCE - 1
        }
        if (found.isEmpty()) return null
        val seasons = JSONObject()
        val right = found.mapValues { it.value.distinct().sorted() }
        // Of each season the numbers, and in the same order the days; 0 is unknown.
        val dates = JSONObject()
        right.forEach { (season, numbers) ->
            seasons.put(season.toString(), JSONArray(numbers))
            dates.put(season.toString(), JSONArray(numbers.map { days[EpisodePlace(season, it)] ?: 0L }))
        }
        runCatching {
            dir.mkdirs()
            file.writeText(JSONObject().put("t", System.currentTimeMillis()).put("s", seasons).put("d", dates).toString())
        }
        return right to days
    }

    /** The parts of the show's "Original air date" group, empty when it has none; null when TMDB does not answer. */
    private suspend fun partsOf(tmdbId: Int): List<AiredPart>? {
        val file = File(dir, "$tmdbId.aired.json")
        val kept = runCatching { JSONObject(file.readText()) }.getOrNull()
        val age = System.currentTimeMillis() - (kept?.optLong("t") ?: 0)
        val old = kept?.let { k -> runCatching { parts(k.getJSONArray("groups")) }.getOrNull() }
        if (old != null && age in 0 until KEEP_GROUP_MS) return old
        val groups = try {
            val id = CHOSEN[tmdbId] ?: ask("tv/$tmdbId/episode_groups")?.let(::airedGroup)
            when (id) {
                null -> return old
                "" -> JSONArray()
                else -> ask("tv/episode_group/$id")?.getJSONArray("groups") ?: return old
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return old
        }
        val found = runCatching { parts(groups) }.getOrNull() ?: return old
        runCatching {
            dir.mkdirs()
            file.writeText(JSONObject().put("t", System.currentTimeMillis()).put("groups", slim(groups)).toString())
        }
        return found
    }

    /** The group of type "Original air date" to go by; blank when there is none. */
    private fun airedGroup(answer: JSONObject): String =
        AiredOrder.pick(
            answer.optJSONArray("results").objects().filter { it.optInt("type") == ORIGINAL_AIR_DATE && it.optInt("group_count", 2) > 1 }
                .map { AiredGroup(it.optString("id"), it.optString("name"), it.optInt("episode_count")) },
        )?.id.orEmpty()

    private fun parts(groups: JSONArray): List<AiredPart> = groups.objects().sortedBy { it.optInt("order") }.map { g ->
        AiredPart(
            g.optString("name"),
            g.getJSONArray("episodes").objects().sortedBy { it.optInt("order") }.map { EpisodePlace(it.getInt("season_number"), it.getInt("episode_number")) },
        )
    }

    /** Only what [parts] reads: TMDB sends each episode's plot and picture too. */
    private fun slim(groups: JSONArray): JSONArray = JSONArray().also { all ->
        groups.objects().forEach { g ->
            val episodes = JSONArray()
            g.getJSONArray("episodes").objects().forEach { e ->
                episodes.put(JSONObject().put("order", e.optInt("order")).put("season_number", e.getInt("season_number")).put("episode_number", e.getInt("episode_number")))
            }
            all.put(JSONObject().put("name", g.optString("name")).put("order", g.optInt("order")).put("episodes", episodes))
        }
    }

    /** An answer core's TMDB client does not ask for: only with the user's own key or server, which have no shared limit. */
    private suspend fun ask(path: String): JSONObject? {
        val config = settings.metadataConfig()
        val url = when (config.tier) {
            MetadataConfig.Tier.OWN_KEY -> "$TMDB/3/$path?api_key=" + URLEncoder.encode(config.tmdbApiKey.trim(), "UTF-8")
            MetadataConfig.Tier.SELF_HOST -> config.customServerUrl.trimEnd('/') + "/3/" + path
            MetadataConfig.Tier.DEFAULT_WORKER -> return null
        }
        return JSONObject(http.getText(url))
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun dayOf(date: String?): Long? = date?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() }

    private fun read(kept: JSONObject): Pair<Map<Int, List<Int>>, Map<EpisodePlace, Long>>? {
        val seasons = kept.optJSONObject("s") ?: return null
        val dates = kept.optJSONObject("d")
        val days = HashMap<EpisodePlace, Long>()
        val right = seasons.keys().asSequence().associate { key ->
            val numbers = seasons.getJSONArray(key).let { a -> (0 until a.length()).map(a::getInt) }
            numbers.forEachIndexed { i, n -> dates?.optJSONArray(key)?.optLong(i)?.takeIf { it != 0L }?.let { days[EpisodePlace(key.toInt(), n)] = it } }
            key.toInt() to numbers
        }
        return right to days
    }

    private companion object {
        const val TMDB = "https://api.themoviedb.org"
        const val KEEP_GROUP_MS = 7 * 24 * 60 * 60_000L

        /** TMDB's number for a group in the order of the original broadcast. */
        const val ORIGINAL_AIR_DATE = 1

        /** The very groups picked for Naruto and Boruto. */
        val CHOSEN = mapOf(46260 to "673b3c91e831f8aa49e34c21", 70881 to "5eb2d89cf74f5f001f960c2c")

        const val KEEP_MS = 3 * 24 * 60 * 60_000L

        /** As many seasons as core asks for at once; it leaves out the rest without a word. */
        const val AT_ONCE = TmdbProvider.MAX_BUNDLED_SEASONS
        const val MAX_SEASONS = 60
    }
}
