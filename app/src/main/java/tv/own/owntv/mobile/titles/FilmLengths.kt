package tv.own.owntv.mobile.titles

import android.content.Context
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import tv.own.owntv.mobile.metadata.OwnTmdb

/** Tells a film from its namesakes by how long the video is: "Aladdin" of 90 minutes is not the one of 128. */
class FilmLengths(context: Context, private val tmdb: OwnTmdb) {
    private val prefs = context.getSharedPreferences("rbztv_film_minutes", Context.MODE_PRIVATE)

    /** The number of the one of [films] a video of [seconds] is; 0 when that does not settle it. */
    internal suspend fun idOf(seconds: Int, films: List<KnownTitle>): Int = coroutineScope {
        val known = films.sortedByDescending { it.votes }.take(MOST_ASKED)
        pick(seconds, known.map { async { it.id to minutesOf(it.id) } }.awaitAll().toMap())
    }

    /** How long TMDB says it is, kept on this phone; null when it does not say. */
    private suspend fun minutesOf(id: Int): Int? {
        prefs.getInt("$id", 0).takeIf { it > 0 }?.let { return it }
        val minutes = try {
            if (tmdb.isAvailable()) tmdb.get("movie/$id")?.optInt("runtime") else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return minutes?.takeIf { it > 0 }?.also { prefs.edit().putInt("$id", it).apply() }
    }

    internal companion object {
        /** The better known of the namesakes; the others are hardly in a playlist. */
        private const val MOST_ASKED = 5

        /** A copy may lack the credits or have a distributor's opening. */
        private const val NEAR = 4
        private const val APART = 5

        /** The one of [minutes] by number that [seconds] is near to, with every other one clearly further. */
        fun pick(seconds: Int, minutes: Map<Int, Int?>): Int {
            val off = minutes.entries.mapNotNull { (id, m) -> m?.let { id to abs(seconds / 60.0 - it) } }.sortedBy { it.second }
            val (id, nearest) = off.firstOrNull() ?: return 0
            return if (nearest <= NEAR && off.drop(1).all { it.second - nearest >= APART }) id else 0
        }
    }
}
