package wtf.x.android.stash.ui.screens.images

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import wtf.x.android.stash.core.media.DecodePriority
import wtf.x.android.stash.core.media.ProgressiveDecodeStage
import wtf.x.android.stash.core.media.ProgressiveImageLoader
import wtf.x.android.stash.core.media.StashCacheKeys
import wtf.x.android.stash.data.model.ImageFitMode
import wtf.x.android.stash.data.model.StashImage
import kotlin.math.abs
import kotlin.math.max

/**
 * Two-stage priority-aware viewer image composable:
 * - Stage 0: Instant thumbnail base layer from Coil RAM/disk cache (`0ms` black-frame-free transition).
 * - Stage 1: Full-frame subsampled preview (for >3MB files) followed by EXIF-accurate hardware `ImageBitmap`.
 * - Displays only a 2dp top hairline indicator if network transfer exceeds 360ms over an already-visible thumbnail.
 */
@Composable
internal fun ProgressiveViewerImage(
    image: StashImage,
    thumbUrl: String?,
    fullUrl: String?,
    progressiveLoader: ProgressiveImageLoader,
    enableHdr: Boolean,
    isCurrentPage: Boolean,
    isZoomedDeep: Boolean,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    onIntrinsicRatio: ((Float) -> Unit)? = null
) {
    val context = LocalContext.current
    var previewBitmap by remember(image.id, fullUrl) { mutableStateOf<ImageBitmap?>(null) }
    var fullBitmap by remember(image.id, fullUrl) { mutableStateOf<ImageBitmap?>(null) }
    var loadedHiRes by remember(image.id, fullUrl) { mutableStateOf(false) }
    var thumbLoaded by remember(image.id, thumbUrl) { mutableStateOf(false) }
    var isDecodingFinal by remember(image.id, fullUrl) { mutableStateOf(true) }
    var showDelayedProgress by remember(image.id, fullUrl) { mutableStateOf(false) }

    LaunchedEffect(isDecodingFinal) {
        if (isDecodingFinal) {
            delay(360L)
            if (isDecodingFinal) showDelayedProgress = true
        } else {
            showDelayedProgress = false
        }
    }

    val targetDim = if (isZoomedDeep) 4096 else 2560
    val priority = if (isCurrentPage) DecodePriority.CURRENT_VISIBLE else DecodePriority.ADJACENT_PAGE
    LaunchedEffect(image.id, fullUrl, targetDim, enableHdr, priority) {
        if (fullUrl.isNullOrBlank()) {
            isDecodingFinal = false
            return@LaunchedEffect
        }
        if (fullBitmap != null && (!isZoomedDeep || loadedHiRes)) {
            isDecodingFinal = false
            return@LaunchedEffect
        }
        if (fullBitmap == null) isDecodingFinal = true
        progressiveLoader.loadProgressive(
            fullUrl = fullUrl,
            targetMaxDimPx = targetDim,
            preferWideGamutHdr = enableHdr,
            priority = priority
        ).collect { stage ->
            when (stage) {
                is ProgressiveDecodeStage.PreviewPass -> {
                    if (fullBitmap == null) {
                        previewBitmap = stage.bitmap
                        onIntrinsicRatio?.invoke(stage.intrinsicRatio)
                    }
                }
                is ProgressiveDecodeStage.FinalFull -> {
                    fullBitmap = stage.bitmap
                    if (targetDim > 2600) loadedHiRes = true
                    previewBitmap = null
                    isDecodingFinal = false
                    onIntrinsicRatio?.invoke(stage.intrinsicRatio)
                }
                ProgressiveDecodeStage.Failed -> {
                    isDecodingFinal = false
                }
            }
        }
    }

    val thumbRequest = remember(image.id, thumbUrl) {
        val u = thumbUrl ?: fullUrl
        if (u.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(u)
                .memoryCacheKey(StashCacheKeys.thumb(u))
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .allowHardware(true)
                .size(Size(540, 540))
                .scale(Scale.FIT)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .build()
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (fullBitmap == null && thumbRequest != null) {
            AsyncImage(
                model = thumbRequest,
                contentDescription = image.displayTitle,
                contentScale = contentScale,
                onState = { st ->
                    if (st is AsyncImagePainter.State.Success) {
                        thumbLoaded = true
                        val imgW = st.result.image.width
                        val imgH = st.result.image.height
                        if (imgW > 1 && imgH > 1) {
                            onIntrinsicRatio?.invoke(imgW.toFloat() / imgH.toFloat())
                        } else {
                            val sz = st.painter.intrinsicSize
                            if (sz.width > 1f && sz.height > 1f && sz.width.isFinite() && sz.height.isFinite()) {
                                onIntrinsicRatio?.invoke(sz.width / sz.height)
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        val activeProgressive = fullBitmap ?: previewBitmap
        if (activeProgressive != null) {
            Image(
                bitmap = activeProgressive,
                contentDescription = image.displayTitle,
                contentScale = contentScale,
                filterQuality = if (fullBitmap != null) FilterQuality.Medium else FilterQuality.Low,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isDecodingFinal && showDelayedProgress) {
            if (thumbLoaded || previewBitmap != null) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .align(Alignment.TopCenter)
                )
            } else {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.7f),
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

/**
 * Content-bounds-aware zoom, pan, tap-zone & swipe-to-dismiss container:
 * - Computes exact rendered `(baseW, baseH)` at `scale = 1f` so ultrawide (`21:9`) or letterboxed images
 *   never pan into empty black void (`maxY == 0f` whenever `baseH * scale <= containerH`).
 * - Double-tapping inside black letterbox bars clamps the focal point onto the actual image rectangle.
 * - Hands off horizontal drags seamlessly to parent `HorizontalPager` when hitting pan bounds.
 */
@Composable
internal fun ZoomablePageContainer(
    imageAspectRatio: Float,
    fitMode: ImageFitMode,
    tapZonesEnabled: Boolean,
    onCenterTap: () -> Unit,
    onLeftEdgeTap: () -> Unit,
    onRightEdgeTap: () -> Unit,
    onSwipeDownDismiss: () -> Unit,
    content: @Composable (ContentScale, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }

    val contentScale = when (fitMode) {
        ImageFitMode.FIT_SCREEN -> ContentScale.Fit
        ImageFitMode.FIT_WIDTH -> ContentScale.FillWidth
        ImageFitMode.CROP_FILL -> ContentScale.Crop
    }

    fun renderedImageBaseSize(): Pair<Float, Float> {
        val cw = containerSize.width.toFloat().coerceAtLeast(1f)
        val ch = containerSize.height.toFloat().coerceAtLeast(1f)
        val safeAspect = imageAspectRatio.coerceIn(0.15f, 6.0f)
        val containerAspect = cw / ch
        return when (fitMode) {
            ImageFitMode.FIT_SCREEN -> {
                if (safeAspect > containerAspect) cw to (cw / safeAspect) else (ch * safeAspect) to ch
            }
            ImageFitMode.FIT_WIDTH -> cw to (cw / safeAspect)
            ImageFitMode.CROP_FILL -> cw to ch
        }
    }

    fun maxPanBounds(forScale: Float): Pair<Float, Float> {
        if (forScale <= 1.01f || containerSize.width == 0 || containerSize.height == 0) {
            return 0f to 0f
        }
        val cw = containerSize.width.toFloat()
        val ch = containerSize.height.toFloat()
        val (baseW, baseH) = renderedImageBaseSize()
        val maxX = max(0f, (baseW * forScale - cw) / 2f)
        val maxY = max(0f, (baseH * forScale - ch) / 2f)
        return maxX to maxY
    }

    fun clampOffsets(forScale: Float, rawX: Float, rawY: Float): Offset {
        val (maxX, maxY) = maxPanBounds(forScale)
        return Offset(
            x = rawX.coerceIn(-maxX, maxX),
            y = rawY.coerceIn(-maxY, maxY)
        )
    }

    suspend fun animateTransformTo(targetScale: Float, targetX: Float, targetY: Float, durationMs: Int = 210) {
        val startScale = scale
        val startX = offsetX
        val startY = offsetY
        val anim = Animatable(0f)
        anim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
        ) {
            val t = value
            val curS = startScale + (targetScale - startScale) * t
            scale = curS
            val clamped = clampOffsets(
                curS,
                startX + (targetX - startX) * t,
                startY + (targetY - startY) * t
            )
            offsetX = clamped.x
            offsetY = clamped.y
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(tapZonesEnabled, imageAspectRatio, fitMode) {
                detectTapGestures(
                    onTap = { tapPos ->
                        val w = containerSize.width.toFloat().coerceAtLeast(1f)
                        if (scale <= 1.03f && tapZonesEnabled) {
                            when {
                                tapPos.x < w * 0.22f -> onLeftEdgeTap()
                                tapPos.x > w * 0.78f -> onRightEdgeTap()
                                else -> onCenterTap()
                            }
                        } else {
                            onCenterTap()
                        }
                    },
                    onDoubleTap = { tapPos ->
                        scope.launch {
                            if (scale > 1.05f) {
                                animateTransformTo(1f, 0f, 0f, durationMs = 200)
                            } else {
                                val cw = containerSize.width.toFloat().coerceAtLeast(1f)
                                val ch = containerSize.height.toFloat().coerceAtLeast(1f)
                                val cx = cw / 2f
                                val cy = ch / 2f
                                val (baseW, baseH) = renderedImageBaseSize()

                                val fillRatio = max(ch / baseH.coerceAtLeast(1f), cw / baseW.coerceAtLeast(1f))
                                val targetScale = if (fillRatio in 1.45f..3.6f) fillRatio else 2.6f

                                val halfW = baseW / 2f
                                val halfH = baseH / 2f
                                val focalX = if (tapPos.x in (cx - halfW)..(cx + halfW)) tapPos.x else cx
                                val focalY = if (tapPos.y in (cy - halfH)..(cy + halfH)) tapPos.y else cy

                                val desired = clampOffsets(
                                    targetScale,
                                    (cx - focalX) * (targetScale - 1f),
                                    (cy - focalY) * (targetScale - 1f)
                                )
                                animateTransformTo(targetScale, desired.x, desired.y, durationMs = 220)
                            }
                        }
                    }
                )
            }
            .pointerInput(imageAspectRatio, fitMode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var verticalDragAccum = 0f
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pointerCount >= 2 || zoomChange != 1f) {
                            val oldScale = scale
                            val newScale = (oldScale * zoomChange).coerceIn(0.85f, 8f)
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val cx = containerSize.width / 2f
                            val cy = containerSize.height / 2f
                            val zoomShiftX = if (centroid != Offset.Unspecified) {
                                (cx - centroid.x) * (newScale / oldScale - 1f)
                            } else 0f
                            val zoomShiftY = if (centroid != Offset.Unspecified) {
                                (cy - centroid.y) * (newScale / oldScale - 1f)
                            } else 0f

                            scale = newScale
                            val clamped = clampOffsets(
                                newScale,
                                offsetX * (newScale / oldScale) + zoomShiftX + panChange.x,
                                offsetY * (newScale / oldScale) + zoomShiftY + panChange.y
                            )
                            offsetX = clamped.x
                            offsetY = clamped.y
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (scale > 1.02f) {
                            val (maxX, _) = maxPanBounds(scale)
                            val proposedX = offsetX + panChange.x
                            val hittingHorizontalEdge = abs(panChange.x) > abs(panChange.y) &&
                                ((proposedX > maxX + 4f && panChange.x > 0f) ||
                                    (proposedX < -maxX - 4f && panChange.x < 0f))

                            val clamped = clampOffsets(scale, proposedX, offsetY + panChange.y)
                            offsetX = clamped.x
                            offsetY = clamped.y

                            if (!hittingHorizontalEdge) {
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } else {
                            if (abs(panChange.y) > abs(panChange.x) * 1.6f && panChange.y > 0f) {
                                verticalDragAccum += panChange.y
                                dismissDragY = verticalDragAccum.coerceAtLeast(0f)
                                if (verticalDragAccum > 24f) {
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (scale < 1f) {
                        scope.launch {
                            animateTransformTo(1f, 0f, 0f, durationMs = 160)
                        }
                    }
                    if (dismissDragY > 240f) {
                        dismissDragY = 0f
                        onSwipeDownDismiss()
                    } else if (dismissDragY > 0f) {
                        dismissDragY = 0f
                    }
                }
            }
            .graphicsLayer {
                val dismissScale = (1f - (dismissDragY / 1800f)).coerceIn(0.82f, 1f)
                scaleX = scale * dismissScale
                scaleY = scale * dismissScale
                translationX = offsetX
                translationY = offsetY + dismissDragY
            },
        contentAlignment = Alignment.Center
    ) {
        content(contentScale, scale > 1.85f)
    }
}
