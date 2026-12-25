package tv.own.owntv.mobile.ui.screens.live

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.inspector.MetadataRetriever
import android.content.Context
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.network.StreamHeaders
import tv.own.owntv.core.network.StreamingHttpClient

/** What reading the start of a stream told. */
internal sealed interface ProbeAnswer {
    data class Picture(val quality: StreamQuality) : ProbeAnswer

    /** The server answered with a refusal: asking it again now would only make things worse. */
    data object Refused : ProbeAnswer

    /** It answers, with something that has no picture to measure: a radio, or a format not read here. */
    data object Unreadable : ProbeAnswer

    /** No stream there: no answer, an error, or a page in its place. */
    data object Nothing : ProbeAnswer
}

/**
 * Reads just enough of a stream to know its picture — size, codec, frame rate — without playing or decoding
 * it. The size comes from the video itself: of a master playlist only the best link is taken, because the
 * size written beside it is as much a claim as the channel's name.
 */
@OptIn(UnstableApi::class)
internal class SourceProbe(private val context: Context, private val http: StreamingHttpClient) {

    suspend fun read(url: String, userAgent: String?, headers: Map<String, String>): ProbeAnswer = withContext(Dispatchers.IO) {
        withTimeoutOrNull(TIMEOUT_MS) {
            try {
                val agent = StreamHeaders.userAgentOf(headers) ?: userAgent?.takeIf { it.isNotBlank() } ?: HttpClient.DEFAULT_USER_AGENT
                val others = headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
                if (looksLikeHls(url)) {
                    hls(url, agent, others)
                } else {
                    try {
                        open(url, agent, others, hls = false)
                    } catch (e: ExecutionException) {
                        // A plain link that turns out to lead to a playlist; a refusal is final.
                        if (e.refusal() != null) throw e
                        hls(url, agent, others)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Refusal) {
                ProbeAnswer.Refused
            } catch (e: Exception) {
                if (e.refusal() in REFUSALS) ProbeAnswer.Refused else ProbeAnswer.Nothing
            }
        } ?: ProbeAnswer.Nothing
    }

    private suspend fun hls(url: String, agent: String, headers: Map<String, String>): ProbeAnswer {
        val request = Request.Builder().url(url).header("User-Agent", agent)
        headers.forEach { (name, value) -> request.header(name, value) }
        val media = runInterruptible {
            http.client.newCall(request.build()).execute().use { response ->
                if (response.code in REFUSALS) throw Refusal()
                if (!response.isSuccessful) return@use null
                val source = response.body?.source() ?: return@use null
                source.request(PLAYLIST_MAX)
                val text = source.buffer.readUtf8(minOf(source.buffer.size, PLAYLIST_MAX))
                if (!text.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U")) return@use null
                val best = bestVariant(text) ?: return@use url
                response.request.url.resolve(best)?.toString()
            }
        } ?: return ProbeAnswer.Nothing
        return open(media, agent, headers, hls = true)
    }

    private suspend fun open(url: String, agent: String, headers: Map<String, String>, hls: Boolean): ProbeAnswer {
        val data = OkHttpDataSource.Factory(http.client).setUserAgent(agent).setDefaultRequestProperties(headers)
        val once = DefaultLoadErrorHandlingPolicy(0)
        val item = MediaItem.Builder().setUri(url)
        val sources: MediaSource.Factory = if (hls) {
            item.setMimeType(MimeTypes.APPLICATION_M3U8)
            HlsMediaSource.Factory(data).setAllowChunklessPreparation(false).setLoadErrorHandlingPolicy(once)
        } else {
            DefaultMediaSourceFactory(data).setLoadErrorHandlingPolicy(once)
        }
        val picture = tracks(MetadataRetriever.Builder(context, item.build()).setMediaSourceFactory(sources).build()).picture()
        return picture?.let { ProbeAnswer.Picture(it) } ?: ProbeAnswer.Unreadable
    }

    /** Closed whatever happens, so the connection is given back before the next source is asked. */
    private suspend fun tracks(retriever: MetadataRetriever): TrackGroupArray = retriever.use {
        val future = it.retrieveTrackGroups()
        suspendCancellableCoroutine { wait -> future.addListener({ if (wait.isActive) wait.resume(Unit) }, Executor(Runnable::run)) }
        future.get()
    }

    private fun TrackGroupArray.picture(): StreamQuality? {
        var best: Format? = null
        for (g in 0 until length) {
            val group = get(g)
            for (t in 0 until group.length) {
                val format = group.getFormat(t)
                if (MimeTypes.isVideo(format.sampleMimeType) && format.height > (best?.height ?: 0)) best = format
            }
        }
        val f = best ?: return null
        val hdr = f.colorInfo?.colorTransfer.let { it == C.COLOR_TRANSFER_ST2084 || it == C.COLOR_TRANSFER_HLG }
        return StreamQuality.of(f.width, f.height, f.frameRate.toDouble(), f.sampleMimeType, hdr)
    }

    private class Refusal : Exception()

    private fun Throwable.refusal(): Int? =
        generateSequence(this) { it.cause }.take(8).filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode

    private fun looksLikeHls(url: String): Boolean = "m3u8" in url.lowercase()

    private companion object {
        const val TIMEOUT_MS = 12_000L
        const val PLAYLIST_MAX = 256L * 1024

        /** Not allowed, too many, and Xtream's own "busy" answers. */
        val REFUSALS = setOf(401, 403, 429, 456, 458, 459, 509)
    }
}
