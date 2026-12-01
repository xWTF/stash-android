package wtf.x.android.stash.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import wtf.x.android.stash.R
import wtf.x.android.stash.data.repository.StashRepository

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(strokeWidth = 3.dp)
    }
}

@Composable
fun EmptyContentState(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes iconRes: Int = R.drawable.ic_folder_open,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun ErrorRetryState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onManageServers: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_cloud_off),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(text = stringResource(R.string.state_loading_failed), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onRetry) {
                Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_retry))
            }
            if (onManageServers != null) {
                OutlinedButton(onClick = onManageServers) {
                    Text(stringResource(R.string.action_switch_server))
                }
            }
        }
    }
}

@Composable
fun <T : Any> pagingStateHandled(
    items: LazyPagingItems<T>,
    emptyTitle: String,
    emptySubtitle: String? = null,
    onManageServers: (() -> Unit)? = null
): Boolean {
    val refresh = items.loadState.refresh
    return when {
        refresh is LoadState.Loading && items.itemCount == 0 -> {
            LoadingBox()
            true
        }
        refresh is LoadState.Error && items.itemCount == 0 -> {
            ErrorRetryState(
                message = refresh.error.message ?: stringResource(R.string.state_loading_failed),
                onRetry = { items.retry() },
                onManageServers = onManageServers
            )
            true
        }
        refresh is LoadState.NotLoading && items.itemCount == 0 -> {
            EmptyContentState(
                title = emptyTitle,
                subtitle = emptySubtitle ?: stringResource(R.string.empty_filter_hint)
            )
            true
        }
        else -> false
    }
}

/**
 * Automatically refreshes Paging lists and Detail states:
 * 1) Immediately upon returning (`ON_RESUME`) if any mutation or WebSocket job finished while away,
 * 2) Live while `RESUMED` whenever Stash's WebSocket (`jobsSubscribe` / `scanCompleteSubscribe`) reports completion.
 */
@Composable
fun ObserveMutationsAndRefresh(
    repository: StashRepository,
    onRefresh: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestMutation by repository.mutationVersion.collectAsStateWithLifecycle()
    var lastAppliedMutation by rememberSaveable { mutableLongStateOf(latestMutation) }

    LaunchedEffect(latestMutation) {
        if (latestMutation > lastAppliedMutation &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            lastAppliedMutation = latestMutation
            onRefresh()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = repository.mutationVersion.value
                if (now > lastAppliedMutation) {
                    lastAppliedMutation = now
                    onRefresh()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
fun OrganizedIconButton(
    organized: Boolean,
    onToggle: () -> Unit,
    unselectedTint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    IconButton(onClick = onToggle) {
        Icon(
            painter = painterResource(if (organized) R.drawable.ic_inventory2_filled else R.drawable.ic_inventory2),
            contentDescription = stringResource(R.string.action_toggle_organized),
            tint = if (organized) MaterialTheme.colorScheme.primary else unselectedTint
        )
    }
}

@Composable
fun OCounterConfirmDialog(
    currentCount: Int,
    onDecrement: () -> Unit,
    onResetZero: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.o_counter_dialog_title)) },
        text = { Text(stringResource(R.string.o_counter_current_fmt, currentCount)) },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentCount > 0) {
                    FilledTonalButton(
                        onClick = {
                            onDecrement()
                            onDismiss()
                        }
                    ) {
                        Text(stringResource(R.string.o_counter_decrement))
                    }
                }
                Button(
                    onClick = {
                        onResetZero()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.o_counter_reset_zero))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
