package wtf.x.android.stash.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.data.model.Gallery
import wtf.x.android.stash.data.model.Performer
import wtf.x.android.stash.data.model.Scene
import wtf.x.android.stash.data.model.SceneMarker
import wtf.x.android.stash.data.model.StashGroup
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.model.Studio
import wtf.x.android.stash.data.model.Tag
import wtf.x.android.stash.ui.theme.LocalAppSettings

@Composable
private fun OverlayBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Black.copy(alpha = 0.68f),
    contentColor: Color = Color.White
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/**
 * Distortion-free video & poster cover container:
 * Never trusts Stash's reported video dimensions! Always renders the foreground cover with `ContentScale.Fit`
 * (`contain`) based strictly on the actual decoded cover image:
 * - Standard ~16:9 covers naturally fill the 16:9 card edge-to-edge without needing a blurred backdrop.
 * - Any vertical (`9:16`, `2:3`, `3:4`), square (`1:1`), `4:3`, or ultrawide cover is centered cleanly
 *   with a darkened blurred ambient backdrop — zero stretching, zero squishing, and zero cropped posters!
 */
@Composable
fun AdaptiveVideoCover(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    onRatioResolved: ((Float) -> Unit)? = null
) {
    var decodedRatio by remember(url) { mutableFloatStateOf(16f / 9f) }
    val needsAmbientBackdrop = kotlin.math.abs(decodedRatio - (16f / 9f)) > 0.08f

    Box(modifier = modifier.background(Color(0xFF101114))) {
        if (needsAmbientBackdrop) {
            StashAsyncImage(
                url = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                showPlaceholderBackground = false,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(20.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
            )
        }
        StashAsyncImage(
            url = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            showPlaceholderBackground = false,
            onIntrinsicRatioResolved = { ratio ->
                decodedRatio = ratio
                onRatioResolved?.invoke(ratio)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun SceneCard(
    scene: Scene,
    screenshotUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = LocalAppSettings.current
    val file = scene.primaryFile
    val duration = file?.duration ?: 0.0
    val resumeRatio = if (duration > 1.0 && (scene.resumeTime ?: 0.0) > 1.0) {
        ((scene.resumeTime ?: 0.0) / duration).toFloat().coerceIn(0f, 1f)
    } else 0f

    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            AdaptiveVideoCover(
                url = screenshotUrl,
                contentDescription = scene.displayTitle,
                modifier = Modifier.fillMaxSize()
            )

            if (settings.showCardMetadataBadges) {
                val res = file?.let { Formatters.formatResolutionBadge(it.width, it.height) }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (res != null) OverlayBadge(text = res)
                    Formatters.formatRating(scene.rating100, settings.ratingDisplayMode)?.let {
                        OverlayBadge(
                            text = it,
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                if (duration > 0.0) {
                    OverlayBadge(
                        text = Formatters.formatDuration(duration),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    )
                }
            }

            if (resumeRatio > 0.02f) {
                LinearProgressIndicator(
                    progress = { resumeRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter)
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = scene.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val metaParts = buildList {
                scene.studio?.name?.let { add(it) }
                if (scene.performers.isNotEmpty()) {
                    add(scene.performers.joinToString(", ") { it.name })
                }
                scene.date?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            if (metaParts.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = metaParts.joinToString("  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ImageGridCard(
    image: StashImage,
    thumbnailUrl: String?,
    masonryAspect: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = LocalAppSettings.current
    var actualRatio by remember(image.id, thumbnailUrl) { mutableFloatStateOf(image.aspectRatio) }
    val ratio = if (masonryAspect) actualRatio else 0.8f

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
        ) {
            StashAsyncImage(
                url = thumbnailUrl,
                contentDescription = image.displayTitle,
                contentScale = if (masonryAspect) ContentScale.Fit else ContentScale.Crop,
                maxDecodePx = 640,
                onIntrinsicRatioResolved = { r ->
                    actualRatio = r.coerceIn(0.35f, 2.8f)
                },
                modifier = Modifier.fillMaxSize()
            )

            if (settings.showCardMetadataBadges) {
                Formatters.formatRating(image.rating100, settings.ratingDisplayMode)?.let {
                    OverlayBadge(
                        text = it,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    )
                }
                val res = Formatters.formatResolutionBadge(image.width, image.height)
                if (res != null && (image.width >= 1920 || image.height >= 1920)) {
                    OverlayBadge(
                        text = res,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun GalleryCard(
    gallery: Gallery,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = LocalAppSettings.current
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.74f)
        ) {
            StashAsyncImage(
                url = coverUrl,
                contentDescription = gallery.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OverlayBadge(text = "${gallery.imageCount} P")
                Formatters.formatRating(gallery.rating100, settings.ratingDisplayMode)?.let {
                    OverlayBadge(
                        text = it,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = gallery.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = gallery.studio?.name
                    ?: gallery.performers.firstOrNull()?.name
                    ?: gallery.date
                if (!sub.isNullOrBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun PerformerCard(
    performer: Performer,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleFavorite: (() -> Unit)? = null
) {
    val navScenes = stringResource(R.string.nav_scenes)
    val navGalleries = stringResource(R.string.nav_galleries)
    val navImages = stringResource(R.string.nav_images)
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
        ) {
            StashAsyncImage(
                url = imageUrl,
                contentDescription = performer.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                        )
                    )
            )
            if (onToggleFavorite != null) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleFavorite)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(if (performer.favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border),
                            contentDescription = null,
                            tint = if (performer.favorite) Color(0xFFFF6B81) else Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = performer.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val counts = buildList {
                    if (performer.sceneCount > 0) add("${performer.sceneCount} $navScenes")
                    if (performer.galleryCount > 0) add("${performer.galleryCount} $navGalleries")
                    if (performer.imageCount > 0) add("${performer.imageCount} $navImages")
                }.joinToString("  ")
                if (counts.isNotEmpty()) {
                    Text(
                        text = counts,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun StudioCard(
    studio: Studio,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            AdaptiveVideoCover(
                url = imageUrl,
                contentDescription = studio.name,
                modifier = Modifier.fillMaxSize()
            )
            if (studio.favorite) {
                Icon(
                    painter = painterResource(R.drawable.ic_favorite_filled),
                    contentDescription = null,
                    tint = Color(0xFFFF6B81),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(18.dp)
                )
            }
        }
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = studio.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val counts = "${studio.sceneCount} ${stringResource(R.string.nav_scenes)}  " +
                "${studio.galleryCount} ${stringResource(R.string.nav_galleries)}  " +
                "${studio.imageCount} ${stringResource(R.string.nav_images)}"
            Text(
                text = counts,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagCard(
    tag: Tag,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StashAsyncImage(
                url = imageUrl,
                contentDescription = tag.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = tag.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (tag.favorite) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            painter = painterResource(R.drawable.ic_favorite_filled),
                            contentDescription = null,
                            tint = Color(0xFFFF6B81),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                if (!tag.description.isNullOrBlank()) {
                    Text(
                        text = tag.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (tag.sceneCount > 0) Text("${tag.sceneCount} ${stringResource(R.string.nav_scenes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    if (tag.galleryCount > 0) Text("${tag.galleryCount} ${stringResource(R.string.nav_galleries)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    if (tag.imageCount > 0) Text("${tag.imageCount} ${stringResource(R.string.nav_images)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    if (tag.performerCount > 0) Text("${tag.performerCount} ${stringResource(R.string.nav_performers)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun GroupCard(
    group: StashGroup,
    frontCoverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
        ) {
            StashAsyncImage(
                url = frontCoverUrl,
                contentDescription = group.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            OverlayBadge(
                text = "${group.sceneCount} ${stringResource(R.string.nav_scenes)}",
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            )
        }
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = group.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOfNotNull(group.studio?.name, group.date).joinToString("  ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SceneMarkerCard(
    marker: SceneMarker,
    screenshotUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            AdaptiveVideoCover(
                url = screenshotUrl,
                contentDescription = marker.title,
                modifier = Modifier.fillMaxSize()
            )
            OverlayBadge(
                text = Formatters.formatDuration(marker.seconds),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
            OverlayBadge(
                text = marker.primaryTag.name,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            )
        }
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = marker.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            marker.scene?.displayTitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
