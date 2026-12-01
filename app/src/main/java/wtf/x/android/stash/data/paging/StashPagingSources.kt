package wtf.x.android.stash.data.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import wtf.x.android.stash.data.model.PagedResult

class GraphQlPageSource<T : Any>(
    private val perPage: Int,
    private val loader: suspend (page: Int, perPage: Int) -> PagedResult<T>
) : PagingSource<Int, T>() {

    override fun getRefreshKey(state: PagingState<Int, T>): Int? {
        val anchor = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchor) ?: return null
        return page.prevKey?.plus(1) ?: page.nextKey?.minus(1)
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val page = params.key ?: 1
        return try {
            val result = loader(page, perPage)
            val loadedSoFar = (page - 1) * perPage + result.items.size
            val nextKey = if (result.items.isEmpty() || loadedSoFar >= result.count) {
                null
            } else {
                page + 1
            }
            LoadResult.Page(
                data = result.items,
                prevKey = if (page <= 1) null else page - 1,
                nextKey = nextKey,
                itemsAfter = (result.count - loadedSoFar).coerceAtLeast(0)
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }
}
