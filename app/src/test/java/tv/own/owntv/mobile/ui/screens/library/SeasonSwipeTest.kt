package tv.own.owntv.mobile.ui.screens.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeasonSwipeTest {
    private fun step(travel: Float, velocity: Float = 0f) = SeasonSwipeRules.step(travel, width = 1_000, velocity = velocity, flick = 400f)

    @Test
    fun `a long drag or a flick changes the season`() {
        assertEquals(1, step(-300f))
        assertEquals(-1, step(300f))
        assertEquals(1, step(-40f, velocity = -900f))
        assertEquals(-1, step(40f, velocity = 900f))
    }

    @Test
    fun `a short drag, or one thrown back, does not`() {
        assertEquals(0, step(-100f))
        assertEquals(0, step(0f))
        assertEquals(0, step(-300f, velocity = 900f))
    }

    @Test
    fun `the next season is the next tab, in the order shown`() {
        val tabs = listOf(3, 2, 1, 0)
        assertEquals(1, SeasonSwipeRules.neighbour(tabs, 2, 1))
        assertEquals(3, SeasonSwipeRules.neighbour(tabs, 2, -1))
        assertEquals(0, SeasonSwipeRules.neighbour(tabs, 1, 1))
        assertNull(SeasonSwipeRules.neighbour(tabs, 0, 1))
        assertNull(SeasonSwipeRules.neighbour(tabs, 3, -1))
        assertNull(SeasonSwipeRules.neighbour(tabs, null, 1))
        assertNull(SeasonSwipeRules.neighbour(tabs, 2, 0))
    }
}
