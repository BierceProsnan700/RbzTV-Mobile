package tv.own.owntv.mobile.picks

import android.content.Context
import java.io.File
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.anime.objects
import tv.own.owntv.mobile.metadata.OwnTmdb
import tv.own.owntv.mobile.playback.DataSaverGate

/**
 * The films and the shows TMDB's users rate best, asked again once a week: two requests for each. TMDB's own
 * "top rated" also counts titles a few hundred people voted on, so these are the best of the widely seen.
 */
class TopRated(
    context: Context,
    private val tmdb: OwnTmdb,
    private val dataSaver: DataSaverGate,
    private val settings: SettingsRepository,
) {
    private val dir = File(File(context.filesDir, "tmdb"), "picks")
    private var triedAt = HashMap<PickRow, Long>()

    /** The titles of [row], the best first; none without the user's own key. */
    suspend fun titles(row: PickRow): List<WantedTitle> {
        if (!tmdb.isAvailable()) return emptyList()
        val file = File(dir, row.name.lowercase() + ".json")
        val kept = runCatching { WantedFile.read(file.readText()) }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        if (kept.isNotEmpty() && now - file.lastModified() < KEEP_MS) return kept
        if (now - (triedAt[row] ?: 0) < RETRY_MS || (dataSaver.isMetered() && settings.dataSaverNow())) return kept
        triedAt[row] = now
        val fresh = download(row) ?: return kept
        runCatching {
            dir.mkdirs()
            val part = File(dir, file.name + ".part")
            part.writeText(WantedFile.write(fresh))
            part.renameTo(file)
        }
        return fresh
    }

    /** Null when TMDB does not answer. */
    private suspend fun download(row: PickRow): List<WantedTitle>? = try {
        val films = row == PickRow.TOP_FILMS
        (1..PAGES).flatMap { page ->
            val answer = tmdb.get(
                if (films) "discover/movie" else "discover/tv",
                mapOf("language" to "pt-BR", "sort_by" to "vote_average.desc", "vote_count.gte" to if (films) "3000" else "1000", "page" to "$page"),
            ) ?: return null
            answer.optJSONArray("results").objects().map { if (films) wanted(it, "title", "original_title", "release_date") else wanted(it, "name", "original_name", "first_air_date") }
        }.distinctBy { it.id }.ifEmpty { null }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun wanted(hit: JSONObject, title: String, original: String, date: String): WantedTitle {
        val genres = hit.optJSONArray("genre_ids")
        return WantedTitle(
            id = hit.optInt("id"),
            year = hit.optString(date).take(4).toIntOrNull() ?: 0,
            names = listOf(hit.optString(title), hit.optString(original)).filter { it.isNotEmpty() }.distinct(),
            family = genres != null && (0 until genres.length()).any { genres.optInt(it) == FAMILY },
        )
    }

    private companion object {
        const val PAGES = 2
        const val FAMILY = 10751
        const val KEEP_MS = 7 * 24 * 60 * 60_000L
        const val RETRY_MS = 60 * 60_000L
    }
}
