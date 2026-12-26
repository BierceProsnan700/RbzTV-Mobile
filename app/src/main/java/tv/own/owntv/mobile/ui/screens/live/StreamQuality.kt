package tv.own.owntv.mobile.ui.screens.live

import kotlin.math.roundToInt
import tv.own.owntv.player.StreamHdrMode
import tv.own.owntv.player.StreamInfoRow
import tv.own.owntv.player.StreamInfoValue

/** The picture a stream really carries, read from its own data and never from the channel's name. */
data class StreamQuality(val width: Int, val height: Int, val fps: Int = 0, val codec: String? = null, val hdr: Boolean = false) {

    /** "1080p", "50 fps", "H.265", "HDR": what the Sources rows show. An ordinary frame rate says nothing. */
    val badges: List<String>
        get() = listOfNotNull(size, "$fps fps".takeIf { fps >= FAST }, codec, "HDR".takeIf { hdr })

    /** By width as well: a wide film frame of 1920 × 800 is a 1080p picture. */
    private val size: String
        get() = when {
            height >= 4000 || width >= 7600 -> "8K"
            height >= 2000 || width >= 3800 -> "4K"
            height >= 1400 || width >= 2500 -> "1440p"
            height >= 1000 || width >= 1900 -> "1080p"
            height >= 700 || width >= 1200 -> "720p"
            else -> "${height}p"
        }

    /** On the scale core reads off names (1 SD, 2 HD, 3 FHD, 4 UHD, 5 8K), so the two can be compared. */
    val rank: Int
        get() = when (size) {
            "8K" -> 5
            "4K" -> 4
            "1440p", "1080p" -> 3
            "720p" -> 2
            else -> 1
        }

    fun encoded(at: Long): String = listOf(at, width, height, fps, codec.orEmpty(), if (hdr) 1 else 0).joinToString(";")

    companion object {
        private const val FAST = 48

        fun of(width: Int?, height: Int?, fps: Double?, codec: String?, hdr: Boolean): StreamQuality? {
            if (height == null || height <= 0) return null
            return StreamQuality(width ?: 0, height, fps?.takeIf { it > 0 && it < 1000 }?.roundToInt() ?: 0, codecName(codec), hdr)
        }

        /** The time it was measured and the measure, from [encoded]; null for anything else. */
        fun decoded(text: String): Pair<Long, StreamQuality>? {
            val f = text.split(';')
            if (f.size != 6) return null
            val at = f[0].toLongOrNull() ?: return null
            val height = f[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return at to StreamQuality(f[1].toIntOrNull() ?: 0, height, f[3].toIntOrNull() ?: 0, f[4].ifEmpty { null }, f[5] == "1")
        }

        /** One spelling for what the two engines and the stream's own data call a codec; null for a rare one. */
        fun codecName(raw: String?): String? {
            val c = raw?.lowercase() ?: return null
            return when {
                "hevc" in c || "265" in c || "hvc1" in c || "hev1" in c -> "H.265"
                "avc" in c || "264" in c -> "H.264"
                "av01" in c || "av1" in c -> "AV1"
                "vp9" in c || "vp09" in c -> "VP9"
                "mpeg2" in c || "mpeg-2" in c -> "MPEG-2"
                else -> null
            }
        }
    }
}

/** What the engine playing a stream reads of its picture; null while it shows none. */
internal fun List<StreamInfoRow>.quality(): StreamQuality? {
    val video = firstNotNullOfOrNull { it.value as? StreamInfoValue.Video } ?: return null
    val hdr = any { row -> (row.value as? StreamInfoValue.Hdr)?.let { it.mode != StreamHdrMode.SDR } == true }
    return StreamQuality.of(video.width, video.height, video.fps, video.codec, hdr)
}

/** An adaptive stream opens low and climbs: its size is read once it has had time to. */
internal const val PICTURE_SETTLED_MS = 6_000L

/** One source as far as measuring it goes. [limit] is how many streams its account allows at once, 0 when unknown. */
internal data class MeasureCandidate(val id: Long, val url: String, val limit: Int, val direct: Boolean)

internal enum class MeasureWhen {
    /** Nothing in use depends on that server: it can be read right away. */
    NOW,

    /** It may share an account with what is playing, so the picture could stop for a moment: only if the user asks. */
    ASKED,

    /** It would certainly cut what is playing, or its link has to be minted: known once it is watched. */
    WATCHED,
}

/** Decides which sources may be read beside a stream in use, since many accounts allow a single connection. */
internal object MeasureRules {
    fun of(candidate: MeasureCandidate, inUse: List<String>): MeasureWhen = when {
        !candidate.direct -> MeasureWhen.WATCHED
        inUse.none { sharesAccount(it, candidate.url) } -> MeasureWhen.NOW
        candidate.limit == 1 -> MeasureWhen.WATCHED
        candidate.limit > inUse.size -> MeasureWhen.NOW
        else -> MeasureWhen.ASKED
    }

    /** The same server, or the same "/user/password/" on another address of the provider. */
    fun sharesAccount(a: String, b: String): Boolean {
        if (SourceFallback.hostOf(a) == SourceFallback.hostOf(b)) return true
        val account = accountOf(a) ?: return false
        return account == accountOf(b)
    }

    private fun accountOf(url: String): String? {
        val parts = url.substringAfter("://", "").substringBefore('?').split('/').drop(1).dropLast(1).filter { it.isNotEmpty() && it != "live" }
        return parts.takeIf { it.size == 2 }?.joinToString("/")
    }
}

/** The best stream a master HLS playlist lists, or null when [text] is a playlist of segments already. */
internal fun bestVariant(text: String): String? {
    val lines = text.lines().map { it.trim() }
    var best: String? = null
    var bestScore = -1L
    lines.forEachIndexed { i, line ->
        if (!line.startsWith("#EXT-X-STREAM-INF")) return@forEachIndexed
        val link = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@forEachIndexed
        val pixels = VARIANT_SIZE.find(line)?.let { it.groupValues[1].toLong() * it.groupValues[2].toLong() } ?: 0L
        val rate = VARIANT_RATE.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        // The size decides, the rate between equals.
        val score = pixels * 1_000_000L + rate.coerceAtMost(999_999_999L) / 1_000L
        if (score > bestScore) { best = link; bestScore = score }
    }
    return best
}

private val VARIANT_SIZE = Regex("""RESOLUTION=(\d{2,5})[xX](\d{2,5})""")
private val VARIANT_RATE = Regex("""[:,]BANDWIDTH=(\d{1,12})""")
