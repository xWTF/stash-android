package wtf.x.android.stash.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import wtf.x.android.stash.R
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.ServerProfile
import wtf.x.android.stash.ui.theme.LocalAppSettings

@Composable
fun CategoryTopBar(
    title: String,
    activeServer: ServerProfile?,
    spec: ListQuerySpec,
    onSearchQueryChange: (String) -> Unit,
    onOpenFilterSheet: () -> Unit,
    onRandomPickOrShuffle: () -> Unit,
    onReshuffleRandomSort: (() -> Unit)? = null,
    onClearSavedPreset: (() -> Unit)? = null,
    onOpenServerSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleSfwQuick: (() -> Unit)? = null,
    extraTrailingAction: (@Composable () -> Unit)? = null
) {
    var searchExpanded by rememberSaveable { mutableStateOf(spec.searchQuery.isNotEmpty()) }
    val focusManager = LocalFocusManager.current
    val settings = LocalAppSettings.current
    val hasActiveFilter = spec.hasActiveCriteria

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 4.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onOpenServerSwitcher)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dns),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = activeServer?.name ?: stringResource(R.string.state_not_connected),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_expand_more),
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                if (extraTrailingAction != null) {
                    extraTrailingAction()
                }

                IconButton(onClick = {
                    if (searchExpanded && spec.searchQuery.isNotEmpty()) {
                        onSearchQueryChange("")
                    }
                    searchExpanded = !searchExpanded
                }) {
                    Icon(
                        painter = painterResource(if (searchExpanded) R.drawable.ic_close else R.drawable.ic_search),
                        contentDescription = stringResource(R.string.action_search)
                    )
                }

                IconButton(onClick = onRandomPickOrShuffle) {
                    Icon(
                        painter = painterResource(R.drawable.ic_casino),
                        contentDescription = stringResource(R.string.action_random_jump)
                    )
                }

                IconButton(onClick = onOpenFilterSheet) {
                    BadgedBox(
                        badge = {
                            if (hasActiveFilter) Badge()
                        }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_filter_list),
                            contentDescription = stringResource(R.string.title_filter_and_sort),
                            tint = if (hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (settings.sfwBlurMode && onToggleSfwQuick != null) {
                    IconButton(onClick = onToggleSfwQuick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_visibility_off),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                IconButton(onClick = onOpenSettings) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings),
                        contentDescription = stringResource(R.string.title_settings)
                    )
                }
            }

            if (spec.appliedSavedFilterName != null || spec.sortField == "random") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    spec.appliedSavedFilterName?.let { presetName ->
                        InputChip(
                            selected = true,
                            onClick = { onClearSavedPreset?.invoke() },
                            label = { Text(presetName) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bookmark),
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        )
                    }
                    if (spec.sortField == "random" && onReshuffleRandomSort != null) {
                        AssistChip(
                            onClick = onReshuffleRandomSort,
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.action_random_reshuffle)) }
                        )
                    }
                }
            }

            AnimatedVisibility(visible = searchExpanded) {
                OutlinedTextField(
                    value = spec.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("${stringResource(R.string.action_search)}...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = { Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null) },
                    trailingIcon = {
                        if (spec.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.action_clear)
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp)
                )
            }
        }
    }
}
