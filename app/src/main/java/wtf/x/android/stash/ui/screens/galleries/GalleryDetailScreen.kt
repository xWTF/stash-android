package wtf.x.android.stash.ui.screens.galleries

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.Gallery
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.SortDirection
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.repository.ImageViewerSession
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.ErrorRetryState
import wtf.x.android.stash.ui.components.ImageGridCard
import wtf.x.android.stash.ui.components.LoadingBox
import wtf.x.android.stash.ui.components.MetadataEditSheet
import wtf.x.android.stash.ui.components.ObserveMutationsAndRefresh
import wtf.x.android.stash.ui.components.OrganizedIconButton
import wtf.x.android.stash.ui.theme.LocalAppSettings
import javax.inject.Inject
import kotlin.random.Random

data class GalleryDetailState(
    val loading: Boolean = true,
    val gallery: Gallery? = null,
    val images: List<StashImage> = emptyList(),
    val reversed: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class GalleryDetailViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private val _state = MutableStateFlow(GalleryDetailState())
    val state: StateFlow<GalleryDetailState> = _state.asStateFlow()

    fun load(galleryId: String, showSpinner: Boolean = true) {
        viewModelScope.launch {
            if (showSpinner) {
                _state.value = _state.value.copy(loading = true, error = null)
            }
            runSuspendCatching {
                val gal = repository.graphQl.findGalleryDetail(galleryId)
                val imgs = repository.graphQl.findImages(
                    page = 1,
                    perPage = maxOf(gal.imageCount, 200),
                    spec = ListQuerySpec(
                        galleryId = galleryId,
                        sortField = "path",
                        sortDirection = if (_state.value.reversed) SortDirection.DESC else SortDirection.ASC
                    )
                ).items
                gal to imgs
            }.onSuccess { (gal, imgs) ->
                _state.value = GalleryDetailState(
                    loading = false,
                    gallery = gal,
                    images = imgs,
                    reversed = _state.value.reversed
                )
            }.onFailure { e ->
                if (showSpinner) {
                    _state.value = GalleryDetailState(loading = false, error = e.message ?: "Error")
                }
            }
        }
    }

    fun toggleOrganized(galleryId: String) {
        val current = _state.value.gallery ?: return
        val next = !current.organized
        _state.value = _state.value.copy(gallery = current.copy(organized = next))
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateGallery(id = galleryId, organized = next)
            }.onFailure {
                _state.value = _state.value.copy(gallery = current)
            }
        }
    }

    fun toggleOrder() {
        val current = _state.value
        _state.value = current.copy(
            images = current.images.reversed(),
            reversed = !current.reversed
        )
    }

    fun openReaderAt(index: Int) {
        val gal = _state.value.gallery ?: return
        val imgs = _state.value.images
        if (imgs.isEmpty()) return
        val safeIdx = index.coerceIn(0, imgs.lastIndex)
        repository.openViewerSession(
            ImageViewerSession(
                title = gal.displayTitle,
                initialIndex = safeIdx,
                initialItems = imgs,
                totalCount = imgs.size,
                chapters = if (_state.value.reversed) emptyList() else gal.chapters,
                galleryId = gal.id
            )
        )
    }

    fun openRandomPlate(): Boolean {
        val imgs = _state.value.images
        if (imgs.isEmpty()) return false
        openReaderAt(Random.nextInt(imgs.size))
        return true
    }

    fun saveMetadata(
        galleryId: String,
        title: String,
        details: String,
        rating100: Int?,
        organized: Boolean?
    ) {
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateGallery(
                    id = galleryId,
                    title = title,
                    details = details,
                    rating100 = rating100,
                    clearRating = rating100 == null,
                    organized = organized
                )
            }.onSuccess { load(galleryId, showSpinner = false) }
        }
    }
}

@Composable
fun GalleryDetailScreen(
    galleryId: String,
    onBack: () -> Unit,
    onOpenViewer: () -> Unit,
    onOpenPerformer: (String) -> Unit,
    onOpenStudio: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenScene: (String) -> Unit,
    viewModel: GalleryDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    var showEditSheet by remember { mutableStateOf(false) }

    LaunchedEffect(galleryId) {
        viewModel.load(galleryId)
    }

    // Automatically refresh gallery & images when returning from ImageViewer or when Stash plugin updates it!
    ObserveMutationsAndRefresh(repository = viewModel.repository) {
        viewModel.load(galleryId, showSpinner = false)
    }

    val gallery = uiState.gallery

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = gallery?.displayTitle ?: stringResource(R.string.nav_galleries),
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
                    if (gallery != null) {
                        if (uiState.images.size > 1) {
                            IconButton(onClick = viewModel::toggleOrder) {
                                Icon(painter = painterResource(R.drawable.ic_swap_vert), contentDescription = stringResource(R.string.sort_field_title))
                            }
                            IconButton(onClick = {
                                if (viewModel.openRandomPlate()) onOpenViewer()
                            }) {
                                Icon(painter = painterResource(R.drawable.ic_casino), contentDescription = stringResource(R.string.action_random_jump))
                            }
                        }
                        // Top-level 1-tap Organized toggle!
                        OrganizedIconButton(
                            organized = gallery.organized,
                            onToggle = { viewModel.toggleOrganized(gallery.id) }
                        )
                        IconButton(onClick = { showEditSheet = true }) {
                            Icon(painter = painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.action_edit))
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (gallery != null && uiState.images.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        viewModel.openReaderAt(0)
                        onOpenViewer()
                    },
                    icon = { Icon(painter = painterResource(R.drawable.ic_menu_book), contentDescription = null) },
                    text = { Text("${stringResource(R.string.action_start_reading)} (${uiState.images.size}P)") }
                )
            }
        }
    ) { innerPadding ->
        when {
            uiState.loading -> LoadingBox(Modifier.padding(innerPadding))
            uiState.error != null -> ErrorRetryState(
                message = uiState.error ?: "",
                onRetry = { viewModel.load(galleryId) },
                modifier = Modifier.padding(innerPadding)
            )
            gallery != null -> {
                val cols = settings.imageGridColumns.coerceIn(2, 4)
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(cols),
                    contentPadding = PaddingValues(
                        start = 10.dp,
                        end = 10.dp,
                        top = innerPadding.calculateTopPadding() + 2.dp,
                        bottom = innerPadding.calculateBottomPadding() + 88.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalItemSpacing = 8.dp,
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Compact single-line header: Performer/Studio entry + Image count + Date (scrolls smoothly out of view!)
                    item(span = StaggeredGridItemSpan.FullLine) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                gallery.performers.forEach { pf ->
                                    AssistChip(
                                        onClick = { onOpenPerformer(pf.id) },
                                        leadingIcon = {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_person),
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(pf.name) }
                                    )
                                }
                                gallery.studio?.let { st ->
                                    AssistChip(
                                        onClick = { onOpenStudio(st.id) },
                                        label = { Text(st.name) }
                                    )
                                }
                                gallery.tags.take(3).forEach { tg ->
                                    SuggestionChip(
                                        onClick = { onOpenTag(tg.id) },
                                        label = { Text("#${tg.name}") }
                                    )
                                }
                                gallery.scenes.firstOrNull()?.let { sc ->
                                    AssistChip(
                                        onClick = { onOpenScene(sc.id) },
                                        label = { Text(sc.displayTitle) }
                                    )
                                }

                                val photographerPrefix = stringResource(R.string.prefix_photographer)
                                val summaryText = listOfNotNull(
                                    "${gallery.imageCount} P",
                                    gallery.date?.takeIf { it.isNotBlank() },
                                    gallery.photographer?.takeIf { it.isNotBlank() }?.let { "$photographerPrefix $it" },
                                    Formatters.formatRating(gallery.rating100, settings.ratingDisplayMode)
                                ).joinToString("  ")
                                if (summaryText.isNotEmpty()) {
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = summaryText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }

                            if (gallery.chapters.isNotEmpty() && !uiState.reversed) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(gallery.chapters, key = { it.id }) { ch ->
                                        AssistChip(
                                            onClick = {
                                                viewModel.openReaderAt((ch.imageIndex - 1).coerceAtLeast(0))
                                                onOpenViewer()
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_bookmark_border),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            },
                                            label = { Text("${ch.title} P${ch.imageIndex}") }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(
                        count = uiState.images.size,
                        key = { idx -> uiState.images[idx].id }
                    ) { idx ->
                        val img = uiState.images[idx]
                        Box {
                            ImageGridCard(
                                image = img,
                                thumbnailUrl = viewModel.repository.resolveUrl(img.paths.thumbnail ?: img.paths.image),
                                masonryAspect = true,
                                onClick = {
                                    viewModel.openReaderAt(idx)
                                    onOpenViewer()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditSheet && gallery != null) {
        MetadataEditSheet(
            sheetTitle = stringResource(R.string.action_rate_and_edit),
            initialTitle = gallery.displayTitle,
            initialDetails = gallery.details.orEmpty(),
            initialRating100 = gallery.rating100,
            initialOrganized = gallery.organized,
            onSave = { title, details, rating100, organized ->
                viewModel.saveMetadata(gallery.id, title, details, rating100, organized)
            },
            onDismiss = { showEditSheet = false }
        )
    }
}
