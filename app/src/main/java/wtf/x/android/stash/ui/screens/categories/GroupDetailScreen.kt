package wtf.x.android.stash.ui.screens.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import wtf.x.android.stash.data.model.StashGroup
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.ErrorRetryState
import wtf.x.android.stash.ui.components.LoadingBox
import wtf.x.android.stash.ui.components.SceneCard
import wtf.x.android.stash.ui.components.StashAsyncImage
import wtf.x.android.stash.ui.theme.LocalAppSettings
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class GroupDetailViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private val _group = MutableStateFlow<StashGroup?>(null)
    val group: StateFlow<StashGroup?> = _group.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun load(id: String) {
        viewModelScope.launch {
            _error.value = null
            runSuspendCatching { repository.graphQl.findGroupDetail(id) }
                .onSuccess { _group.value = it }
                .onFailure { _error.value = it.message ?: "Error" }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupDetailScreen(
    groupId: String,
    onBack: () -> Unit,
    onOpenScene: (String) -> Unit,
    onOpenStudio: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
    viewModel: GroupDetailViewModel = hiltViewModel()
) {
    val group by viewModel.group.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    var showBackCover by remember { mutableStateOf(false) }

    LaunchedEffect(groupId) { viewModel.load(groupId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(group?.name ?: stringResource(R.string.tab_groups), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    val scenes = group?.scenes.orEmpty()
                    if (scenes.isNotEmpty()) {
                        IconButton(onClick = {
                            onOpenScene(scenes[Random.nextInt(scenes.size)].id)
                        }) {
                            Icon(painter = painterResource(R.drawable.ic_casino), contentDescription = stringResource(R.string.action_random_jump))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        when {
            error != null -> ErrorRetryState(error ?: "", onRetry = { viewModel.load(groupId) }, modifier = Modifier.padding(innerPadding))
            group == null -> LoadingBox(Modifier.padding(innerPadding))
            else -> {
                val g = group!!
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        bottom = innerPadding.calculateBottomPadding() + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val coverPath = if (showBackCover && !g.backImagePath.isNullOrBlank()) {
                                g.backImagePath
                            } else {
                                g.frontImagePath
                            }
                            StashAsyncImage(
                                url = viewModel.repository.resolveUrl(coverPath),
                                contentDescription = g.name,
                                modifier = Modifier
                                    .width(112.dp)
                                    .aspectRatio(0.72f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (!g.backImagePath.isNullOrBlank()) showBackCover = !showBackCover
                                    }
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(g.name, style = MaterialTheme.typography.titleLarge)
                                val directorPrefix = stringResource(R.string.prefix_director)
                                val meta = listOfNotNull(
                                    g.date,
                                    g.director?.let { "$directorPrefix: $it" },
                                    Formatters.formatRating(g.rating100, settings.ratingDisplayMode)
                                ).joinToString("  ")
                                if (meta.isNotEmpty()) {
                                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                if (!g.backImagePath.isNullOrBlank()) {
                                    Text(
                                        text = if (showBackCover) {
                                            stringResource(R.string.showing_back_cover)
                                        } else {
                                            stringResource(R.string.flip_cover_hint)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (!g.synopsis.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = g.synopsis,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FlowRow(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            g.studio?.let { st ->
                                AssistChip(
                                    onClick = { onOpenStudio(st.id) },
                                    label = { Text("${stringResource(R.string.prefix_studio)}: ${st.name}") }
                                )
                            }
                            g.subGroups.forEach { sub ->
                                AssistChip(
                                    onClick = { onOpenGroup(sub.group.id) },
                                    label = { Text("${stringResource(R.string.prefix_group)}: ${sub.group.name}") }
                                )
                            }
                            g.tags.forEach { tg ->
                                SuggestionChip(onClick = { onOpenTag(tg.id) }, label = { Text("#${tg.name}") })
                            }
                        }
                    }

                    item {
                        Text("${stringResource(R.string.nav_scenes)} (${g.scenes.size})", style = MaterialTheme.typography.titleMedium)
                    }

                    itemsIndexed(g.scenes, key = { _, sc -> sc.id }) { _, sc ->
                        SceneCard(
                            scene = sc,
                            screenshotUrl = viewModel.repository.resolveUrl(sc.paths.screenshot),
                            onClick = { onOpenScene(sc.id) }
                        )
                    }
                }
            }
        }
    }
}
