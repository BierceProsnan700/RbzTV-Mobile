package tv.own.owntv.mobile.movies

import androidx.paging.PagingSource
import androidx.paging.PagingState

/** The pages of a list whose [ids] are known, each [read] from the database as it comes near the screen. */
internal class ListedPages<T : Any>(
    private val ids: List<Long>,
    private val idOf: (T) -> Long,
    private val read: suspend (List<Long>) -> List<T>,
) : PagingSource<Int, T>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val start = params.key ?: 0
        val end = minOf(start + params.loadSize, ids.size)
        val wanted = ids.subList(minOf(start, end), end)
        val rows = read(wanted).associateBy(idOf)
        return LoadResult.Page(wanted.mapNotNull(rows::get), prevKey = null, nextKey = end.takeIf { it < ids.size })
    }

    /** From the top: a list that changed is another list. */
    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null
}
