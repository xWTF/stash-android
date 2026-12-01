package wtf.x.android.stash.ui.screens.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.ImageGridLayout
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.model.Studio
import wtf.x.android.stash.data.repository.ImageViewerSession
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.AdaptiveVideoCover
import wtf.x.android.stash.ui.components.CollapsibleHeaderScaffoldContent
import wtf.x.android.stash.ui.components.EntityMediaPagerBody
import wtf.x.android.stash.ui.components.EntityMediaStickyBar
import wtf.x.android.stash.ui.components.ErrorRetryState
import wtf.x.android.stash.ui.components.FilterSortSheet
import wtf.x.android.stash.ui.components.LoadingBox
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.OrganizedIconButton
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class StudioDetailViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private var loadedStudioId: String? = null

    private val _studio = MutableStateFlow<Studio?>(null)
    val studio: StateFlow<Studio?> = _studio.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _sceneSpec = MutableStateFlow(ListQuerySpec(sortField = "date"))
    val sceneSpec: StateFlow<ListQuerySpec> = _sceneSpec.asStateFlow()

    private val _gallerySpec = MutableStateFlow(ListQuerySpec(sortField = "date"))
    val gallerySpec: StateFlow<ListQuerySpec> = _gallerySpec.asStateFlow()

    private val _imageSpec = MutableStateFlow(ListQuerySpec(sortField = "created_at"))
    val imageSpec: StateFlow<ListQuerySpec> = _imageSpec.asStateFlow()

    val scenesFlow = repository.pagedScenes(
        _sceneSpec.filter { it.fixedStudioId != null }.debounce(150)
    ).cachedIn(viewModelScope)

    val galleriesFlow = repository.pagedGalleries(
        _gallerySpec.filter { it.fixedStudioId != null }.debounce(150)
    ).cachedIn(viewModelScope)

    val imagesFlow = repository.pagedImages(
        _imageSpec.filter { it.fixedStudioId != null }.debounce(150)
    ).cachedIn(viewModelScope)

    fun load(id: String) {
        if (loadedStudioId != id) {
            loadedStudioId = id
            _sceneSpec.value = ListQuerySpec(fixedStudioId = id, sortField = "date")
            _gallerySpec.value = ListQuerySpec(fixedStudioId = id, sortField = "date")
            _imageSpec.value = ListQuerySpec(fixedStudioId = id, sortField = "created_at")
        }
        viewModelScope.launch {
            _error.value = null
            runSuspendCatching { repository.graphQl.findStudioDetail(id) }
                .onSuccess { _studio.value = it }
                .onFailure { _error.value = it.message ?: "Error" }
        }
    }

    private fun specFlowForTab(tab: Int): MutableStateFlow<ListQuerySpec> = when (tab) {
        1 -> _gallerySpec
        2 -> _imageSpec
        else -> _sceneSpec
    }

    fun updateTabSearch(tab: Int, q: String) {
        val target = specFlowForTab(tab)
        target.value = target.value.copy(searchQuery = q)
    }

    fun updateTabSpec(tab: Int, newSpec: ListQuerySpec) {
        specFlowForTab(tab).value = newSpec.copy(fixedStudioId = loadedStudioId)
    }

    fun reshuffleTabRandom(tab: Int) {
        val target = specFlowForTab(tab)
        target.value = target.value.copy(
            sortField = "random",
            randomSeed = Random.nextInt(10_000_000, 99_999_999)
        )
    }

    fun toggleImageLayout() {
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

    fun openRandomForTab(
        tab: Int,
        fallbackTitle: String,
        onOpenScene: (String) -> Unit,
        onOpenViewer: () -> Unit,
        onOpenGallery: (String) -> Unit
    ) {
        viewModelScope.launch {
            val seed = Random.nextInt(10_000_000, 99_999_999)
            when (tab) {
                0 -> {
                    val rSpec = _sceneSpec.value.copy(sortField = "random", randomSeed = seed)
                    runSuspendCatching { repository.graphQl.findScenes(1, 1, rSpec) }
                        .onSuccess { res -> res.items.firstOrNull()?.let { onOpenScene(it.id) } }
                }
                1 -> {
                    val rSpec = _gallerySpec.value.copy(sortField = "random", randomSeed = seed)
                    runSuspendCatching { repository.graphQl.findGalleries(1, 1, rSpec) }
                        .onSuccess { res -> res.items.firstOrNull()?.let { onOpenGallery(it.id) } }
                }
                2 -> {
                    val rSpec = _imageSpec.value.copy(sortField = "random", randomSeed = seed)
                    runSuspendCatching { repository.graphQl.findImages(1, 30, rSpec) }
                        .onSuccess { res ->
                            if (res.items.isNotEmpty()) {
                                repository.openViewerSession(
                                    ImageViewerSession(
                                        title = _studio.value?.name ?: fallbackTitle,
                                        initialIndex = 0,
                                        initialItems = res.items,
                                        totalCount = res.count,
                                        querySpec = rSpec
                                    )
                                )
                                onOpenViewer()
                            }
                        }
                }
            }
        }
    }

    fun toggleFavorite() {
        val current = _studio.value ?: return
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateStudio(id = current.id, favorite = !current.favorite)
            }.onSuccess { _studio.value = _studio.value?.copy(favorite = !current.favorite) }
        }
    }

    fun toggleOrganized() {
        val current = _studio.value ?: return
        val next = !current.organized
        _studio.value = current.copy(organized = next)
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateStudio(id = current.id, organized = next)
            }.onFailure { _studio.value = _studio.value?.copy(organized = current.organized) }
        }
    }

    fun openImagesViewer(fallbackTitle: String, snapshot: List<StashImage>, index: Int) {
        val st = _studio.value
        repository.openViewerSession(
            ImageViewerSession(
                title = st?.name ?: fallbackTitle,
                initialIndex = index,
                initialItems = snapshot,
                totalCount = maxOf(st?.imageCount ?: 0, snapshot.size),
                querySpec = _imageSpec.value
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioDetailScreen(
    studioId: String,
    onBack: () -> Unit,
    onOpenScene: (String) -> Unit,
    onOpenViewer: () -> Unit,
    onOpenGallery: (String) -> Unit,
    onOpenStudio: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    viewModel: StudioDetailViewModel = hiltViewModel()
) {
    val navImagesTitle = stringResource(R.string.nav_images)
    val studio by viewModel.studio.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val sceneSpec by viewModel.sceneSpec.collectAsStateWithLifecycle()
    val gallerySpec by viewModel.gallerySpec.collectAsStateWithLifecycle()
    val imageSpec by viewModel.imageSpec.collectAsStateWithLifecycle()

    val scenes = viewModel.scenesFlow.collectAsLazyPagingItems()
    val galleries = viewModel.galleriesFlow.collectAsLazyPagingItems()
    val images = viewModel.imagesFlow.collectAsLazyPagingItems()

    val pagerState = rememberPagerState(initialPage = 0) { 3 }
    val activeTab = pagerState.currentPage
    val activeSpec = when (activeTab) {
        1 -> gallerySpec
        2 -> imageSpec
        else -> sceneSpec
    }
    val activeMode = when (activeTab) {
        1 -> StashFilterMode.GALLERIES
        2 -> StashFilterMode.IMAGES
        else -> StashFilterMode.SCENES
    }
    val defaultSortField = if (activeTab == 2) "created_at" else "date"
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(studioId) { viewModel.load(studioId) }

    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        viewModel.load(studioId)
        scenes.refresh()
        galleries.refresh()
        images.refresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(studio?.name ?: stringResource(R.string.tab_studios), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    studio?.let { st ->
                        OrganizedIconButton(
                            organized = st.organized,
                            onToggle = viewModel::toggleOrganized
                        )
                        IconButton(onClick = viewModel::toggleFavorite) {
                            Icon(
                                painter = painterResource(if (st.favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border),
                                contentDescription = null,
                                tint = if (st.favorite) Color(0xFFFF6B81) else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        when {
            error != null -> ErrorRetryState(error ?: "", onRetry = { viewModel.load(studioId) }, modifier = Modifier.padding(innerPadding))
            studio == null -> LoadingBox(Modifier.padding(innerPadding))
            else -> {
                val st = studio!!
                CollapsibleHeaderScaffoldContent(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    collapsibleHeader = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                AdaptiveVideoCover(
                                    url = viewModel.repository.resolveUrl(st.imagePath),
                                    contentDescription = st.name,
                                    modifier = Modifier
                                        .width(110.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(st.name, style = MaterialTheme.typography.titleMedium)
                                    if (!st.details.isNullOrBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = st.details,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (st.parentStudio != null || st.childStudios.isNotEmpty() || st.tags.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    st.parentStudio?.let { parent ->
                                        AssistChip(
                                            onClick = { onOpenStudio(parent.id) },
                                            label = { Text("${stringResource(R.string.prefix_parent_studio)}: ${parent.name}") }
                                        )
                                    }
                                    st.childStudios.forEach { child ->
                                        AssistChip(
                                            onClick = { onOpenStudio(child.id) },
                                            label = { Text("${stringResource(R.string.prefix_child_studio)}: ${child.name}") }
                                        )
                                    }
                                    st.tags.take(5).forEach { tg ->
                                        SuggestionChip(onClick = { onOpenTag(tg.id) }, label = { Text("#${tg.name}") })
                                    }
                                }
                            }
                        }
                    },
                    stickyBar = {
                        EntityMediaStickyBar(
                            pagerState = pagerState,
                            sceneCount = st.sceneCount,
                            galleryCount = st.galleryCount,
                            imageCount = st.imageCount,
                            activeSpec = activeSpec,
                            onSearchChange = { viewModel.updateTabSearch(activeTab, it) },
                            onOpenFilterSheet = { showFilterSheet = true },
                            onRandomPick = {
                                viewModel.openRandomForTab(
                                    tab = activeTab,
                                    fallbackTitle = navImagesTitle,
                                    onOpenScene = onOpenScene,
                                    onOpenViewer = onOpenViewer,
                                    onOpenGallery = onOpenGallery
                                )
                            },
                            onReshuffleRandom = { viewModel.reshuffleTabRandom(activeTab) },
                            onClearSavedPreset = {
                                viewModel.updateTabSpec(activeTab, activeSpec.resetUserCriteria(defaultSortField))
                            },
                            onToggleImageLayout = viewModel::toggleImageLayout
                        )
                    },
                    body = {
                        EntityMediaPagerBody(
                            pagerState = pagerState,
                            scenes = scenes,
                            galleries = galleries,
                            images = images,
                            resolveUrl = viewModel.repository::resolveUrl,
                            onOpenScene = onOpenScene,
                            onOpenGallery = onOpenGallery,
                            onOpenImageAt = { snap, pos ->
                                viewModel.openImagesViewer(navImagesTitle, snap, pos)
                                onOpenViewer()
                            }
                        )
                    }
                )
            }
        }
    }

    if (showFilterSheet) {
        FilterSortSheet(
            mode = activeMode,
            currentSpec = activeSpec,
            defaultSortField = defaultSortField,
            repository = viewModel.repository,
            onApply = { viewModel.updateTabSpec(activeTab, it) },
            onDismiss = { showFilterSheet = false }
        )
    }
}
