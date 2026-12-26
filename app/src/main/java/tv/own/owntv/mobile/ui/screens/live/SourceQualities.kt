package tv.own.owntv.mobile.ui.screens.live

import android.content.Context
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.network.StreamHeaders
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.recording.RecordingManager
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SourceOverrides
import tv.own.owntv.core.stalker.StreamUrlResolver
import tv.own.owntv.mobile.playback.DataSaverGate

/** What a row of Sources says while its quality is not known. */
enum class MeasureState { MEASURING, NO_ANSWER }

/**
 * The real quality of each stream, learned by watching it or by reading its start ([SourceProbe]), and kept
 * on this phone for [KEEP_MS]. Kept under a digest of the link, which may carry the user's password.
 */
class SourceQualities(
    context: Context,
    http: StreamingHttpClient,
    private val sourceDao: SourceDao,
    private val urls: StreamUrlResolver,
    private val recordings: RecordingManager,
    private val dataSaver: DataSaverGate,
    private val settings: SettingsRepository,
    private val health: SourceHealthStore,
) {
    private val prefs = context.getSharedPreferences("rbztv_quality", Context.MODE_PRIVATE)

    /** How many seconds the films measured have, under the same key. */
    private val lengths = context.getSharedPreferences("rbztv_length", Context.MODE_PRIVATE)
    private val probe = SourceProbe(context, http)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _known = MutableStateFlow<Map<String, StreamQuality>>(emptyMap())

    /** By [keyOf] of the stream's link. */
    val known: StateFlow<Map<String, StreamQuality>> = _known

    init {
        scope.launch {
            val oldest = System.currentTimeMillis() - KEEP_MS
            val kept = HashMap<String, StreamQuality>()
            val edit = prefs.edit()
            prefs.all.forEach { (key, value) ->
                val read = (value as? String)?.let(StreamQuality::decoded)
                if (read == null || read.first < oldest) edit.remove(key) else kept[key] = read.second
            }
            edit.apply()
            _known.update { kept + it }
        }
    }

    fun of(channel: ChannelEntity): StreamQuality? = _known.value[keyOf(channel.streamUrl)]

    /** How many seconds the video of this link has; null until measured. */
    fun lengthOf(url: String): Int? = lengths.getInt(keyOf(url), 0).takeIf { it > 0 }

    /** Did not answer the last time, and is not asked again yet. */
    fun isOffline(channel: ChannelEntity): Boolean = health.isOffline(channel.streamUrl)

    /** What the player shows of [channel]. A stream that adapts to the network is remembered at its best. */
    fun watched(channel: ChannelEntity, quality: StreamQuality) {
        health.works(channel.streamUrl)
        watched(channel.streamUrl, quality)
    }

    /** The same of a film or an episode, known by its link alone. */
    fun watched(url: String, quality: StreamQuality) {
        if (quality.height >= (_known.value[keyOf(url)]?.height ?: 0)) keep(url, quality)
    }

    private fun keep(url: String, quality: StreamQuality) {
        val key = keyOf(url)
        _known.update { it + (key to quality) }
        prefs.edit().putString(key, quality.encoded(System.currentTimeMillis())).apply()
    }

    /**
     * Which of [channels] still have no measure and may be read now, or only if the user asks, beside [playing].
     * [opened]: the user is looking at these sources, which asks for them on mobile data too. Many VPNs count as that.
     * [again] and [lengthOf]: see [measure].
     */
    internal suspend fun plan(channels: List<ChannelEntity>, playing: ChannelEntity?, opened: Boolean = false, again: Boolean = false, lengthOf: Set<Long> = emptySet()): Map<ChannelEntity, MeasureWhen> = withContext(Dispatchers.IO) {
        val inUse = listOfNotNull(playing?.streamUrl) + runCatching { recordings.observeRunning().first().map { it.streamUrl } }.getOrDefault(emptyList())
        val sources = channels.map { it.sourceId }.distinct().associateWith { sourceDao.getById(it) }
        // On mobile data nothing is downloaded that was not asked for.
        val metered = dataSaver.isMetered()
        val sparing = metered && settings.dataSaverNow()
        channels.filter { it.id != playing?.id && isDue(it, again, it.id in lengthOf) }.associateWith { ch ->
            val source = sources[ch.sourceId]
            val direct = source != null && !urls.needsResolve(source) && ch.drmConfig == null && ch.streamUrl.startsWith("http", ignoreCase = true)
            val decided = MeasureRules.of(MeasureCandidate(ch.id, ch.streamUrl, source?.maxConnections ?: 0, direct), inUse)
            when {
                sparing -> MeasureWhen.WATCHED
                metered && !opened && decided == MeasureWhen.NOW -> MeasureWhen.ASKED
                else -> decided
            }
        }
    }

    /** Never measured, or failed before and its wait is over. One that is offline is left alone until then. */
    private fun isDue(channel: ChannelEntity, again: Boolean, asksLength: Boolean): Boolean =
        (again || !health.isOffline(channel.streamUrl)) &&
            (of(channel) == null || health.of(channel.streamUrl).failures > 0 || (asksLength && lengthOf(channel.streamUrl) == null))

    private val oneAtATime = Mutex()

    /**
     * Reads [channels] one at a time, a server that keeps refusing being left alone from then on. [again]: those that
     * did not answer too, without waiting for their time. [lengthOf]: the ones read for their length alone if need be.
     */
    suspend fun measure(
        channels: List<ChannelEntity>,
        again: Boolean = false,
        lengthOf: Set<Long> = emptySet(),
        onState: (Long, MeasureState?) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        oneAtATime.withLock { readAll(channels, again, lengthOf, onState) }
    }

    private suspend fun readAll(channels: List<ChannelEntity>, again: Boolean, lengthOf: Set<Long>, onState: (Long, MeasureState?) -> Unit) {
        val refusing = HashSet<String>()
        val refusals = HashMap<String, Int>()
        var last: String? = null
        for (ch in channels) {
            if (!isDue(ch, again, ch.id in lengthOf)) continue
            val host = SourceFallback.hostOf(ch.streamUrl)
            if (host in refusing) {
                onState(ch.id, MeasureState.NO_ANSWER)
                continue
            }
            // The panel needs a moment to see the previous connection closed.
            if (host == last) delay(SAME_SERVER_MS)
            last = host
            onState(ch.id, MeasureState.MEASURING)
            val source = sourceDao.getById(ch.sourceId)
            val headers = StreamHeaders.decode(SourceOverrides.headersWithReferer(ch.httpHeaders, source))
            when (val answer = probe.read(ch.streamUrl, source?.userAgent, headers)) {
                is ProbeAnswer.Picture -> {
                    health.works(ch.streamUrl)
                    answer.seconds?.let { lengths.edit().putInt(keyOf(ch.streamUrl), it).apply() }
                    keep(ch.streamUrl, answer.quality)
                    onState(ch.id, null)
                }
                is ProbeAnswer.Refused -> {
                    // One video refused says little of the others there; two in a row do.
                    val times = (refusals[host] ?: 0) + 1
                    refusals[host] = times
                    if (answer.isBusy || times >= REFUSALS_TAKEN) refusing += host
                    onState(ch.id, MeasureState.NO_ANSWER)
                }
                ProbeAnswer.Unreadable -> { health.works(ch.streamUrl); onState(ch.id, null) }
                ProbeAnswer.Nothing -> {
                    // Without internet nothing answers, and that says nothing of the source.
                    if (dataSaver.isOnline()) health.failed(ch.streamUrl)
                    onState(ch.id, MeasureState.NO_ANSWER)
                }
            }
        }
    }

    companion object {
        /** An episode as the source it is, to be measured as a channel's are. */
        fun sourceOf(episode: EpisodeEntity, sourceId: Long): ChannelEntity = ChannelEntity(
            id = episode.id,
            sourceId = sourceId,
            name = episode.name,
            streamUrl = episode.streamUrl,
            httpHeaders = episode.httpHeaders,
            drmConfig = episode.drmConfig,
        )

        /** The same of a film. */
        fun sourceOf(film: MovieEntity): ChannelEntity = ChannelEntity(
            id = film.id,
            sourceId = film.sourceId,
            name = film.name,
            streamUrl = film.streamUrl,
            httpHeaders = film.httpHeaders,
            drmConfig = film.drmConfig,
        )

        private const val KEEP_MS = 14L * 24 * 60 * 60 * 1000
        private const val SAME_SERVER_MS = 1_500L
        private const val REFUSALS_TAKEN = 2

        private const val KEY_BYTES = 12
        private const val HEX = "0123456789abcdef"

        /** The first [KEY_BYTES] of the link's digest, in hexadecimal. Asked for on every row, so without a formatter. */
        fun keyOf(url: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            return buildString(KEY_BYTES * 2) {
                for (i in 0 until KEY_BYTES) {
                    val byte = digest[i].toInt()
                    append(HEX[byte shr 4 and 0xF]).append(HEX[byte and 0xF])
                }
            }
        }
    }
}
