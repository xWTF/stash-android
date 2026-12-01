package wtf.x.android.stash.ui.screens.performers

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
import wtf.x.android.stash.data.model.Performer
import wtf.x.android.stash.data.model.SortDirection
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.CategoryTopBar
import wtf.x.android.stash.ui.components.FilterSortSheet
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.PagingPullToRefreshBox
import wtf.x.android.stash.ui.components.PerformerCard
import wtf.x.android.stash.ui.components.pagingStateHandled
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class PerformersViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private val _spec = MutableStateFlow(
        ListQuerySpec(sortField = "name", sortDirection = SortDirection.ASC)
    )
    val spec: StateFlow<ListQuerySpec> = _spec.asStateFlow()

    val performersFlow = repository.pagedPerformers(_spec.debounce(160)).cachedIn(viewModelScope)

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

    fun openRandomPerformer(onOpenPerformer: (String) -> Unit) {
        viewModelScope.launch {
            val seed = Random.nextInt(10_000_000, 99_999_999)
            runSuspendCatching {
                repository.graphQl.findPerformers(
                    page = 1,
                    perPage = 1,
                    spec = _spec.value.copy(sortField = "random", randomSeed = seed)
                )
            }.onSuccess { res ->
                res.items.firstOrNull()?.let { onOpenPerformer(it.id) }
            }
        }
    }

    fun toggleFavorite(performer: Performer, onUpdated: () -> Unit) {
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updatePerformer(id = performer.id, favorite = !performer.favorite)
            }.onSuccess { onUpdated() }
        }
    }

    fun toggleSfwQuick() {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { it.copy(sfwBlurMode = !it.sfwBlurMode) }
        }
    }
}

@Composable
fun PerformersScreen(
    onOpenPerformer: (performerId: String) -> Unit,
    onOpenServerSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PerformersViewModel = hiltViewModel()
) {
    val spec by viewModel.spec.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()
    val performers = viewModel.performersFlow.collectAsLazyPagingItems()
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        performers.refresh()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CategoryTopBar(
            title = stringResource(R.string.nav_performers),
            activeServer = activeServer,
            spec = spec,
            onSearchQueryChange = viewModel::updateSearch,
            onOpenFilterSheet = { showFilterSheet = true },
            onRandomPickOrShuffle = { viewModel.openRandomPerformer(onOpenPerformer) },
            onReshuffleRandomSort = viewModel::reshuffleRandom,
            onClearSavedPreset = {
                viewModel.updateSpec(spec.resetUserCriteria("name", SortDirection.ASC))
            },
            onOpenServerSwitcher = onOpenServerSwitcher,
            onOpenSettings = onOpenSettings,
            onToggleSfwQuick = viewModel::toggleSfwQuick
        )

        PagingPullToRefreshBox(
            items = performers,
            modifier = Modifier.fillMaxSize()
        ) {
            if (!pagingStateHandled(
                    items = performers,
                    emptyTitle = stringResource(R.string.empty_performers),
                    onManageServers = onOpenServerSwitcher
                )
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        count = performers.itemCount,
                        key = { idx -> performers.peek(idx)?.id ?: "perf_$idx" }
                    ) { idx ->
                        val perf = performers[idx] ?: return@items
                        PerformerCard(
                            performer = perf,
                            imageUrl = viewModel.repository.resolveUrl(perf.imagePath),
                            onClick = { onOpenPerformer(perf.id) },
                            onToggleFavorite = {
                                viewModel.toggleFavorite(perf) { performers.refresh() }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        FilterSortSheet(
            mode = StashFilterMode.PERFORMERS,
            currentSpec = spec,
            defaultSortField = "name",
            defaultSortDirection = SortDirection.ASC,
            repository = viewModel.repository,
            onApply = viewModel::updateSpec,
            onDismiss = { showFilterSheet = false }
        )
    }
}
