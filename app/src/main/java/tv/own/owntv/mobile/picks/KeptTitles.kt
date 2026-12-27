package tv.own.owntv.mobile.picks

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Lists of titles kept in [dir], each asked for again when it is old. A request runs in [scope], not in that of who
 * asks: Home asks again on every visit and drops the question before, and the answer must not be lost with it.
 */
internal class KeptTitles(
    private val dir: File,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    /** Null when there was no answer. */
    private val download: suspend (PickRow) -> List<WantedTitle>?,
) {
    private val oneAtATime = Mutex()
    private val failedAt = ConcurrentHashMap<PickRow, Long>()

    /** The titles of [row]: the kept ones while they are fresh, there is no answer, or it [mayAsk] not. */
    suspend fun titles(row: PickRow, mayAsk: Boolean): List<WantedTitle> {
        val kept = read(row)
        if (!mayAsk || isFresh(row, kept)) return kept
        return scope.async {
            oneAtATime.withLock {
                val latest = read(row)
                // Answered, or failed, while this one waited.
                if (isFresh(row, latest) || now() - (failedAt[row] ?: Long.MIN_VALUE / 2) < RETRY_MS) return@withLock latest
                val fresh = download(row)
                if (fresh == null) failedAt[row] = now() else write(row, fresh)
                fresh ?: latest
            }
        }.await()
    }

    private fun file(row: PickRow) = File(dir, row.name.lowercase() + ".tsv")

    private fun isFresh(row: PickRow, kept: List<WantedTitle>) = kept.isNotEmpty() && now() - file(row).lastModified() < KEEP_MS

    private fun read(row: PickRow) = runCatching { WantedFile.read(file(row).readText()) }.getOrDefault(emptyList())

    /** Whole or not at all: the app may be closed at any moment. */
    private fun write(row: PickRow, titles: List<WantedTitle>) {
        runCatching {
            dir.mkdirs()
            val part = File(dir, file(row).name + ".part")
            part.writeText(WantedFile.write(titles))
            part.renameTo(file(row))
        }
    }

    internal companion object {
        const val KEEP_MS = 7 * 24 * 60 * 60_000L

        /** After no answer. Short: the network is often not there yet when the app opens. */
        const val RETRY_MS = 60_000L
    }
}
