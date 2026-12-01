package wtf.x.android.stash.ui.screens.images

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.media.PreloadState
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.data.model.ImageReadingMode
import wtf.x.android.stash.ui.components.EmptyContentState
import wtf.x.android.stash.ui.components.FiveStarRatingBar
import wtf.x.android.stash.ui.components.MetadataEditSheet
import wtf.x.android.stash.ui.components.OCounterConfirmDialog
import wtf.x.android.stash.ui.components.OrganizedIconButton
import wtf.x.android.stash.ui.components.StableModalBottomSheet
import wtf.x.android.stash.ui.components.StashAsyncImage
import wtf.x.android.stash.ui.theme.LocalAppSettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageViewerScreen(
    onBack: () -> Unit,
    onOpenPerformer: (String) -> Unit,
    onOpenStudio: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenGallery: (String) -> Unit,
    viewModel: ImageViewerViewModel = hiltViewModel()
) {
    val session by viewModel.repository.viewerSession.collectAsStateWithLifecycle()
    val preloadMap by viewModel.preloader.preloadStates.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusRequester = remember { FocusRequester() }

    val images = viewModel.items
    if (session == null || images.isEmpty()) {
        EmptyContentState(
            title = stringResource(R.string.empty_images),
            actionLabel = stringResource(R.string.action_back),
            onAction = onBack
        )
        return
    }

    val initialIdx = session!!.initialIndex.coerceIn(0, images.lastIndex)
    val pagerState = rememberPagerState(initialPage = initialIdx) { images.size }
    val verticalListState = rememberLazyListState(initialFirstVisibleItemIndex = initialIdx)
    val filmstripState = rememberLazyListState(initialFirstVisibleItemIndex = (initialIdx - 2).coerceAtLeast(0))
    var lastSyncedSettledIndex by remember { mutableIntStateOf(initialIdx) }
    var suppressNextFilmstripSync by remember { mutableStateOf(false) }

    var hudVisible by remember { mutableStateOf(true) }
    var slideshowPlaying by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }
    var showOCounterDialog by remember { mutableStateOf(false) }
    var showModeMenu by remember { mutableStateOf(false) }
    var showChaptersMenu by remember { mutableStateOf(false) }

    val currentIndex by remember(images.size, settings.imageReadingMode) {
        derivedStateOf {
            if (settings.imageReadingMode == ImageReadingMode.VERTICAL_CONTINUOUS) {
                verticalListState.firstVisibleItemIndex.coerceIn(0, images.lastIndex)
            } else {
                pagerState.currentPage.coerceIn(0, images.lastIndex)
            }
        }
    }
    val settledIndex = if (settings.imageReadingMode == ImageReadingMode.VERTICAL_CONTINUOUS) {
        currentIndex
    } else {
        pagerState.settledPage.coerceIn(0, images.lastIndex)
    }
    val currentImage = images[currentIndex]
    val anyModalOpen = showInfoSheet || showEditSheet || showOCounterDialog

    // Keep system bars stable while any modal sheet/dialog is open to prevent window inset oscillation
    DisposableEffect(hudVisible, anyModalOpen, settings.keepScreenOnWhileReading, settings.enableHdrImages, slideshowPlaying) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hudVisible || anyModalOpen) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
            if (settings.keepScreenOnWhileReading || slideshowPlaying) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            if (settings.enableHdrImages) {
                window.colorMode = ActivityInfo.COLOR_MODE_HDR
            }
        }
        onDispose {
            val window = (context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.preloader.cancelAll()
        }
    }

    LaunchedEffect(settledIndex, images.size) {
        delay(120L)
        viewModel.onPageSettled(settledIndex)
    }

    // Sync filmstrip ONLY when settledIndex itself changes (never on pagination append or direct strip tap)
    LaunchedEffect(settledIndex) {
        if (settledIndex == lastSyncedSettledIndex) return@LaunchedEffect
        lastSyncedSettledIndex = settledIndex
        if (suppressNextFilmstripSync) {
            suppressNextFilmstripSync = false
            return@LaunchedEffect
        }
        if (settings.showFilmstripInViewer && !filmstripState.isScrollInProgress && settledIndex in 0 until images.size) {
            runCatching { filmstripState.animateScrollToItem((settledIndex - 2).coerceAtLeast(0)) }
        }
    }

    LaunchedEffect(slideshowPlaying, settings.slideshowIntervalSeconds, images.size) {
        while (slideshowPlaying && images.size > 1) {
            delay(settings.slideshowIntervalSeconds.coerceIn(2, 30) * 1000L)
            val next = (currentIndex + 1) % images.size
            if (settings.imageReadingMode == ImageReadingMode.VERTICAL_CONTINUOUS) {
                verticalListState.animateScrollToItem(next)
            } else {
                pagerState.animateScrollToPage(next)
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun jumpToPage(target: Int, animate: Boolean = true) {
        val bounded = target.coerceIn(0, images.lastIndex)
        scope.launch {
            if (settings.imageReadingMode == ImageReadingMode.VERTICAL_CONTINUOUS) {
                if (animate) verticalListState.animateScrollToItem(bounded)
                else verticalListState.scrollToItem(bounded)
            } else {
                if (animate) pagerState.animateScrollToPage(bounded)
                else pagerState.scrollToPage(bounded)
            }
        }
    }

    val readyAheadCount = remember(currentIndex, preloadMap, images.size, settings.preloadAheadCount) {
        val window = ((currentIndex + 1)..minOf(currentIndex + settings.preloadAheadCount, images.lastIndex))
        window.count { idx -> preloadMap[images[idx].id] == PreloadState.READY }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (!settings.volumeKeysPageTurn || event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                    false
                } else {
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_VOLUME_DOWN -> {
                            jumpToPage(currentIndex + 1)
                            true
                        }
                        KeyEvent.KEYCODE_VOLUME_UP -> {
                            jumpToPage(currentIndex - 1)
                            true
                        }
                        else -> false
                    }
                }
            }
    ) {
        if (settings.imageReadingMode == ImageReadingMode.VERTICAL_CONTINUOUS) {
            LazyColumn(
                state = verticalListState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { hudVisible = !hudVisible })
                    }
            ) {
                itemsIndexed(images, key = { _, im -> im.id }) { idx, item ->
                    val thumbUrl = viewModel.repository.resolveUrl(item.paths.thumbnail)
                    val fullUrl = viewModel.repository.resolveUrl(item.paths.image ?: item.paths.thumbnail)
                    var webtoonRatio by remember(item.id) { mutableFloatStateOf(item.aspectRatio) }
                    ProgressiveViewerImage(
                        image = item,
                        thumbUrl = thumbUrl,
                        fullUrl = fullUrl,
                        progressiveLoader = viewModel.progressiveLoader,
                        enableHdr = settings.enableHdrImages,
                        isCurrentPage = idx in currentIndex..(currentIndex + 1),
                        isZoomedDeep = false,
                        contentScale = ContentScale.FillWidth,
                        onIntrinsicRatio = { r -> webtoonRatio = r.coerceIn(0.15f, 4.0f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(webtoonRatio)
                    )
                }
            }
        } else {
            val reverseLayout = settings.imageReadingMode == ImageReadingMode.RIGHT_TO_LEFT
            HorizontalPager(
                state = pagerState,
                reverseLayout = reverseLayout,
                beyondViewportPageCount = 1,
                key = { idx -> images[idx].id },
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                val item = images[pageIndex]
                val thumbUrl = viewModel.repository.resolveUrl(item.paths.thumbnail)
                val fullUrl = viewModel.repository.resolveUrl(item.paths.image ?: item.paths.thumbnail)
                var liveAspectRatio by remember(item.id) { mutableFloatStateOf(item.aspectRatio) }

                ZoomablePageContainer(
                    imageAspectRatio = liveAspectRatio,
                    fitMode = settings.imageFitMode,
                    tapZonesEnabled = settings.tapZonesPageTurn,
                    onCenterTap = { hudVisible = !hudVisible },
                    onLeftEdgeTap = {
                        if (reverseLayout) jumpToPage(pageIndex + 1) else jumpToPage(pageIndex - 1)
                    },
                    onRightEdgeTap = {
                        if (reverseLayout) jumpToPage(pageIndex - 1) else jumpToPage(pageIndex + 1)
                    },
                    onSwipeDownDismiss = onBack
                ) { contentScale, isZoomedDeep ->
                    ProgressiveViewerImage(
                        image = item,
                        thumbUrl = thumbUrl,
                        fullUrl = fullUrl,
                        progressiveLoader = viewModel.progressiveLoader,
                        enableHdr = settings.enableHdrImages,
                        isCurrentPage = pageIndex == currentIndex,
                        isZoomedDeep = isZoomedDeep,
                        contentScale = contentScale,
                        onIntrinsicRatio = { liveAspectRatio = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Top HUD Overlay
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(tween(180)) + slideInVertically { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentImage.displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val preloadBadge = if (settings.preloadAheadCount > 0 && currentIndex < images.lastIndex) {
                            "  ${stringResource(R.string.viewer_preloaded_fmt, readyAheadCount)}"
                        } else ""
                        val totalDisplay = maxOf(viewModel.serverTotalCount, images.size)
                        Text(
                            text = "${currentIndex + 1} / $totalDisplay$preloadBadge",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }

                    val chapters = session?.chapters.orEmpty()
                    if (chapters.isNotEmpty()) {
                        Box {
                            IconButton(onClick = { showChaptersMenu = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bookmark_border),
                                    contentDescription = stringResource(R.string.chapters_title),
                                    tint = Color.White
                                )
                            }
                            DropdownMenu(
                                expanded = showChaptersMenu,
                                onDismissRequest = { showChaptersMenu = false }
                            ) {
                                chapters.forEach { ch ->
                                    DropdownMenuItem(
                                        text = { Text("${ch.title} (P${ch.imageIndex})") },
                                        onClick = {
                                            showChaptersMenu = false
                                            jumpToPage((ch.imageIndex - 1).coerceAtLeast(0))
                                        }
                                    )
                                }
                            }
                        }
                    }

                    OrganizedIconButton(
                        organized = currentImage.organized,
                        onToggle = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.toggleOrganized(currentImage) { isOrg ->
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        resources.getString(
                                            if (isOrg) R.string.label_organized else R.string.label_unorganized
                                        )
                                    )
                                }
                            }
                        },
                        unselectedTint = Color.White
                    )

                    IconButton(onClick = { slideshowPlaying = !slideshowPlaying }) {
                        Icon(
                            painter = painterResource(if (slideshowPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                            contentDescription = null,
                            tint = if (slideshowPlaying) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }

                    Box {
                        IconButton(onClick = { showModeMenu = true }) {
                            Icon(painter = painterResource(R.drawable.ic_auto_stories), contentDescription = null, tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = showModeMenu,
                            onDismissRequest = { showModeMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.reading_mode_ltr)) },
                                onClick = {
                                    showModeMenu = false
                                    viewModel.setReadingMode(ImageReadingMode.LEFT_TO_RIGHT)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.reading_mode_rtl)) },
                                onClick = {
                                    showModeMenu = false
                                    viewModel.setReadingMode(ImageReadingMode.RIGHT_TO_LEFT)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.reading_mode_webtoon)) },
                                onClick = {
                                    showModeMenu = false
                                    viewModel.setReadingMode(ImageReadingMode.VERTICAL_CONTINUOUS)
                                }
                            )
                        }
                    }

                    IconButton(onClick = viewModel::cycleFitMode) {
                        Icon(painter = painterResource(R.drawable.ic_aspect_ratio), contentDescription = null, tint = Color.White)
                    }
                }
            }
        }

        // Bottom HUD Overlay
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(top = 16.dp, bottom = 8.dp)
            ) {
                if (settings.showFilmstripInViewer && images.size > 1) {
                    val shouldLoadMoreFilmstrip by remember {
                        derivedStateOf {
                            val lastVis = filmstripState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            val totalVisCount = filmstripState.layoutInfo.totalItemsCount
                            totalVisCount > 0 && lastVis >= totalVisCount - 10
                        }
                    }
                    LaunchedEffect(shouldLoadMoreFilmstrip, images.size) {
                        if (shouldLoadMoreFilmstrip) {
                            viewModel.loadMoreIfAvailable()
                        }
                    }

                    LazyRow(
                        state = filmstripState,
                        reverseLayout = settings.imageReadingMode == ImageReadingMode.RIGHT_TO_LEFT,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        itemsIndexed(images, key = { _, im -> "strip_${im.id}" }) { idx, im ->
                            val isCurrent = idx == currentIndex
                            StashAsyncImage(
                                url = viewModel.repository.resolveUrl(im.paths.thumbnail),
                                contentDescription = null,
                                maxDecodePx = 180,
                                ignoreSfwBlur = true,
                                modifier = Modifier
                                    .width(if (isCurrent) 46.dp else 38.dp)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .then(
                                        if (isCurrent) {
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                                        } else Modifier
                                    )
                                    .clickable {
                                        suppressNextFilmstripSync = true
                                        jumpToPage(idx, animate = false)
                                    }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.13f)
                    ) {
                        FiveStarRatingBar(
                            rating100 = currentImage.rating100,
                            onRatingChanged = { nextRating ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.quickRateImage(currentImage, nextRating)
                            },
                            starSize = 28.dp,
                            inactiveColor = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.incrementO(currentImage) { count ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                "${resources.getString(R.string.o_counter_label)} +1 ($count)"
                                            )
                                        }
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showOCounterDialog = true
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_favorite_border), contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("${currentImage.oCounter ?: 0}", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showEditSheet = true }) {
                            Icon(painter = painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.action_rate_and_edit), tint = Color.White)
                        }
                        IconButton(onClick = {
                            viewModel.saveCurrentImage(currentImage) { res ->
                                scope.launch {
                                    res.onSuccess { p ->
                                        snackbarHostState.showSnackbar(resources.getString(R.string.saved_image_toast_fmt, p))
                                    }.onFailure { e ->
                                        snackbarHostState.showSnackbar(
                                            "${resources.getString(R.string.state_loading_failed)}: ${e.message}"
                                        )
                                    }
                                }
                            }
                        }) {
                            Icon(painter = painterResource(R.drawable.ic_download), contentDescription = stringResource(R.string.action_save_original), tint = Color.White)
                        }
                        IconButton(onClick = { showInfoSheet = true }) {
                            Icon(painter = painterResource(R.drawable.ic_info), contentDescription = stringResource(R.string.details_and_specs), tint = Color.White)
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 104.dp)
        )
    }

    if (showOCounterDialog) {
        OCounterConfirmDialog(
            currentCount = currentImage.oCounter ?: 0,
            onDecrement = {
                viewModel.decrementO(currentImage) { count ->
                    scope.launch { snackbarHostState.showSnackbar("${resources.getString(R.string.o_counter_label)}: $count") }
                }
            },
            onResetZero = {
                viewModel.resetO(currentImage) {
                    scope.launch { snackbarHostState.showSnackbar("${resources.getString(R.string.o_counter_label)}: 0") }
                }
            },
            onDismiss = { showOCounterDialog = false }
        )
    }

    if (showEditSheet) {
        MetadataEditSheet(
            sheetTitle = stringResource(R.string.action_rate_and_edit),
            initialTitle = currentImage.displayTitle,
            initialDetails = currentImage.details.orEmpty(),
            initialRating100 = currentImage.rating100,
            initialOrganized = currentImage.organized,
            onSave = { title, details, rating100, organized ->
                viewModel.updateImageMetadata(currentImage, title, details, rating100, organized)
            },
            onDismiss = { showEditSheet = false }
        )
    }

    if (showInfoSheet) {
        StableModalBottomSheet(
            onDismissRequest = { showInfoSheet = false }
        ) {
            val file = currentImage.primaryFile
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(currentImage.displayTitle, style = MaterialTheme.typography.titleLarge)
                if (file != null) {
                    Text(
                        text = "${file.width} × ${file.height}  ${file.format.uppercase()}  ${Formatters.formatBytes(file.size)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = file.path,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!currentImage.photographer.isNullOrBlank()) {
                    Text("${stringResource(R.string.prefix_photographer)}: ${currentImage.photographer}", style = MaterialTheme.typography.bodyMedium)
                }
                if (!currentImage.details.isNullOrBlank()) {
                    Text(currentImage.details, style = MaterialTheme.typography.bodyMedium)
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    currentImage.studio?.let { st ->
                        AssistChip(
                            onClick = {
                                showInfoSheet = false
                                onOpenStudio(st.id)
                            },
                            label = { Text("${stringResource(R.string.prefix_studio)}: ${st.name}") }
                        )
                    }
                    currentImage.performers.forEach { pf ->
                        AssistChip(
                            onClick = {
                                showInfoSheet = false
                                onOpenPerformer(pf.id)
                            },
                            label = { Text(pf.name) }
                        )
                    }
                    currentImage.galleries.forEach { gal ->
                        AssistChip(
                            onClick = {
                                showInfoSheet = false
                                onOpenGallery(gal.id)
                            },
                            label = { Text("${stringResource(R.string.prefix_gallery)}: ${gal.displayTitle}") }
                        )
                    }
                    currentImage.tags.forEach { tg ->
                        SuggestionChip(
                            onClick = {
                                showInfoSheet = false
                                onOpenTag(tg.id)
                            },
                            label = { Text("#${tg.name}") }
                        )
                    }
                }
            }
        }
    }
}
