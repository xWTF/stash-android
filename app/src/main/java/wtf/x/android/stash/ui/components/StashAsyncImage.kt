package wtf.x.android.stash.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import wtf.x.android.stash.core.media.StashCacheKeys
import wtf.x.android.stash.ui.theme.LocalAppSettings

@Composable
fun StashAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    maxDecodePx: Int = 540,
    ignoreSfwBlur: Boolean = false,
    showPlaceholderBackground: Boolean = true,
    onIntrinsicRatioResolved: ((Float) -> Unit)? = null
) {
    val context = LocalContext.current
    val settings = LocalAppSettings.current
    val shouldBlur = settings.sfwBlurMode && !ignoreSfwBlur

    val request = remember(url, maxDecodePx) {
        if (url.isNullOrBlank()) null
        else ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey(StashCacheKeys.thumb(url))
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .allowHardware(true)
            .size(Size(maxDecodePx, maxDecodePx))
            .scale(Scale.FIT)
            .precision(Precision.INEXACT)
            .crossfade(100)
            .build()
    }

    Box(
        modifier = if (showPlaceholderBackground) {
            modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
        } else {
            modifier
        }
    ) {
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onSuccess = { state ->
                    if (onIntrinsicRatioResolved != null) {
                        val imgW = state.result.image.width
                        val imgH = state.result.image.height
                        if (imgW > 1 && imgH > 1) {
                            onIntrinsicRatioResolved(imgW.toFloat() / imgH.toFloat())
                        } else {
                            val sz = state.painter.intrinsicSize
                            if (sz.width > 1f && sz.height > 1f && sz.width.isFinite() && sz.height.isFinite()) {
                                onIntrinsicRatioResolved(sz.width / sz.height)
                            }
                        }
                    }
                },
                modifier = Modifier
                    .matchParentSize()
                    .then(if (shouldBlur) Modifier.blur(22.dp) else Modifier)
            )
        }
    }
}
