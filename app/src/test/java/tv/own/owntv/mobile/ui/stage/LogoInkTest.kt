package tv.own.owntv.mobile.ui.stage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoInkTest {
    private val paper = 0xFFF2F2F2.toInt()
    private val colours = mapOf(
        '.' to 0, 'k' to 0xFF000000.toInt(), 's' to 0x40000000, 'w' to 0xFFFFFFFF.toInt(),
        'r' to 0xFFE02020.toInt(), 'n' to 0xFF000050.toInt(),
    )

    private fun art(vararg rows: String) = rows.joinToString("").map { colours.getValue(it) }.toIntArray()
    private fun onDark(px: IntArray, width: Int) = LogoInk.redraw(px, width, paper, lightPage = false)

    @Test
    fun `black lettering takes the ink of the dark page and keeps its soft edge`() {
        val px = art("......", ".kkks.", ".kkks.", ".kkks.", ".kkks.", "......")
        assertTrue(onDark(px, 6))
        assertEquals(paper, px[7])
        assertEquals(0x40F2F2F2, px[10])
        assertEquals(0, px[0])
    }

    @Test
    fun `a black word is redrawn and the red one beside it is not`() {
        val px = art("rrrr...", "rrrr...", ".......", "kkkk...", "kkkk...", "kkkk...")
        assertTrue(onDark(px, 7))
        assertEquals(0xFFE02020.toInt(), px[0])
        assertEquals(paper, px[21])
    }

    @Test
    fun `a black outline of white lettering is left alone`() {
        val px = art(".......", ".kkkkk.", ".kwwwk.", ".kwwwk.", ".kwwwk.", ".kkkkk.", ".......")
        val before = px.copyOf()
        assertFalse(onDark(px, 7))
        assertArrayEquals(before, px)
    }

    @Test
    fun `navy is lightened and stays blue`() {
        val px = art("nnnn", "nnnn", "....", "....")
        assertTrue(onDark(px, 4))
        val red = (px[0] shr 16) and 0xFF
        assertTrue(red > 100 && (px[0] and 0xFF) > red)
    }

    @Test
    fun `art with its own background is left alone on both pages`() {
        assertFalse(onDark(art("kkkk", "kkkk", "kkkk", "kkkk"), 4))
        assertFalse(LogoInk.redraw(art("wwww", "wwww"), 4, colours.getValue('k'), lightPage = true))
    }

    @Test
    fun `white lettering takes the ink of the light page`() {
        val px = art("wr..")
        assertTrue(LogoInk.redraw(px, 4, colours.getValue('k'), lightPage = true))
        assertEquals(colours.getValue('k'), px[0])
        assertEquals(colours.getValue('r'), px[1])
    }
}
