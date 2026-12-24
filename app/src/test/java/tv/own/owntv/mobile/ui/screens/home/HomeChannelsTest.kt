package tv.own.owntv.mobile.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeChannelsTest {
    @Test
    fun `a channel without a logo is its short name or two initials`() {
        assertEquals("ESPN", initialsOf("ESPN"))
        assertEquals("ESPN", initialsOf("ESPN 2"))
        assertEquals("DC", initialsOf("Discovery Channel"))
        assertEquals("G", initialsOf("Globonews"))
        assertEquals("", initialsOf(" "))
    }
}
