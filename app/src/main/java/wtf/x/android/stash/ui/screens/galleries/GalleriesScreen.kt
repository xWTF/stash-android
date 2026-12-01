package wtf.x.android.stash.ui.screens.galleries

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import wtf.x.android.stash.ui.components.GalleryCard
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.PagingPullToRefreshBox
import wtf.x.android.stash.ui.components.pagingStateHandled
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class GalleriesViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private val _spec = MutableStateFlow(ListQuerySpec(sortField = "date"))
    val spec: StateFlow<ListQuerySpec> = _spec.asStateFlow()

    val galleriesFlow = repository.pagedGalleries(_spec.debounce(160)).cachedIn(viewModelScope)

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

    fun openRandomGallery(onOpenGallery: (String) -> Unit) {
        viewModelScope.launch {
            val seed = Random.nextInt(10_000_000, 99_999_999)
            runSuspendCatching {
                repository.graphQl.findGalleries(
                    page = 1,
                    perPage = 1,
                    spec = _spec.value.copy(sortField = "random", randomSeed = seed)
                )
            }.onSuccess { res ->
                res.items.firstOrNull()?.let { onOpenGallery(it.id) }
            }
        }
    }

    fun toggleSfwQuick() {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { it.copy(sfwBlurMode = !it.sfwBlurMode) }
        }
    }
}

@Composable
fun GalleriesScreen(
    onOpenGallery: (galleryId: String) -> Unit,
    onOpenServerSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: GalleriesViewModel = hiltViewModel()
) {
    val spec by viewModel.spec.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()
    val galleries = viewModel.galleriesFlow.collectAsLazyPagingItems()
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        galleries.refresh()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CategoryTopBar(
            title = stringResource(R.string.nav_galleries),
            activeServer = activeServer,
            spec = spec,
            onSearchQueryChange = viewModel::updateSearch,
            onOpenFilterSheet = { showFilterSheet = true },
            onRandomPickOrShuffle = { viewModel.openRandomGallery(onOpenGallery) },
            onReshuffleRandomSort = viewModel::reshuffleRandom,
            onClearSavedPreset = { viewModel.updateSpec(spec.resetUserCriteria("date")) },
            onOpenServerSwitcher = onOpenServerSwitcher,
            onOpenSettings = onOpenSettings,
            onToggleSfwQuick = viewModel::toggleSfwQuick
        )

        PagingPullToRefreshBox(
            items = galleries,
            modifier = Modifier.fillMaxSize()
        ) {
            if (!pagingStateHandled(
                    items = galleries,
                    emptyTitle = stringResource(R.string.empty_galleries),
                    onManageServers = onOpenServerSwitcher
                )
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        count = galleries.itemCount,
                        key = { idx -> galleries.peek(idx)?.id ?: "gal_$idx" },
                        contentType = { "gallery" }
                    ) { idx ->
                        val gal = galleries[idx] ?: return@items
                        GalleryCard(
                            gallery = gal,
                            coverUrl = viewModel.repository.resolveUrl(gal.paths.cover),
                            onClick = { onOpenGallery(gal.id) }
                        )
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        FilterSortSheet(
            mode = StashFilterMode.GALLERIES,
            currentSpec = spec,
            defaultSortField = "date",
            repository = viewModel.repository,
            onApply = viewModel::updateSpec,
            onDismiss = { showFilterSheet = false }
        )
    }
}
