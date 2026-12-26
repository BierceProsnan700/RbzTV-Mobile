package tv.own.owntv.mobile.anime

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.mobile.sports.TeamCrests

/** A show found on MyAnimeList: its first entry, and the others a search found, its later seasons among them. */
data class AnimeShow(val key: String, val base: MalAnime, val pool: List<MalAnime>)

/**
 * MyAnimeList's score and filler marks, through Tenrai (https://tenrai.org): free, without a key, and no part of
 * MyAnimeList. It answers as Jikan did, whose public service closed on 2026-10-01. It allows 4 requests a second
 * and 120 a minute, so requests go one by one and every answer is kept on the phone. When it does not answer, the page is simply TMDB's.
 */
class AnimeLookup(
    context: Context,
    private val client: OkHttpClient,
    private val tmdb: MetadataProvider,
) {
    private val dir = File(context.filesDir, "mal")
    private val shows = ConcurrentHashMap<String, AnimeShow>()
    private val searched = ConcurrentHashMap.newKeySet<String>()
    private val gate = Mutex()
    private var lastAt = 0L
    @Volatile private var pausedUntil = 0L

    /** The show named [name] in the playlist and [title] on TMDB; null when it has no certain entry or nothing answers. */
    suspend fun find(name: String, title: String?, tmdbId: Int?, year: Int?): AnimeShow? {
        val key = if (tmdbId != null) "tv_$tmdbId" else "name_" + AnimePicker.fold(name).take(60) + "_" + (year ?: 0)
        shows[key]?.let { return it }
        val kept = read(key)
        if (kept != null && System.currentTimeMillis() - kept.optLong("t") < keepFor(kept)) return show(key, kept)?.also { shows[key] = it }
        return quietly {
            val names = listOfNotNull(title, name).filter { it.isNotBlank() }.distinctBy(AnimePicker::fold)
            val pool = LinkedHashMap<Int, MalAnime>()
            suspend fun ask(query: String, known: List<String>): MalAnime? {
                search(query).forEach { pool[it.id] = it }
                return AnimePicker.base(known, year, pool.values.toList())
            }
            var base: MalAnime? = null
            for (query in names) if (base == null) base = ask(query, names)
            if (base == null && title != null && tmdbId != null) {
                // A title translated for Brazil is not on MyAnimeList; the Japanese one is.
                val hits = tmdb.searchTv(title, year) ?: throw IOException("TMDB")
                hits.firstOrNull { it.tmdbId == tmdbId }?.originalTitle?.let { base = ask(it, names + it) }
            }
            val found = base?.let { AnimeShow(key, it, pool.values.toList()) }
            write(key, json(found))
            found?.also { shows[key] = it }
        } ?: kept?.let { show(key, it) }
    }

    /** The entries of [show] that aired on [days], most of them first; asks once for the later seasons it lacks. */
    suspend fun seasons(show: AnimeShow, days: List<Long>): List<MalAnime> {
        val known = shows[show.key] ?: show
        val found = AnimePicker.seasons(known.base, known.pool, days)
        if (found.isNotEmpty() || days.isEmpty() || !searched.add(show.key)) return found
        return quietly {
            val more = known.copy(pool = (known.pool + search(known.base.titles.first())).distinctBy { it.id })
            shows[show.key] = more
            write(show.key, json(more))
            AnimePicker.seasons(more.base, more.pool, days)
        } ?: found.also { searched.remove(show.key) }
    }

    /** The episodes of [anime], a hundred at a time as they arrive. */
    fun episodes(anime: MalAnime): Flow<List<MalEpisode>> = flow {
        val all = ArrayList<MalEpisode>()
        var page = 1
        while (page <= MAX_PAGES) {
            val key = "ep_${anime.id}_$page"
            val kept = read(key)
            // A page followed by another never changes; the last one grows while the show airs.
            val keep = if (kept?.optBoolean("more") == true || !anime.airing) LONG_MS else DAY_MS
            val fresh = kept != null && System.currentTimeMillis() - kept.optLong("t") < keep
            val answer = if (fresh) kept else quietly { askEpisodes(anime.id, page).also { write(key, it) } } ?: kept
            if (answer == null) break
            answer.optJSONArray("e").objects().mapTo(all) {
                MalEpisode(it.optInt("n"), it.day("d"), it.optBoolean("f"), it.optBoolean("r"))
            }
            emit(all.toList())
            if (!answer.optBoolean("more")) break
            page++
        }
    }

    private suspend fun search(query: String): List<MalAnime> =
        get("anime?sfw=true&limit=25&q=" + URLEncoder.encode(query, "UTF-8")).optJSONArray("data").objects().map(::anime)

    private suspend fun askEpisodes(id: Int, page: Int): JSONObject {
        val answer = get("anime/$id/episodes?page=$page")
        val list = JSONArray()
        answer.optJSONArray("data").objects().forEach { e ->
            list.put(
                JSONObject().put("n", e.optInt("mal_id")).put("d", dayOf(e.text("aired")))
                    .put("f", e.optBoolean("filler")).put("r", e.optBoolean("recap")),
            )
        }
        return JSONObject().put("t", System.currentTimeMillis()).put("e", list)
            .put("more", answer.optJSONObject("pagination")?.optBoolean("has_next_page") == true)
    }

    /** One request at a time, spaced to stay under 120 a minute, and once more when the service is busy. */
    private suspend fun get(path: String): JSONObject = gate.withLock {
        for (attempt in 0..1) {
            val now = System.currentTimeMillis()
            if (now < pausedUntil) throw IOException("paused")
            delay((lastAt + SPACING_MS - now).coerceIn(0, SPACING_MS))
            lastAt = System.currentTimeMillis()
            val (code, body) = withContext(Dispatchers.IO) {
                client.newCall(Request.Builder().url(HOST + path).header("User-Agent", TeamCrests.USER_AGENT).build())
                    .execute().use { it.code to it.body?.string().orEmpty() }
            }
            if (code == 200) return@withLock JSONObject(body)
            if (code != 429 && code < 500) throw IOException("HTTP $code")
            if (attempt == 0) delay(BUSY_MS)
        }
        pausedUntil = System.currentTimeMillis() + PAUSE_MS
        throw IOException("paused")
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun anime(o: JSONObject): MalAnime {
        val aired = o.optJSONObject("aired")
        val names = o.optJSONArray("titles").objects().map { it.text("title") }
        return MalAnime(
            id = o.optInt("mal_id"),
            // The default title, in Latin letters, comes first: it is what later seasons are searched by.
            titles = (listOf(o.text("title")) + names).filter { it.isNotBlank() }.distinct(),
            type = o.text("type"),
            from = dayOf(aired?.text("from").orEmpty()),
            to = dayOf(aired?.text("to").orEmpty()),
            airing = o.optBoolean("airing"),
            episodes = o.optInt("episodes").takeIf { it > 0 },
            score = o.optDouble("score").takeIf { it > 0 },
            rank = o.optInt("rank").takeIf { it > 0 },
        )
    }

    private fun json(show: AnimeShow?): JSONObject {
        val list = JSONArray()
        show?.pool?.forEach { a ->
            list.put(
                JSONObject().put("id", a.id).put("n", JSONArray(a.titles)).put("k", a.type).put("a", a.from).put("b", a.to)
                    .put("on", a.airing).put("e", a.episodes).put("s", a.score).put("r", a.rank),
            )
        }
        return JSONObject().put("t", System.currentTimeMillis()).put("base", show?.base?.id ?: 0).put("on", show?.pool?.any { it.airing } == true).put("p", list)
    }

    private fun show(key: String, o: JSONObject): AnimeShow? {
        val pool = o.optJSONArray("p").objects().map { a ->
            val names = a.optJSONArray("n")
            MalAnime(
                id = a.optInt("id"),
                titles = (0 until (names?.length() ?: 0)).map { names!!.optString(it) },
                type = a.optString("k"),
                from = a.day("a"),
                to = a.day("b"),
                airing = a.optBoolean("on"),
                episodes = a.optInt("e").takeIf { it > 0 },
                score = a.optDouble("s").takeIf { it > 0 },
                rank = a.optInt("r").takeIf { it > 0 },
            )
        }
        return pool.firstOrNull { it.id == o.optInt("base") }?.let { AnimeShow(key, it, pool) }
    }

    /** A score moves while a show airs and hardly after. */
    private fun keepFor(o: JSONObject): Long = if (o.optInt("base") == 0) MISS_MS else if (o.optBoolean("on")) 2 * DAY_MS else LONG_MS

    private suspend fun read(key: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching { JSONObject(File(dir, "$key.json").readText()) }.getOrNull()
    }

    private suspend fun write(key: String, value: JSONObject) = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            File(dir, "$key.json").writeText(value.toString())
        }
        Unit
    }

    private fun JSONObject.text(field: String): String = if (isNull(field)) "" else optString(field)
    private fun JSONObject.day(field: String): Long? = if (isNull(field)) null else optLong(field)

    companion object {
        /** "1999-10-20T00:00:00+00:00" or "1999-10-20" as an epoch day. */
        fun dayOf(date: String?): Long? = date?.take(10)?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() }

        private const val HOST = "https://api.tenrai.org/v1/"
        private const val SPACING_MS = 600L
        private const val BUSY_MS = 2_000L
        private const val PAUSE_MS = 5 * 60_000L
        private const val DAY_MS = 24 * 60 * 60_000L
        private const val MISS_MS = 7 * DAY_MS
        private const val LONG_MS = 30 * DAY_MS
        private const val MAX_PAGES = 30
    }
}

/** The objects of a JSON list; none when there is no list. */
internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
