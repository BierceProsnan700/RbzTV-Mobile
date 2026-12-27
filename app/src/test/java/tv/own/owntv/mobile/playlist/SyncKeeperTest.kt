package tv.own.owntv.mobile.playlist

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SyncKeeperTest {
    @Test
    fun `a playlist that starts right after another keeps it waiting`() = runBlocking {
        var second = false
        SyncKeeper.awaitQuiet(
            flow { emit(true); emit(false); delay(20); second = true; emit(true); delay(20); emit(false); awaitCancellation() },
            quietMs = 200,
        )
        assertEquals(true, second)
    }

    @Test
    fun `it ends when nothing syncs and stays while something does`() = runBlocking {
        assertNotNull(withTimeoutOrNull(2_000) { SyncKeeper.awaitQuiet(flowOf(false), 10) })
        assertNull(withTimeoutOrNull(200) { SyncKeeper.awaitQuiet(flow { emit(true); awaitCancellation() }, 10) })
    }
}
