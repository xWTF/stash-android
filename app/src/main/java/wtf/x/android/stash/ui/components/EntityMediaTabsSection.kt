package wtf.x.android.stash.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.data.model.Gallery
import wtf.x.android.stash.data.model.ImageGridLayout
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.Scene
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.ui.theme.LocalAppSettings

/**
 * Shared sticky tab bar (Scenes, Galleries, Images) + inline filter bar and swipeable 3-page sub-list pager
 * used across Performer, Studio, and Tag detail screens.
 */
@Composable
fun EntityMediaStickyBar(
    pagerState: PagerState,
    sceneCount: Int,
    galleryCount: Int,
    imageCount: Int,
    activeSpec: ListQuerySpec,
    onSearchChange: (String) -> Unit,
    onOpenFilterSheet: () -> Unit,
    onRandomPick: () -> Unit,
    onReshuffleRandom: () -> Unit,
    onClearSavedPreset: () -> Unit,
    onToggleImageLayout: () -> Unit
) {
    val settings = LocalAppSettings.current
    val scope = rememberCoroutineScope()
    val activeTab = pagerState.currentPage
    val isMasonry = settings.imageGridLayout == ImageGridLayout.MASONRY

    Column(modifier = Modifier.fillMaxWidth()) {
        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                text = { Text("${stringResource(R.string.nav_scenes)} ($sceneCount)") }
            )
            Tab(
                selected = activeTab == 1,
                onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                text = { Text("${stringResource(R.string.nav_galleries)} ($galleryCount)") }
            )
            Tab(
                selected = activeTab == 2,
                onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                text = { Text("${stringResource(R.string.nav_images)} ($imageCount)") }
            )
        }

        InlineSubListFilterBar(
            spec = activeSpec,
            onSearchChange = onSearchChange,
            onOpenFilterSheet = onOpenFilterSheet,
            onRandomPick = onRandomPick,
            onReshuffleRandom = onReshuffleRandom,
            onClearSavedPreset = onClearSavedPreset,
            isMasonry = if (activeTab == 2) isMasonry else null,
            onToggleMasonry = if (activeTab == 2) onToggleImageLayout else null
        )
    }
}

@Composable
fun EntityMediaPagerBody(
    pagerState: PagerState,
    scenes: LazyPagingItems<Scene>,
    galleries: LazyPagingItems<Gallery>,
    images: LazyPagingItems<StashImage>,
    resolveUrl: (String?) -> String?,
    onOpenScene: (String) -> Unit,
    onOpenGallery: (String) -> Unit,
    onOpenImageAt: (snapshot: List<StashImage>, index: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = LocalAppSettings.current
    val isMasonry = settings.imageGridLayout == ImageGridLayout.MASONRY
    val cols = settings.imageGridColumns.coerceIn(2, 4)

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize()
    ) { page ->
        when (page) {
            0 -> {
                PagingPullToRefreshBox(
                    items = scenes,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (!pagingStateHandled(scenes, emptyTitle = stringResource(R.string.empty_scenes))) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 280.dp),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                count = scenes.itemCount,
                                key = { idx -> scenes.peek(idx)?.id ?: "sub_sc_$idx" }
                            ) { idx ->
                                val sc = scenes[idx] ?: return@items
                                SceneCard(
                                    scene = sc,
                                    screenshotUrl = resolveUrl(sc.paths.screenshot),
                                    onClick = { onOpenScene(sc.id) }
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                PagingPullToRefreshBox(
                    items = galleries,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (!pagingStateHandled(galleries, emptyTitle = stringResource(R.string.empty_galleries))) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 152.dp),
                            contentPadding = PaddingValues(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                count = galleries.itemCount,
                                key = { idx -> galleries.peek(idx)?.id ?: "sub_gal_$idx" }
                            ) { idx ->
                                val gal = galleries[idx] ?: return@items
                                GalleryCard(
                                    gallery = gal,
                                    coverUrl = resolveUrl(gal.paths.cover),
                                    onClick = { onOpenGallery(gal.id) }
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                PagingPullToRefreshBox(
                    items = images,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (!pagingStateHandled(images, emptyTitle = stringResource(R.string.empty_images))) {
                        if (isMasonry) {
                            LazyVerticalStaggeredGrid(
                                columns = StaggeredGridCells.Fixed(cols),
                                contentPadding = PaddingValues(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalItemSpacing = 8.dp,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    count = images.itemCount,
                                    key = { idx -> images.peek(idx)?.id ?: "sub_im_m_$idx" }
                                ) { idx ->
                                    val im = images[idx] ?: return@items
                                    ImageGridCard(
                                        image = im,
                                        thumbnailUrl = resolveUrl(im.paths.thumbnail ?: im.paths.image),
                                        masonryAspect = true,
                                        onClick = {
                                            val snap = images.itemSnapshotList.items
                                            val pos = snap.indexOfFirst { it.id == im.id }.coerceAtLeast(0)
                                            onOpenImageAt(snap, pos)
                                        }
                                    )
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(cols),
                                contentPadding = PaddingValues(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    count = images.itemCount,
                                    key = { idx -> images.peek(idx)?.id ?: "sub_im_g_$idx" }
                                ) { idx ->
                                    val im = images[idx] ?: return@items
                                    ImageGridCard(
                                        image = im,
                                        thumbnailUrl = resolveUrl(im.paths.thumbnail ?: im.paths.image),
                                        masonryAspect = false,
                                        onClick = {
                                            val snap = images.itemSnapshotList.items
                                            val pos = snap.indexOfFirst { it.id == im.id }.coerceAtLeast(0)
                                            onOpenImageAt(snap, pos)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
