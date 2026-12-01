package wtf.x.android.stash.ui.screens.images

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.media.ImagePreloader
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.ImageGridLayout
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.repository.ImageViewerSession
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.CategoryTopBar
import wtf.x.android.stash.ui.components.FilterSortSheet
import wtf.x.android.stash.ui.components.ImageGridCard
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.PagingPullToRefreshBox
import wtf.x.android.stash.ui.components.pagingStateHandled
import wtf.x.android.stash.ui.theme.LocalAppSettings
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class ImagesViewModel @Inject constructor(
    val repository: StashRepository,
    val preloader: ImagePreloader
) : ViewModel() {
    private val _spec = MutableStateFlow(ListQuerySpec(sortField = "created_at"))
    val spec: StateFlow<ListQuerySpec> = _spec.asStateFlow()

    val imagesFlow = repository.pagedImages(_spec.debounce(160)).cachedIn(viewModelScope)

    fun updateSearch(q: String) {
        _spec.value = _spec.value.copy(searchQuery = q)
        if (q.length >= 2) {
            viewModelScope.launch { repository.settingsStore.addSearchQuery(q) }
        }
    }

    fun updateSpec(newSpec: ListQuerySpec) {
        _spec.value = newSpec
    }

    fun reshuffleRandom() {
        _spec.value = _spec.value.copy(
            sortField = "random",
            randomSeed = Random.nextInt(10_000_000, 99_999_999)
        )
    }

    fun openRandomImageStream(title: String, onOpenViewer: () -> Unit) {
        viewModelScope.launch {
            val randomSpec = _spec.value.copy(
                sortField = "random",
                randomSeed = Random.nextInt(10_000_000, 99_999_999)
            )
            runSuspendCatching {
                repository.graphQl.findImages(page = 1, perPage = 30, spec = randomSpec)
            }.onSuccess { res ->
                if (res.items.isNotEmpty()) {
                    repository.openViewerSession(
                        ImageViewerSession(
                            title = title,
                            initialIndex = 0,
                            initialItems = res.items,
                            totalCount = res.count,
                            querySpec = randomSpec
                        )
                    )
                    onOpenViewer()
                }
            }
        }
    }

    fun toggleGridLayout() {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { current ->
                val next = if (current.imageGridLayout == ImageGridLayout.MASONRY) {
                    ImageGridLayout.UNIFORM_GRID
                } else {
                    ImageGridLayout.MASONRY
                }
                current.copy(imageGridLayout = next)
            }
        }
    }

    fun toggleSfwQuick() {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { it.copy(sfwBlurMode = !it.sfwBlurMode) }
        }
    }

    fun prepareViewer(title: String, itemsSnapshot: List<StashImage>, clickedIndex: Int) {
        repository.openViewerSession(
            ImageViewerSession(
                title = title,
                initialIndex = clickedIndex,
                initialItems = itemsSnapshot,
                totalCount = itemsSnapshot.size,
                querySpec = _spec.value
            )
        )
    }
}

@Composable
fun ImagesScreen(
    onOpenViewer: () -> Unit,
    onOpenServerSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: ImagesViewModel = hiltViewModel()
) {
    val navImagesTitle = stringResource(R.string.nav_images)
    val randomJumpTitle = stringResource(R.string.action_random_jump)
    val spec by viewModel.spec.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    val images = viewModel.imagesFlow.collectAsLazyPagingItems()
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        images.refresh()
    }

    val columns = settings.imageGridColumns.coerceIn(2, 4)
    val isMasonry = settings.imageGridLayout == ImageGridLayout.MASONRY
    val staggeredState = rememberLazyStaggeredGridState()

    val isScrollInProgress = staggeredState.isScrollInProgress
    val lastVisibleIndex by remember {
        derivedStateOf {
            staggeredState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: 0
        }
    }
    // Prefetch upcoming thumbnails ONLY when scroll settles so fast fling gets 100% decode priority!
    LaunchedEffect(isScrollInProgress, lastVisibleIndex) {
        if (!isScrollInProgress && images.itemCount > 0) {
            delay(100L)
            val aheadUrls = ((lastVisibleIndex + 1)..minOf(lastVisibleIndex + 8, images.itemCount - 1))
                .mapNotNull { images.peek(it)?.paths?.thumbnail }
            if (aheadUrls.isNotEmpty()) {
                viewModel.preloader.preloadThumbnails(aheadUrls)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CategoryTopBar(
            title = navImagesTitle,
            activeServer = activeServer,
            spec = spec,
            onSearchQueryChange = viewModel::updateSearch,
            onOpenFilterSheet = { showFilterSheet = true },
            onRandomPickOrShuffle = { viewModel.openRandomImageStream(randomJumpTitle, onOpenViewer) },
            onReshuffleRandomSort = viewModel::reshuffleRandom,
            onClearSavedPreset = { viewModel.updateSpec(spec.resetUserCriteria("created_at")) },
            onOpenServerSwitcher = onOpenServerSwitcher,
            onOpenSettings = onOpenSettings,
            onToggleSfwQuick = viewModel::toggleSfwQuick,
            extraTrailingAction = {
                IconButton(onClick = viewModel::toggleGridLayout) {
                    Icon(
                        painter = painterResource(if (isMasonry) R.drawable.ic_grid_view else R.drawable.ic_dashboard),
                        contentDescription = null
                    )
                }
            }
        )

        PagingPullToRefreshBox(
            items = images,
            modifier = Modifier.fillMaxSize()
        ) {
            if (!pagingStateHandled(
                    items = images,
                    emptyTitle = stringResource(R.string.empty_images),
                    onManageServers = onOpenServerSwitcher
                )
            ) {
                if (isMasonry) {
                    LazyVerticalStaggeredGrid(
                        columns = StaggeredGridCells.Fixed(columns),
                        state = staggeredState,
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalItemSpacing = 8.dp,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            count = images.itemCount,
                            key = { idx -> images.peek(idx)?.id ?: "img_$idx" },
                            contentType = { "image_masonry" }
                        ) { idx ->
                            val item = images[idx] ?: return@items
                            ImageGridCard(
                                image = item,
                                thumbnailUrl = viewModel.repository.resolveUrl(item.paths.thumbnail ?: item.paths.image),
                                masonryAspect = true,
                                onClick = {
                                    val snapshot = images.itemSnapshotList.items
                                    val targetIdx = snapshot.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                    viewModel.prepareViewer(navImagesTitle, snapshot, targetIdx)
                                    onOpenViewer()
                                }
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            count = images.itemCount,
                            key = { idx -> images.peek(idx)?.id ?: "img_u_$idx" },
                            contentType = { "image_grid" }
                        ) { idx ->
                            val item = images[idx] ?: return@items
                            ImageGridCard(
                                image = item,
                                thumbnailUrl = viewModel.repository.resolveUrl(item.paths.thumbnail ?: item.paths.image),
                                masonryAspect = false,
                                onClick = {
                                    val snapshot = images.itemSnapshotList.items
                                    val targetIdx = snapshot.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                    viewModel.prepareViewer(navImagesTitle, snapshot, targetIdx)
                                    onOpenViewer()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        FilterSortSheet(
            mode = StashFilterMode.IMAGES,
            currentSpec = spec,
            defaultSortField = "created_at",
            repository = viewModel.repository,
            onApply = viewModel::updateSpec,
            onDismiss = { showFilterSheet = false }
        )
    }
}
