package tv.own.owntv.mobile.ui.components

import androidx.paging.ItemSnapshotList
import org.junit.Assert.assertEquals
import org.junit.Test

class RowsOnScreenTest {
    private fun list(rows: Int) = ItemSnapshotList(0, 0, List(rows) { "row $it" })

    /** Eight channels arrive while the list still holds the ten positions of the category before. */
    @Test
    fun `positions past the end of a shorter list are left out`() {
        assertEquals(List(8) { "row $it" }, list(8).rowsAt((0..9).toList()))
        assertEquals(emptyList<String>(), list(8).rowsAt((20..29).toList()))
        assertEquals(emptyList<String>(), list(0).rowsAt((0..9).toList()))
    }

    @Test
    fun `rows on screen are read in order`() {
        assertEquals(listOf("row 3", "row 4"), list(8).rowsAt(listOf(3, 4)))
    }
}
