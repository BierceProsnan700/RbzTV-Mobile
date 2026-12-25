package tv.own.owntv.mobile.ui.screens.live

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * How a stream has behaved on this phone: seconds watched, how often and how long the picture stopped to
 * load, and how many times in a row it could not be opened.
 */
internal data class StreamHealth(
    val watchedSec: Int = 0,
    val stalls: Int = 0,
    val stalledSec: Int = 0,
    val failures: Int = 0,
    val failedAt: Long = 0,
) {
    /** Left out of the list until it is due another try: an hour at first, three days for one that never comes back. */
    fun isOffline(now: Long): Boolean =
        failures > 0 && now - failedAt in 0 until HOURS[(failures - 1).coerceIn(HOURS.indices)] * 3_600_000L

    val stallsPerHour: Int get() = (stalls * 3600L / watchedSec.coerceAtLeast(MIN_SEC)).toInt()

    /** It stops too often to be worth its picture. */
    val chokes: Boolean
        get() = watchedSec >= 60 && stalls >= 3 && (stallsPerHour >= 12 || stalledSec * 100L / watchedSec >= 5)

    /** Watched for a while without trouble: it goes before an equal nobody has tried. */
    val proven: Boolean get() = watchedSec >= MIN_SEC && !chokes && stallsPerHour <= 2

    /** Another stretch of watching. Old ones fade, so a server that got better, or worse, is noticed. */
    fun watched(sec: Int, stalls: Int, stalledSec: Int): StreamHealth {
        val next = copy(
            watchedSec = watchedSec + sec, stalls = this.stalls + stalls, stalledSec = this.stalledSec + stalledSec,
            failures = if (sec > 0) 0 else failures,
        )
        return if (next.watchedSec <= FADE_SEC) next
        else next.copy(watchedSec = next.watchedSec / 2, stalls = next.stalls / 2, stalledSec = next.stalledSec / 2)
    }

    /** One more failure. Several within a minute are one: the players try a stream more than once. */
    fun failed(now: Long): StreamHealth =
        if (failures > 0 && now - failedAt in 0 until 60_000L) this else copy(failures = failures + 1, failedAt = now)

    fun encoded(): String = listOf(watchedSec, stalls, stalledSec, failures, failedAt).joinToString(";")

    companion object {
        private val HOURS = listOf(1, 6, 24, 72)
        private const val MIN_SEC = 600
        private const val FADE_SEC = 3 * 3600

        fun decoded(text: String): StreamHealth? {
            val f = text.split(';').map { it.toLongOrNull() ?: return null }
            if (f.size != 5) return null
            return StreamHealth(f[0].toInt(), f[1].toInt(), f[2].toInt(), f[3].toInt(), f[4])
        }
    }
}

/** One source as far as choosing the best goes: [measured] is its real quality, [claimed] the rank its name gives. */
internal data class RankedSource(val measured: StreamQuality?, val claimed: Int, val health: StreamHealth, val chosen: Boolean)

/** Which of a channel's sources comes first. */
internal object SourceRanking {
    /**
     * Highest first: the picture, ten points a step; a stream that keeps stopping loses a step and a half. A
     * name's claim weighs less than a measure, and never more than Full HD, or every false "4K" would lead.
     * The user's own pick leads until it chokes; what is offline comes last.
     */
    fun score(source: RankedSource, now: Long): Int {
        val picture = source.measured?.let { it.rank * STEP + if (it.fps >= 48) 2 else 0 } ?: (source.claimed.coerceAtMost(3) * STEP - 5)
        val behaviour = when {
            source.health.chokes -> -15
            source.health.proven -> 1
            else -> -(source.health.stallsPerHour / 3).coerceAtMost(3)
        }
        return picture + behaviour +
            (if (source.chosen && !source.health.chokes) 100 else 0) -
            (if (source.health.isOffline(now)) 1_000 else 0)
    }

    private const val STEP = 10
}

/** [StreamHealth] by stream, and the best source and the user's pick of each channel, kept on this phone. */
class SourceHealthStore(context: Context) {
    private val streams = context.getSharedPreferences("rbztv_health", Context.MODE_PRIVATE)
    private val picks = context.getSharedPreferences("rbztv_best", Context.MODE_PRIVATE)
    private val seen = ConcurrentHashMap<String, StreamHealth>()

    internal fun of(url: String): StreamHealth {
        val key = SourceQualities.keyOf(url)
        return seen.getOrPut(key) { streams.getString(key, null)?.let(StreamHealth::decoded) ?: StreamHealth() }
    }

    fun isOffline(url: String): Boolean = of(url).isOffline(System.currentTimeMillis())

    @Synchronized
    private fun change(url: String, how: (StreamHealth) -> StreamHealth) {
        val before = of(url)
        val after = how(before)
        if (after == before) return
        val key = SourceQualities.keyOf(url)
        seen[key] = after
        streams.edit().putString(key, after.encoded()).apply()
    }

    fun watched(url: String, sec: Int, stalls: Int, stalledSec: Int) = change(url) { it.watched(sec, stalls, stalledSec) }

    fun failed(url: String) = change(url) { it.failed(System.currentTimeMillis()) }

    /** It answered. */
    fun works(url: String) = change(url) { it.copy(failures = 0) }

    /** The id of the best source of the channel [key] names ([ChannelGrouping.keyOf]), or null while none is known. */
    fun best(key: String): Long? = picks.getLong(BEST + key, -1L).takeIf { it >= 0 }

    fun setBest(key: String, id: Long?) = put(BEST + key, id)

    /** The source the user chose in Sources and stayed on. */
    fun chosen(key: String): Long? = picks.getLong(CHOSEN + key, -1L).takeIf { it >= 0 }

    fun choose(key: String, id: Long) {
        put(CHOSEN + key, id)
        setBest(key, id)
    }

    private fun put(key: String, id: Long?) {
        if (picks.getLong(key, -1L) == (id ?: -1L)) return
        picks.edit().apply { if (id == null) remove(key) else putLong(key, id) }.apply()
    }

    private companion object {
        const val BEST = "best:"
        const val CHOSEN = "chosen:"
    }
}
