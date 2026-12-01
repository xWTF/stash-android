package wtf.x.android.stash.ui.components

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import wtf.x.android.stash.R
import wtf.x.android.stash.data.model.AuthMode
import wtf.x.android.stash.data.model.ServerProfile
import kotlin.math.roundToInt

/**
 * Collapsing header container for tabbed detail screens (Performer / Studio / Tag):
 * Scrolling upward collapses [collapsibleHeader] to 0px so only [stickyBar] remains pinned above [body].
 * Consumes strictly vertical deltas (`x = 0f`) so horizontal pager swipes stay 100% responsive.
 */
@Composable
fun CollapsibleHeaderScaffoldContent(
    collapsibleHeader: @Composable () -> Unit,
    stickyBar: @Composable () -> Unit,
    body: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    var headerHeightPx by remember { mutableFloatStateOf(0f) }
    var headerOffsetPx by rememberSaveable { mutableFloatStateOf(0f) }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && headerHeightPx > 0f && headerOffsetPx > -headerHeightPx) {
                    val newOffset = (headerOffsetPx + available.y).coerceAtLeast(-headerHeightPx)
                    val consumedY = newOffset - headerOffsetPx
                    headerOffsetPx = newOffset
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (available.y > 0f && headerOffsetPx < 0f) {
                    val newOffset = (headerOffsetPx + available.y).coerceAtMost(0f)
                    val consumedY = newOffset - headerOffsetPx
                    headerOffsetPx = newOffset
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }
        }
    }

    SubcomposeLayout(
        modifier = modifier
            .clipToBounds()
            .nestedScroll(nestedScrollConnection)
    ) { constraints ->
        val looseConstraints = constraints.copy(minHeight = 0)
        val headerPlaceables = subcompose("header", collapsibleHeader).map { it.measure(looseConstraints) }
        val measuredHeaderH = headerPlaceables.maxOfOrNull { it.height } ?: 0
        headerHeightPx = measuredHeaderH.toFloat()
        val clampedOffset = headerOffsetPx.coerceIn(-headerHeightPx, 0f)
        if (clampedOffset != headerOffsetPx) headerOffsetPx = clampedOffset

        val visibleHeaderH = (measuredHeaderH + clampedOffset.roundToInt()).coerceAtLeast(0)

        val stickyPlaceables = subcompose("sticky", stickyBar).map { it.measure(looseConstraints) }
        val stickyH = stickyPlaceables.maxOfOrNull { it.height } ?: 0

        val bodyHeight = (constraints.maxHeight - visibleHeaderH - stickyH).coerceAtLeast(0)
        val bodyConstraints = Constraints.fixed(constraints.maxWidth, bodyHeight)
        val bodyPlaceables = subcompose("body", body).map { it.measure(bodyConstraints) }

        layout(constraints.maxWidth, constraints.maxHeight) {
            val headerY = clampedOffset.roundToInt()
            headerPlaceables.forEach { it.placeRelative(0, headerY) }
            stickyPlaceables.forEach { it.placeRelative(0, visibleHeaderH) }
            bodyPlaceables.forEach { it.placeRelative(0, visibleHeaderH + stickyH) }
        }
    }
}

/**
 * Pull-to-refresh wrapper that shows the top refresh indicator ONLY on manual user pull gestures,
 * keeping background WebSocket & on-return Paging refreshes silent (smooth DiffUtil updates only).
 */
@Composable
fun <T : Any> PagingPullToRefreshBox(
    items: LazyPagingItems<T>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var manualPullRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(items.loadState.refresh) {
        if (items.loadState.refresh !is LoadState.Loading) {
            manualPullRefreshing = false
        }
    }
    PullToRefreshBox(
        isRefreshing = manualPullRefreshing,
        onRefresh = {
            manualPullRefreshing = true
            items.refresh()
        },
        modifier = modifier
    ) {
        content()
    }
}

/**
 * Scroll-isolated ModalBottomSheet wrapper:
 * Absorbs unconsumed vertical scroll & fling deltas inside the sheet body so upward scrolling
 * never drags/dismisses the drawer accidentally and scroll boundaries never bounce the sheet.
 * Dragging the top handle bar, tapping the scrim, or pressing Back still dismisses normally.
 */
@Composable
fun StableModalBottomSheet(
    onDismissRequest: () -> Unit,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val absorbVerticalLeak = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = Offset(0f, available.y)

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity = Velocity(0f, available.y)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nestedScroll(absorbVerticalLeak)
                    .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

@Composable
fun ServerQuickSwitcherSheet(
    servers: List<ServerProfile>,
    activeServerId: String?,
    onSelectServer: (ServerProfile) -> Unit,
    onEditServer: (ServerProfile) -> Unit,
    onAddServer: () -> Unit,
    onDismiss: () -> Unit
) {
    StableModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.action_switch_server), style = MaterialTheme.typography.titleLarge)
            FilledTonalButton(
                onClick = {
                    onDismiss()
                    onAddServer()
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(painter = painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_add_server))
            }
        }

        Spacer(Modifier.height(2.dp))

        servers.forEach { profile ->
            val isSelected = profile.id == activeServerId
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelectServer(profile)
                        onDismiss()
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(if (isSelected) R.drawable.ic_check_circle else R.drawable.ic_dns),
                        contentDescription = null,
                        tint = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val authBadge = when (profile.authMode) {
                            AuthMode.CREDENTIALS -> "${stringResource(R.string.username_label)}: ${profile.username}"
                            AuthMode.API_KEY -> stringResource(R.string.auth_api_key)
                            AuthMode.NONE -> stringResource(R.string.auth_none)
                        }
                        Text(
                            text = "${profile.normalizedBaseUrl}  $authBadge",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = {
                        onDismiss()
                        onEditServer(profile)
                    }) {
                        Icon(painter = painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.action_edit))
                    }
                }
            }
        }
    }
}
