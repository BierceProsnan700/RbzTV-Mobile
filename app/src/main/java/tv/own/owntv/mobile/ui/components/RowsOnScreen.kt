package tv.own.owntv.mobile.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.paging.ItemSnapshotList
import androidx.paging.compose.LazyPagingItems

/** The positions [state] drew last. They can belong to the list shown before this one: see [rowsAt]. */
val LazyListState.drawnRows: List<Int> get() = layoutInfo.visibleItemsInfo.map { it.index }

/**
 * The loaded rows at [indices], leaving out the positions this list does not have.
 *
 * A list state keeps the positions of its last drawing until the next one. When a category with fewer rows
 * arrives in between, they point past its end, where [LazyPagingItems.peek] throws and closes the app.
 */
fun <T : Any> LazyPagingItems<T>.rowsAt(indices: List<Int>): List<T> = itemSnapshotList.rowsAt(indices)

internal fun <T : Any> ItemSnapshotList<T>.rowsAt(indices: List<Int>): List<T> = indices.mapNotNull { getOrNull(it) }
