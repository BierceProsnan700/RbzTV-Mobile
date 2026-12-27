package tv.own.owntv.mobile.picks

import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class KeptTitlesTest {
    private val godfather = listOf(WantedTitle(238, 1972, listOf("O Poderoso Chefão", "The Godfather"), family = false))
    private var time = System.currentTimeMillis()
    private var asked = 0

    private fun kept(download: suspend (PickRow) -> List<WantedTitle>?) =
        KeptTitles(Files.createTempDirectory("picks").toFile(), CoroutineScope(SupervisorJob() + Dispatchers.IO), { time }) { asked++; download(it) }

    /** Home asks when it is made and again when it is shown: the first question is dropped while TMDB answers. */
    @Test
    fun aDroppedQuestionDoesNotLoseTheAnswer() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        val titles = kept { started.complete(Unit); answer.await(); godfather }
        val first = launch(Dispatchers.IO) { titles.titles(PickRow.TOP_FILMS, mayAsk = true) }
        started.await()
        first.cancelAndJoin()
        val second = async(Dispatchers.IO) { titles.titles(PickRow.TOP_FILMS, mayAsk = true) }
        answer.complete(Unit)
        assertEquals(godfather, withTimeout(5_000) { second.await() })
        assertEquals(1, asked)
    }

    @Test
    fun noAnswerIsAskedAgainSoonAndAnAnswerAfterAWeek() = runBlocking {
        var online = false
        val titles = kept { if (online) godfather else null }
        suspend fun ask() = titles.titles(PickRow.TOP_FILMS, mayAsk = true)
        assertEquals(emptyList<WantedTitle>(), ask())
        online = true
        assertEquals("not at once", emptyList<WantedTitle>(), ask())
        time += KeptTitles.RETRY_MS
        assertEquals(godfather, ask())
        ask()
        assertEquals(2, asked)
        time += KeptTitles.KEEP_MS + 60_000
        online = false
        assertEquals("the old ones stay", godfather, ask())
        assertEquals(3, asked)
    }

    @Test
    fun nothingIsAskedWhenItMayNot() = runBlocking {
        assertEquals(emptyList<WantedTitle>(), kept { godfather }.titles(PickRow.TOP_FILMS, mayAsk = false))
        assertEquals(0, asked)
    }
}
