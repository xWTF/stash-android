package wtf.x.android.stash.ui.screens.scenes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.CategoryTopBar
import wtf.x.android.stash.ui.components.FilterSortSheet
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.PagingPullToRefreshBox
import wtf.x.android.stash.ui.components.SceneCard
import wtf.x.android.stash.ui.components.SceneMarkerCard
import wtf.x.android.stash.ui.components.pagingStateHandled
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class ScenesViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private val _sceneSpec = MutableStateFlow(ListQuerySpec(sortField = "date"))
    val sceneSpec: StateFlow<ListQuerySpec> = _sceneSpec.asStateFlow()

    private val _markerSpec = MutableStateFlow(ListQuerySpec(sortField = "created_at"))
    val markerSpec: StateFlow<ListQuerySpec> = _markerSpec.asStateFlow()

    val scenesFlow = repository.pagedScenes(_sceneSpec.debounce(160)).cachedIn(viewModelScope)
    val markersFlow = repository.pagedSceneMarkers(_markerSpec.debounce(160)).cachedIn(viewModelScope)

    fun updateSearch(isMarkers: Boolean, q: String) {
        if (isMarkers) {
            _markerSpec.value = _markerSpec.value.copy(searchQuery = q)
        } else {
            _sceneSpec.value = _sceneSpec.value.copy(searchQuery = q)
        }
        if (q.length >= 2) {
            viewModelScope.launch { repository.settingsStore.addSearchQuery(q) }
        }
    }

    fun updateSpec(isMarkers: Boolean, newSpec: ListQuerySpec) {
        if (isMarkers) _markerSpec.value = newSpec else _sceneSpec.value = newSpec
    }

    fun reshuffleRandom(isMarkers: Boolean) {
        val seed = Random.nextInt(10_000_000, 99_999_999)
        if (isMarkers) {
            _markerSpec.value = _markerSpec.value.copy(sortField = "random", randomSeed = seed)
        } else {
            _sceneSpec.value = _sceneSpec.value.copy(sortField = "random", randomSeed = seed)
        }
    }

    fun openRandomItem(isMarkers: Boolean, onOpenScene: (String, Double) -> Unit) {
        viewModelScope.launch {
            val seed = Random.nextInt(10_000_000, 99_999_999)
            if (isMarkers) {
                runSuspendCatching {
                    repository.graphQl.findSceneMarkers(
                        page = 1,
                        perPage = 1,
                        spec = _markerSpec.value.copy(sortField = "random", randomSeed = seed)
                    )
                }.onSuccess { res ->
                    val mk = res.items.firstOrNull()
                    mk?.scene?.id?.let { sid -> onOpenScene(sid, mk.seconds) }
                }
            } else {
                runSuspendCatching {
                    repository.graphQl.findScenes(
                        page = 1,
                        perPage = 1,
                        spec = _sceneSpec.value.copy(sortField = "random", randomSeed = seed)
                    )
                }.onSuccess { res ->
                    res.items.firstOrNull()?.let { sc -> onOpenScene(sc.id, -1.0) }
                }
            }
        }
    }

    fun toggleSfwOff() {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { it.copy(sfwBlurMode = !it.sfwBlurMode) }
        }
    }
}

@Composable
fun ScenesScreen(
    onOpenScene: (sceneId: String, startSeconds: Double) -> Unit,
    onOpenServerSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: ScenesViewModel = hiltViewModel()
) {
    val sceneSpec by viewModel.sceneSpec.collectAsStateWithLifecycle()
    val markerSpec by viewModel.markerSpec.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()
    val scenes = viewModel.scenesFlow.collectAsLazyPagingItems()
    val markers = viewModel.markersFlow.collectAsLazyPagingItems()

    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        scenes.refresh()
        markers.refresh()
    }

    val pagerState = rememberPagerState(initialPage = 0) { 2 }
    val scope = rememberCoroutineScope()
    val isMarkersMode = pagerState.currentPage == 1
    val activeSpec = if (isMarkersMode) markerSpec else sceneSpec

    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        CategoryTopBar(
            title = stringResource(R.string.nav_scenes),
            activeServer = activeServer,
            spec = activeSpec,
            onSearchQueryChange = { viewModel.updateSearch(isMarkersMode, it) },
            onOpenFilterSheet = { showFilterSheet = true },
            onRandomPickOrShuffle = { viewModel.openRandomItem(isMarkersMode, onOpenScene) },
            onReshuffleRandomSort = { viewModel.reshuffleRandom(isMarkersMode) },
            onClearSavedPreset = {
                val defaultSort = if (isMarkersMode) "created_at" else "date"
                viewModel.updateSpec(isMarkersMode, activeSpec.resetUserCriteria(defaultSort))
            },
            onOpenServerSwitcher = onOpenServerSwitcher,
            onOpenSettings = onOpenSettings,
            onToggleSfwQuick = viewModel::toggleSfwOff
        )

        PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
            Tab(
                selected = pagerState.currentPage == 0,
                onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                text = { Text(stringResource(R.string.tab_all_scenes)) }
            )
            Tab(
                selected = pagerState.currentPage == 1,
                onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                text = { Text(stringResource(R.string.tab_markers)) }
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            if (page == 0) {
                PagingPullToRefreshBox(
                    items = scenes,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (!pagingStateHandled(
                            items = scenes,
                            emptyTitle = stringResource(R.string.empty_scenes),
                            onManageServers = onOpenServerSwitcher
                        )
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 300.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                count = scenes.itemCount,
                                key = { idx -> scenes.peek(idx)?.id ?: "sc_$idx" },
                                contentType = { "scene" }
                            ) { idx ->
                                val scene = scenes[idx] ?: return@items
                                SceneCard(
                                    scene = scene,
                                    screenshotUrl = viewModel.repository.resolveUrl(scene.paths.screenshot),
                                    onClick = { onOpenScene(scene.id, -1.0) }
                                )
                            }
                        }
                    }
                }
            } else {
                PagingPullToRefreshBox(
                    items = markers,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (!pagingStateHandled(
                            items = markers,
                            emptyTitle = stringResource(R.string.empty_markers),
                            onManageServers = onOpenServerSwitcher
                        )
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 180.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                count = markers.itemCount,
                                key = { idx -> markers.peek(idx)?.id ?: "mk_$idx" },
                                contentType = { "marker" }
                            ) { idx ->
                                val mk = markers[idx] ?: return@items
                                SceneMarkerCard(
                                    marker = mk,
                                    screenshotUrl = viewModel.repository.resolveUrl(mk.screenshot.ifBlank { mk.scene?.paths?.screenshot }),
                                    onClick = {
                                        mk.scene?.id?.let { sid -> onOpenScene(sid, mk.seconds) }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        FilterSortSheet(
            mode = if (isMarkersMode) StashFilterMode.SCENE_MARKERS else StashFilterMode.SCENES,
            currentSpec = activeSpec,
            defaultSortField = if (isMarkersMode) "created_at" else "date",
            repository = viewModel.repository,
            onApply = { viewModel.updateSpec(isMarkersMode, it) },
            onDismiss = { showFilterSheet = false }
        )
    }
}
