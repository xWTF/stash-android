package wtf.x.android.stash.ui.screens.performers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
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
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.ImageGridLayout
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.Performer
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.repository.ImageViewerSession
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.CollapsibleHeaderScaffoldContent
import wtf.x.android.stash.ui.components.EntityMediaPagerBody
import wtf.x.android.stash.ui.components.EntityMediaStickyBar
import wtf.x.android.stash.ui.components.ErrorRetryState
import wtf.x.android.stash.ui.components.FilterSortSheet
import wtf.x.android.stash.ui.components.LoadingBox
import wtf.x.android.stash.ui.components.MetadataEditSheet
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.StashAsyncImage
import wtf.x.android.stash.ui.theme.LocalAppSettings
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class PerformerDetailViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private var loadedPerformerId: String? = null

    private val _performer = MutableStateFlow<Performer?>(null)
    val performer: StateFlow<Performer?> = _performer.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _sceneSpec = MutableStateFlow(ListQuerySpec(sortField = "date"))
    val sceneSpec: StateFlow<ListQuerySpec> = _sceneSpec.asStateFlow()

    private val _gallerySpec = MutableStateFlow(ListQuerySpec(sortField = "date"))
    val gallerySpec: StateFlow<ListQuerySpec> = _gallerySpec.asStateFlow()

    private val _imageSpec = MutableStateFlow(ListQuerySpec(sortField = "created_at"))
    val imageSpec: StateFlow<ListQuerySpec> = _imageSpec.asStateFlow()

    val scenesFlow = repository.pagedScenes(
        _sceneSpec.filter { it.fixedPerformerId != null }.debounce(150)
    ).cachedIn(viewModelScope)

    val galleriesFlow = repository.pagedGalleries(
        _gallerySpec.filter { it.fixedPerformerId != null }.debounce(150)
    ).cachedIn(viewModelScope)

    val imagesFlow = repository.pagedImages(
        _imageSpec.filter { it.fixedPerformerId != null }.debounce(150)
    ).cachedIn(viewModelScope)

    fun load(id: String) {
        if (loadedPerformerId != id) {
            loadedPerformerId = id
            _sceneSpec.value = ListQuerySpec(fixedPerformerId = id, sortField = "date")
            _gallerySpec.value = ListQuerySpec(fixedPerformerId = id, sortField = "date")
            _imageSpec.value = ListQuerySpec(fixedPerformerId = id, sortField = "created_at")
        }
        viewModelScope.launch {
            _error.value = null
            runSuspendCatching { repository.graphQl.findPerformerDetail(id) }
                .onSuccess { _performer.value = it }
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
        specFlowForTab(tab).value = newSpec.copy(fixedPerformerId = loadedPerformerId)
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
                                        title = _performer.value?.name ?: fallbackTitle,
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
        val current = _performer.value ?: return
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updatePerformer(id = current.id, favorite = !current.favorite)
            }.onSuccess { _performer.value = _performer.value?.copy(favorite = !current.favorite) }
        }
    }

    fun saveDetails(details: String, rating100: Int?) {
        val current = _performer.value ?: return
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updatePerformer(
                    id = current.id,
                    details = details,
                    rating100 = rating100,
                    clearRating = rating100 == null
                )
            }.onSuccess { load(current.id) }
        }
    }

    fun openImagesViewer(fallbackTitle: String, snapshot: List<StashImage>, index: Int) {
        val p = _performer.value
        repository.openViewerSession(
            ImageViewerSession(
                title = p?.name ?: fallbackTitle,
                initialIndex = index,
                initialItems = snapshot,
                totalCount = maxOf(p?.imageCount ?: 0, snapshot.size),
                querySpec = _imageSpec.value
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerformerDetailScreen(
    performerId: String,
    onBack: () -> Unit,
    onOpenScene: (String) -> Unit,
    onOpenViewer: () -> Unit,
    onOpenGallery: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    viewModel: PerformerDetailViewModel = hiltViewModel()
) {
    val resources = LocalResources.current
    val navImagesTitle = stringResource(R.string.nav_images)
    val performer by viewModel.performer.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val sceneSpec by viewModel.sceneSpec.collectAsStateWithLifecycle()
    val gallerySpec by viewModel.gallerySpec.collectAsStateWithLifecycle()
    val imageSpec by viewModel.imageSpec.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current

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

    var showEditSheet by remember { mutableStateOf(false) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(performerId) { viewModel.load(performerId) }

    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        viewModel.load(performerId)
        scenes.refresh()
        galleries.refresh()
        images.refresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = performer?.name ?: stringResource(R.string.nav_performers),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    performer?.let { p ->
                        IconButton(onClick = viewModel::toggleFavorite) {
                            Icon(
                                painter = painterResource(if (p.favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border),
                                contentDescription = null,
                                tint = if (p.favorite) Color(0xFFFF6B81) else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = { showEditSheet = true }) {
                            Icon(painter = painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.action_edit))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        when {
            error != null -> ErrorRetryState(
                message = error ?: "",
                onRetry = { viewModel.load(performerId) },
                modifier = Modifier.padding(innerPadding)
            )
            performer == null -> LoadingBox(Modifier.padding(innerPadding))
            else -> {
                val p = performer!!
                CollapsibleHeaderScaffoldContent(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    collapsibleHeader = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            StashAsyncImage(
                                url = viewModel.repository.resolveUrl(p.imagePath),
                                contentDescription = p.name,
                                modifier = Modifier
                                    .width(84.dp)
                                    .aspectRatio(0.74f)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val attrs = listOfNotNull(
                                    Formatters.formatGender(resources, p.gender),
                                    p.country?.takeIf { it.isNotBlank() }?.let(Formatters::countryFlagEmoji),
                                    p.birthdate?.takeIf { it.isNotBlank() },
                                    p.heightCm?.takeIf { it > 0 }?.let { "${it}cm" },
                                    p.measurements?.takeIf { it.isNotBlank() },
                                    Formatters.formatRating(p.rating100, settings.ratingDisplayMode)
                                ).joinToString("  ")
                                if (attrs.isNotEmpty()) {
                                    Text(
                                        text = attrs,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (!p.details.isNullOrBlank()) {
                                    Text(
                                        text = p.details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (p.tags.isNotEmpty()) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        p.tags.take(4).forEach { tg ->
                                            SuggestionChip(
                                                onClick = { onOpenTag(tg.id) },
                                                label = { Text("#${tg.name}") }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    stickyBar = {
                        EntityMediaStickyBar(
                            pagerState = pagerState,
                            sceneCount = p.sceneCount,
                            galleryCount = p.galleryCount,
                            imageCount = p.imageCount,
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

    if (showEditSheet && performer != null) {
        MetadataEditSheet(
            sheetTitle = stringResource(R.string.action_rate_and_edit),
            initialTitle = performer!!.name,
            initialDetails = performer!!.details.orEmpty(),
            initialRating100 = performer!!.rating100,
            initialOrganized = null,
            showTitleField = false,
            onSave = { _, details, rating100, _ ->
                viewModel.saveDetails(details, rating100)
            },
            onDismiss = { showEditSheet = false }
        )
    }
}
