package tv.own.owntv.mobile.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalGuideTest {
    @Test
    fun `the Brazilian guide, whatever comes first or most`() {
        assertEquals("espn.br", LocalGuide.choose(listOf("espn.us", "espn.us", "espn.br")))
        assertEquals("espn", LocalGuide.choose(listOf("espn.us2", "espn")))
        assertEquals("espn", LocalGuide.choose(listOf("espn.us_locals1", "espn.us_locals1", "espn")))
        assertEquals("espn brasil", LocalGuide.choose(listOf("espn", "espn brasil")))
    }

    @Test
    fun `else what most copies read, else the first`() {
        assertEquals("espn", LocalGuide.choose(listOf("espn hd", "espn", "espn")))
        assertEquals("espn hd", LocalGuide.choose(listOf("espn hd", "espn")))
        assertEquals("espn.us", LocalGuide.choose(listOf("espn.us")))
        assertNull(LocalGuide.choose(emptyList()))
    }
}
