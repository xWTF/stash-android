package wtf.x.android.stash.ui.screens.scenes

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.data.model.SceneStreamEndpoint
import wtf.x.android.stash.ui.components.AdaptiveVideoCover
import wtf.x.android.stash.ui.components.ErrorRetryState
import wtf.x.android.stash.ui.components.FiveStarRatingBar
import wtf.x.android.stash.ui.components.LoadingBox
import wtf.x.android.stash.ui.components.MetadataEditSheet
import wtf.x.android.stash.ui.components.OCounterConfirmDialog
import wtf.x.android.stash.ui.components.OrganizedIconButton
import wtf.x.android.stash.ui.components.StashAsyncImage
import wtf.x.android.stash.ui.theme.LocalAppSettings

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneDetailPlayerScreen(
    sceneId: String,
    startSeconds: Double,
    onBack: () -> Unit,
    onOpenPerformer: (String) -> Unit,
    onOpenStudio: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenGallery: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
    viewModel: SceneDetailViewModel = hiltViewModel()
) {
    val scene by viewModel.scene.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isFullscreen by remember { mutableStateOf(false) }
    var coverCropVideo by remember { mutableStateOf(false) } // false = Fit (true aspect ratio), true = Cover fill (no distortion!)
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(settings.autoPlayVideo) }
    var isBuffering by remember { mutableStateOf(true) }
    var renderedFirstFrame by remember { mutableStateOf(false) }
    var reportedVideoRatio by remember { mutableFloatStateOf(0f) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var normalSpeed by remember { mutableFloatStateOf(1.0f) }
    var isBoost2x by remember { mutableStateOf(false) }
    var selectedStream by remember { mutableStateOf<SceneStreamEndpoint?>(null) }
    var showStreamMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }
    var showOCounterDialog by remember { mutableStateOf(false) }
    var seekRippleText by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember {
        val dataSourceFactory = OkHttpDataSource.Factory(viewModel.repository.httpClient)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    LaunchedEffect(sceneId) {
        viewModel.load(sceneId)
    }

    DisposableEffect(exoPlayer) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    reportedVideoRatio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                }
            }
            override fun onRenderedFirstFrame() {
                renderedFirstFrame = true
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            viewModel.syncActivity(sceneId, pos, watchedDeltaSec = 5.0)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            val activity = context as? Activity
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { w ->
                w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val scSnapshot = scene
    var coverDecodedRatio by remember(scSnapshot?.id) { mutableFloatStateOf(0f) }
    val fileRatio = remember(scSnapshot) {
        val f = scSnapshot?.primaryFile
        if (f != null && f.width > 0 && f.height > 0) f.width.toFloat() / f.height.toFloat() else (16f / 9f)
    }
    val effectiveVideoRatio = when {
        reportedVideoRatio > 0.05f -> reportedVideoRatio
        coverDecodedRatio > 0.05f -> coverDecodedRatio
        else -> fileRatio
    }

    LaunchedEffect(isFullscreen, effectiveVideoRatio) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        if (isFullscreen) {
            // Respect portrait vs landscape videos when entering fullscreen!
            activity.requestedOrientation = if (effectiveVideoRatio < 0.95f) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(scene?.id) {
        val sc = scene ?: return@LaunchedEffect
        renderedFirstFrame = false
        val chosen = viewModel.selectDefaultStream(sc, settings.preferredStreamQuality)
        selectedStream = chosen
        val rawUrl = chosen?.url ?: sc.paths.stream ?: return@LaunchedEffect
        val resolvedUrl = viewModel.repository.resolveUrl(rawUrl) ?: return@LaunchedEffect

        val itemBuilder = MediaItem.Builder().setUri(resolvedUrl)
        chosen?.mimeType?.let { mime ->
            when {
                mime.contains("mpegurl", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                mime.contains("dash", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            }
        }
        exoPlayer.setMediaItem(itemBuilder.build())

        val initialSeekSec = when {
            startSeconds >= 0.0 -> startSeconds
            settings.autoResumeScene && (sc.resumeTime ?: 0.0) > 2.0 -> sc.resumeTime ?: 0.0
            else -> 0.0
        }
        val fileDur = sc.primaryFile?.duration ?: 0.0
        if (settings.loopShortVideosSeconds > 0 && fileDur > 0.0 && fileDur <= settings.loopShortVideosSeconds) {
            exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
        } else {
            exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
        }

        exoPlayer.prepare()
        if (initialSeekSec > 0.5) {
            exoPlayer.seekTo((initialSeekSec * 1000).toLong())
        }
        exoPlayer.playWhenReady = settings.autoPlayVideo
    }

    fun switchStream(endpoint: SceneStreamEndpoint) {
        val keepPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        selectedStream = endpoint
        renderedFirstFrame = false
        val resolved = viewModel.repository.resolveUrl(endpoint.url) ?: return
        val builder = MediaItem.Builder().setUri(resolved)
        endpoint.mimeType?.let { mime ->
            if (mime.contains("mpegurl", ignoreCase = true)) builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        exoPlayer.setMediaItem(builder.build(), keepPos)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(exoPlayer) {
        var ticks = 0
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            if (dur > 0) durationMs = dur
            if (exoPlayer.isPlaying) {
                ticks++
                if (ticks % 20 == 0) {
                    viewModel.syncActivity(sceneId, positionMs, watchedDeltaSec = 10.0)
                }
            }
            delay(500L)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        when {
            error != null -> ErrorRetryState(
                message = error ?: "",
                onRetry = { viewModel.load(sceneId) },
                modifier = Modifier.padding(innerPadding)
            )
            scene == null -> LoadingBox(Modifier.padding(innerPadding))
            else -> {
                val sc = scene!!
                val screenshotUrl = viewModel.repository.resolveUrl(sc.paths.screenshot)
                // For portrait videos in windowed mode, give a comfortable taller container (e.g. 4:3) with blurred cover backdrop!
                val containerAspect = if (effectiveVideoRatio < 1.0f) (4f / 3f) else (16f / 9f)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (!isFullscreen) Modifier.statusBarsPadding() else Modifier)
                ) {
                    val playerModifier = if (isFullscreen) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(containerAspect)
                    }

                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = playerModifier
                            .background(Color.Black)
                            .clipToBounds()
                            .pointerInput(settings.doubleTapSeekSeconds, normalSpeed) {
                                detectTapGestures(
                                    onTap = { controlsVisible = !controlsVisible },
                                    onDoubleTap = { pos ->
                                        val deltaMs = settings.doubleTapSeekSeconds * 1000L
                                        if (pos.x < size.width / 2f) {
                                            exoPlayer.seekTo((exoPlayer.currentPosition - deltaMs).coerceAtLeast(0L))
                                            seekRippleText = "-${settings.doubleTapSeekSeconds}s"
                                        } else {
                                            exoPlayer.seekTo(
                                                (exoPlayer.currentPosition + deltaMs)
                                                    .coerceAtMost(exoPlayer.duration.coerceAtLeast(0L))
                                            )
                                            seekRippleText = "+${settings.doubleTapSeekSeconds}s"
                                        }
                                        scope.launch {
                                            delay(650L)
                                            seekRippleText = null
                                        }
                                    },
                                    onLongPress = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isBoost2x = true
                                        exoPlayer.setPlaybackSpeed(2.0f)
                                    },
                                    onPress = {
                                        tryAwaitRelease()
                                        if (isBoost2x) {
                                            isBoost2x = false
                                            exoPlayer.setPlaybackSpeed(normalSpeed)
                                        }
                                    }
                                )
                            }
                    ) {
                        val boxW = maxWidth
                        val boxH = maxHeight
                        val boxRatio = if (boxH.value > 0f) boxW.value / boxH.value else (16f / 9f)

                        // Ambient blurred cover backdrop when non-16:9 video is pillarboxed/letterboxed in windowed mode
                        if (!isFullscreen && !coverCropVideo && kotlin.math.abs(effectiveVideoRatio - boxRatio) > 0.15f) {
                            StashAsyncImage(
                                url = screenshotUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                ignoreSfwBlur = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .blur(22.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.42f))
                            )
                        }

                        // Compute exact distortion-free surface dimensions for Fit vs Cover Crop!
                        val surfaceModifier = remember(boxW, boxH, effectiveVideoRatio, coverCropVideo) {
                            val safeRatio = effectiveVideoRatio.coerceIn(0.25f, 4.0f)
                            val fitWidthFirst = if (coverCropVideo) {
                                safeRatio < boxRatio
                            } else {
                                safeRatio >= boxRatio
                            }
                            if (fitWidthFirst) {
                                Modifier
                                    .width(boxW)
                                    .height(boxW / safeRatio)
                            } else {
                                Modifier
                                    .height(boxH)
                                    .width(boxH * safeRatio)
                            }
                        }

                        PlayerSurface(
                            player = exoPlayer,
                            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                            modifier = surfaceModifier
                        )

                        // Poster cover before first frame renders (zero stretched frame or black flash!)
                        if (!renderedFirstFrame && !screenshotUrl.isNullOrBlank()) {
                            AdaptiveVideoCover(
                                url = screenshotUrl,
                                contentDescription = sc.displayTitle,
                                onRatioResolved = { coverDecodedRatio = it },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }

                        if (isBoost2x) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 14.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.speed_boost_2x),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }

                        seekRippleText?.let { txt ->
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.72f),
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Text(
                                    text = txt,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = controlsVisible,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.36f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.TopCenter)
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = {
                                        if (isFullscreen) isFullscreen = false else onBack()
                                    }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_arrow_back),
                                            contentDescription = stringResource(R.string.action_back),
                                            tint = Color.White
                                        )
                                    }
                                    Text(
                                        text = sc.displayTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )

                                    // Fit vs Cover Crop Aspect Toggle
                                    IconButton(onClick = {
                                        coverCropVideo = !coverCropVideo
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                resources.getString(
                                                    if (coverCropVideo) R.string.video_cover_fill else R.string.video_fit_ratio
                                                )
                                            )
                                        }
                                    }) {
                                        Icon(painter = painterResource(R.drawable.ic_aspect_ratio), contentDescription = null, tint = Color.White)
                                    }

                                    Box {
                                        IconButton(onClick = { showSpeedMenu = true }) {
                                            Icon(painter = painterResource(R.drawable.ic_speed), contentDescription = null, tint = Color.White)
                                        }
                                        DropdownMenu(
                                            expanded = showSpeedMenu,
                                            onDismissRequest = { showSpeedMenu = false }
                                        ) {
                                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                                DropdownMenuItem(
                                                    text = { Text("${spd}×") },
                                                    onClick = {
                                                        normalSpeed = spd
                                                        exoPlayer.setPlaybackSpeed(spd)
                                                        showSpeedMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    if (sc.sceneStreams.size > 1) {
                                        Box {
                                            IconButton(onClick = { showStreamMenu = true }) {
                                                Icon(painter = painterResource(R.drawable.ic_high_quality), contentDescription = null, tint = Color.White)
                                            }
                                            DropdownMenu(
                                                expanded = showStreamMenu,
                                                onDismissRequest = { showStreamMenu = false }
                                            ) {
                                                sc.sceneStreams.forEach { ep ->
                                                    DropdownMenuItem(
                                                        text = { Text(ep.label ?: ep.mimeType ?: "Stream") },
                                                        onClick = {
                                                            showStreamMenu = false
                                                            switchStream(ep)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = {
                                        exoPlayer.seekTo((exoPlayer.currentPosition - settings.doubleTapSeekSeconds * 1000L).coerceAtLeast(0L))
                                    }) {
                                        Icon(painter = painterResource(R.drawable.ic_replay_10), contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.22f),
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = {
                                        exoPlayer.seekTo(
                                            (exoPlayer.currentPosition + settings.doubleTapSeekSeconds * 1000L)
                                                .coerceAtMost(durationMs.coerceAtLeast(0L))
                                        )
                                    }) {
                                        Icon(painter = painterResource(R.drawable.ic_forward_10), contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = Formatters.formatDuration(positionMs / 1000.0),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                    Slider(
                                        value = positionMs.toFloat(),
                                        onValueChange = { exoPlayer.seekTo(it.toLong()) },
                                        valueRange = 0f..(durationMs.coerceAtLeast(1000L)).toFloat(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 8.dp)
                                    )
                                    Text(
                                        text = Formatters.formatDuration(durationMs / 1000.0),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                    IconButton(onClick = { isFullscreen = !isFullscreen }) {
                                        Icon(
                                            painter = painterResource(if (isFullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen),
                                            contentDescription = null,
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!isFullscreen) {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 14.dp,
                                bottom = innerPadding.calculateBottomPadding() + 28.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            item {
                                Text(sc.displayTitle, style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.height(4.dp))
                                val file = sc.primaryFile
                                val techLine = buildList {
                                    sc.date?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    file?.let {
                                        Formatters.formatResolutionBadge(it.width, it.height)?.let(::add)
                                        if (it.width > 0 && it.height > 0) add("${it.width}×${it.height}")
                                        if (it.videoCodec.isNotBlank()) add(it.videoCodec.uppercase())
                                        if (it.frameRate > 0) add("${it.frameRate.toInt()} fps")
                                        add(Formatters.formatBytes(it.size))
                                    }
                                    Formatters.formatRating(sc.rating100, settings.ratingDisplayMode)?.let(::add)
                                }.joinToString("  ")
                                Text(
                                    text = techLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            item {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    // Top-level 1-tap Organized Toggle!
                                    OrganizedIconButton(
                                        organized = sc.organized,
                                        onToggle = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.toggleOrganized { isOrg ->
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        resources.getString(
                                                            if (isOrg) R.string.label_organized else R.string.label_unorganized
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    )

                                    // Inline 3-State Half-Star Rating!
                                    FiveStarRatingBar(
                                        rating100 = sc.rating100,
                                        onRatingChanged = { next ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.quickRateScene(next)
                                        },
                                        starSize = 26.dp
                                    )
                                }
                            }

                            item {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    // O-Counter Pill: Tap = +1, Long-Press = Confirm Dialog!
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .combinedClickable(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.incrementO { newCount ->
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar(
                                                                "${resources.getString(R.string.o_counter_label)} +1 ($newCount)"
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
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_favorite_border),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = "${stringResource(R.string.o_counter_label)} (${sc.oCounter ?: 0})",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    FilledTonalButton(
                                        onClick = { showEditSheet = true },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(stringResource(R.string.action_edit), maxLines = 1)
                                    }

                                    val extPlayerLabel = stringResource(R.string.action_external_player)
                                    FilledTonalButton(
                                        onClick = {
                                            val extUrl = viewModel.repository.resolveExternalStreamUrl(
                                                selectedStream?.url ?: sc.paths.stream
                                            )
                                            if (extUrl != null) {
                                                runCatching {
                                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                                        setDataAndType(extUrl.toUri(), "video/*")
                                                    }
                                                    context.startActivity(Intent.createChooser(intent, extPlayerLabel))
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(extPlayerLabel, maxLines = 1)
                                    }
                                }
                            }

                            if (sc.sceneMarkers.isNotEmpty()) {
                                item {
                                    Text(stringResource(R.string.scene_markers_timeline), style = MaterialTheme.typography.titleSmall)
                                    Spacer(Modifier.height(6.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(sc.sceneMarkers, key = { it.id }) { mk ->
                                            AssistChip(
                                                onClick = { exoPlayer.seekTo((mk.seconds * 1000).toLong()) },
                                                leadingIcon = {
                                                    Icon(painter = painterResource(R.drawable.ic_bookmark_border), contentDescription = null, modifier = Modifier.size(16.dp))
                                                },
                                                label = {
                                                    Text("${Formatters.formatDuration(mk.seconds)}  ${mk.title}")
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            if (!sc.details.isNullOrBlank()) {
                                item {
                                    Text(
                                        text = sc.details,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            item {
                                HorizontalDivider()
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    sc.studio?.let { st ->
                                        AssistChip(
                                            onClick = { onOpenStudio(st.id) },
                                            label = { Text("${stringResource(R.string.prefix_studio)}: ${st.name}") }
                                        )
                                    }
                                    sc.performers.forEach { pf ->
                                        AssistChip(
                                            onClick = { onOpenPerformer(pf.id) },
                                            label = { Text(pf.name) }
                                        )
                                    }
                                    sc.galleries.forEach { gal ->
                                        AssistChip(
                                            onClick = { onOpenGallery(gal.id) },
                                            label = { Text("${stringResource(R.string.prefix_gallery)}: ${gal.displayTitle}") }
                                        )
                                    }
                                    sc.groups.forEach { grp ->
                                        AssistChip(
                                            onClick = { onOpenGroup(grp.group.id) },
                                            label = { Text("${stringResource(R.string.prefix_group)}: ${grp.group.name}") }
                                        )
                                    }
                                    sc.tags.forEach { tg ->
                                        SuggestionChip(
                                            onClick = { onOpenTag(tg.id) },
                                            label = { Text("#${tg.name}") }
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

    if (showOCounterDialog && scene != null) {
        OCounterConfirmDialog(
            currentCount = scene!!.oCounter ?: 0,
            onDecrement = {
                viewModel.decrementO { count ->
                    scope.launch { snackbarHostState.showSnackbar("${resources.getString(R.string.o_counter_label)}: $count") }
                }
            },
            onResetZero = {
                viewModel.resetO {
                    scope.launch { snackbarHostState.showSnackbar("${resources.getString(R.string.o_counter_label)}: 0") }
                }
            },
            onDismiss = { showOCounterDialog = false }
        )
    }

    if (showEditSheet && scene != null) {
        MetadataEditSheet(
            sheetTitle = stringResource(R.string.action_rate_and_edit),
            initialTitle = scene!!.displayTitle,
            initialDetails = scene!!.details.orEmpty(),
            initialRating100 = scene!!.rating100,
            initialOrganized = scene!!.organized,
            onSave = { title, details, rating100, organized ->
                viewModel.updateMetadata(title, details, rating100, organized)
            },
            onDismiss = { showEditSheet = false }
        )
    }
}
