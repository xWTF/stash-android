package wtf.x.android.stash.ui.screens.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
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
import wtf.x.android.stash.data.model.SortDirection
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.CategoryTopBar
import wtf.x.android.stash.ui.components.FilterSortSheet
import wtf.x.android.stash.ui.components.GroupCard
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.PagingPullToRefreshBox
import wtf.x.android.stash.ui.components.StudioCard
import wtf.x.android.stash.ui.components.TagCard
import wtf.x.android.stash.ui.components.pagingStateHandled
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private val _tagSpec = MutableStateFlow(
        ListQuerySpec(sortField = "name", sortDirection = SortDirection.ASC)
    )
    val tagSpec: StateFlow<ListQuerySpec> = _tagSpec.asStateFlow()

    private val _studioSpec = MutableStateFlow(
        ListQuerySpec(sortField = "name", sortDirection = SortDirection.ASC)
    )
    val studioSpec: StateFlow<ListQuerySpec> = _studioSpec.asStateFlow()

    private val _groupSpec = MutableStateFlow(
        ListQuerySpec(sortField = "date", sortDirection = SortDirection.DESC)
    )
    val groupSpec: StateFlow<ListQuerySpec> = _groupSpec.asStateFlow()

    val tagsFlow = repository.pagedTags(_tagSpec.debounce(160)).cachedIn(viewModelScope)
    val studiosFlow = repository.pagedStudios(_studioSpec.debounce(160)).cachedIn(viewModelScope)
    val groupsFlow = repository.pagedGroups(_groupSpec.debounce(160)).cachedIn(viewModelScope)

    private fun flowForTab(tab: Int): MutableStateFlow<ListQuerySpec> = when (tab) {
        1 -> _studioSpec
        2 -> _groupSpec
        else -> _tagSpec
    }

    fun updateSearch(tab: Int, q: String) {
        val target = flowForTab(tab)
        target.value = target.value.copy(searchQuery = q)
        if (q.length >= 2) {
            viewModelScope.launch { repository.settingsStore.addSearchQuery(q) }
        }
    }

    fun updateSpec(tab: Int, newSpec: ListQuerySpec) {
        flowForTab(tab).value = newSpec
    }

    fun reshuffleRandom(tab: Int) {
        val target = flowForTab(tab)
        target.value = target.value.copy(
            sortField = "random",
            randomSeed = Random.nextInt(10_000_000, 99_999_999)
        )
    }

    fun openRandomItem(
        tab: Int,
        onOpenTag: (String) -> Unit,
        onOpenStudio: (String) -> Unit,
        onOpenGroup: (String) -> Unit
    ) {
        viewModelScope.launch {
            val seed = Random.nextInt(10_000_000, 99_999_999)
            when (tab) {
                0 -> runSuspendCatching {
                    repository.graphQl.findTags(1, 1, _tagSpec.value.copy(sortField = "random", randomSeed = seed))
                }.onSuccess { it.items.firstOrNull()?.let { tg -> onOpenTag(tg.id) } }

                1 -> runSuspendCatching {
                    repository.graphQl.findStudios(1, 1, _studioSpec.value.copy(sortField = "random", randomSeed = seed))
                }.onSuccess { it.items.firstOrNull()?.let { st -> onOpenStudio(st.id) } }

                2 -> runSuspendCatching {
                    repository.graphQl.findGroups(1, 1, _groupSpec.value.copy(sortField = "random", randomSeed = seed))
                }.onSuccess { it.items.firstOrNull()?.let { grp -> onOpenGroup(grp.id) } }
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
fun CategoriesScreen(
    onOpenTag: (tagId: String) -> Unit,
    onOpenStudio: (studioId: String) -> Unit,
    onOpenGroup: (groupId: String) -> Unit,
    onOpenServerSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel()
) {
    val tagSpec by viewModel.tagSpec.collectAsStateWithLifecycle()
    val studioSpec by viewModel.studioSpec.collectAsStateWithLifecycle()
    val groupSpec by viewModel.groupSpec.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()

    val tags = viewModel.tagsFlow.collectAsLazyPagingItems()
    val studios = viewModel.studiosFlow.collectAsLazyPagingItems()
    val groups = viewModel.groupsFlow.collectAsLazyPagingItems()

    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        tags.refresh()
        studios.refresh()
        groups.refresh()
    }

    val pagerState = rememberPagerState(initialPage = 0) { 3 }
    val scope = rememberCoroutineScope()
    val activeTab = pagerState.currentPage
    val activeSpec = when (activeTab) {
        1 -> studioSpec
        2 -> groupSpec
        else -> tagSpec
    }
    val activeMode = when (activeTab) {
        1 -> StashFilterMode.STUDIOS
        2 -> StashFilterMode.GROUPS
        else -> StashFilterMode.TAGS
    }
    val defaultSortField = if (activeTab == 2) "date" else "name"
    val defaultSortDir = if (activeTab == 2) SortDirection.DESC else SortDirection.ASC

    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        CategoryTopBar(
            title = stringResource(R.string.nav_categories),
            activeServer = activeServer,
            spec = activeSpec,
            onSearchQueryChange = { viewModel.updateSearch(activeTab, it) },
            onOpenFilterSheet = { showFilterSheet = true },
            onRandomPickOrShuffle = {
                viewModel.openRandomItem(activeTab, onOpenTag, onOpenStudio, onOpenGroup)
            },
            onReshuffleRandomSort = { viewModel.reshuffleRandom(activeTab) },
            onClearSavedPreset = {
                viewModel.updateSpec(activeTab, activeSpec.resetUserCriteria(defaultSortField, defaultSortDir))
            },
            onOpenServerSwitcher = onOpenServerSwitcher,
            onOpenSettings = onOpenSettings,
            onToggleSfwQuick = viewModel::toggleSfwQuick
        )

        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                text = { Text(stringResource(R.string.tab_tags)) }
            )
            Tab(
                selected = activeTab == 1,
                onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                text = { Text(stringResource(R.string.tab_studios)) }
            )
            Tab(
                selected = activeTab == 2,
                onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                text = { Text(stringResource(R.string.tab_groups)) }
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
        ) { page ->
            when (page) {
                0 -> {
                    PagingPullToRefreshBox(
                        items = tags,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (!pagingStateHandled(tags, emptyTitle = stringResource(R.string.empty_tags), onManageServers = onOpenServerSwitcher)) {
                            LazyColumn(
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    count = tags.itemCount,
                                    key = { idx -> tags.peek(idx)?.id ?: "tag_$idx" }
                                ) { idx ->
                                    val tag = tags[idx] ?: return@items
                                    TagCard(
                                        tag = tag,
                                        imageUrl = viewModel.repository.resolveUrl(tag.imagePath),
                                        onClick = { onOpenTag(tag.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    PagingPullToRefreshBox(
                        items = studios,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (!pagingStateHandled(studios, emptyTitle = stringResource(R.string.empty_studios), onManageServers = onOpenServerSwitcher)) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 168.dp),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    count = studios.itemCount,
                                    key = { idx -> studios.peek(idx)?.id ?: "st_$idx" }
                                ) { idx ->
                                    val studio = studios[idx] ?: return@items
                                    StudioCard(
                                        studio = studio,
                                        imageUrl = viewModel.repository.resolveUrl(studio.imagePath),
                                        onClick = { onOpenStudio(studio.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    PagingPullToRefreshBox(
                        items = groups,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (!pagingStateHandled(groups, emptyTitle = stringResource(R.string.empty_groups), onManageServers = onOpenServerSwitcher)) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 156.dp),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    count = groups.itemCount,
                                    key = { idx -> groups.peek(idx)?.id ?: "grp_$idx" }
                                ) { idx ->
                                    val grp = groups[idx] ?: return@items
                                    GroupCard(
                                        group = grp,
                                        frontCoverUrl = viewModel.repository.resolveUrl(grp.frontImagePath),
                                        onClick = { onOpenGroup(grp.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        FilterSortSheet(
            mode = activeMode,
            currentSpec = activeSpec,
            defaultSortField = defaultSortField,
            defaultSortDirection = defaultSortDir,
            repository = viewModel.repository,
            onApply = { viewModel.updateSpec(activeTab, it) },
            onDismiss = { showFilterSheet = false }
        )
    }
}
