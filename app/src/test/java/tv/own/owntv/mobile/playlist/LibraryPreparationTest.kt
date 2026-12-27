package tv.own.owntv.mobile.playlist

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryPreparationTest {
    @Test
    fun `posters of the categories take turns, each once, and only web pictures`() {
        val lists = listOf(listOf("http://a/1", "http://a/2"), listOf("https://b/1"), listOf("", "http://a/1"))
        assertEquals(listOf("http://a/1", "https://b/1", "http://a/2"), LibraryPreparation.interleave(lists))
    }
}
