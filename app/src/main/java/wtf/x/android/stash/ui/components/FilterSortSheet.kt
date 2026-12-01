package wtf.x.android.stash.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.FilterLookupItem
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.SavedFilterDto
import wtf.x.android.stash.data.model.SortDirection
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.network.FilterDirectoryData
import wtf.x.android.stash.data.network.StashFilterTranslator
import wtf.x.android.stash.data.repository.StashRepository
import kotlin.random.Random

data class SortOption(
    val field: String,
    @StringRes val labelRes: Int
)

fun sortOptionsForMode(mode: StashFilterMode): List<SortOption> = when (mode) {
    StashFilterMode.SCENES -> listOf(
        SortOption("date", R.string.sort_date),
        SortOption("created_at", R.string.sort_created_at),
        SortOption("updated_at", R.string.sort_updated_at),
        SortOption("title", R.string.sort_title),
        SortOption("rating", R.string.sort_rating),
        SortOption("duration", R.string.sort_duration),
        SortOption("filesize", R.string.sort_filesize),
        SortOption("resolution", R.string.sort_resolution),
        SortOption("play_count", R.string.sort_play_count),
        SortOption("o_counter", R.string.sort_o_counter),
        SortOption("random", R.string.sort_random)
    )
    StashFilterMode.SCENE_MARKERS -> listOf(
        SortOption("created_at", R.string.sort_created_at),
        SortOption("title", R.string.sort_title),
        SortOption("seconds", R.string.sort_seconds),
        SortOption("duration", R.string.sort_duration),
        SortOption("random", R.string.sort_random)
    )
    StashFilterMode.IMAGES -> listOf(
        SortOption("created_at", R.string.sort_created_at),
        SortOption("date", R.string.sort_date),
        SortOption("path", R.string.sort_path),
        SortOption("title", R.string.sort_title),
        SortOption("rating", R.string.sort_rating),
        SortOption("o_counter", R.string.sort_o_counter),
        SortOption("filesize", R.string.sort_filesize),
        SortOption("resolution", R.string.sort_resolution),
        SortOption("random", R.string.sort_random)
    )
    StashFilterMode.GALLERIES -> listOf(
        SortOption("date", R.string.sort_date),
        SortOption("created_at", R.string.sort_created_at),
        SortOption("title", R.string.sort_title),
        SortOption("path", R.string.sort_path),
        SortOption("rating", R.string.sort_rating),
        SortOption("images_count", R.string.sort_image_count),
        SortOption("random", R.string.sort_random)
    )
    StashFilterMode.PERFORMERS -> listOf(
        SortOption("name", R.string.sort_name),
        SortOption("scenes_count", R.string.sort_scene_count),
        SortOption("images_count", R.string.sort_image_count),
        SortOption("galleries_count", R.string.sort_gallery_count),
        SortOption("rating", R.string.sort_rating),
        SortOption("o_counter", R.string.sort_o_counter),
        SortOption("birthdate", R.string.sort_birthdate),
        SortOption("created_at", R.string.sort_created_at),
        SortOption("random", R.string.sort_random)
    )
    StashFilterMode.STUDIOS, StashFilterMode.TAGS -> listOf(
        SortOption("name", R.string.sort_name),
        SortOption("scenes_count", R.string.sort_scene_count),
        SortOption("images_count", R.string.sort_image_count),
        SortOption("galleries_count", R.string.sort_gallery_count),
        SortOption("created_at", R.string.sort_created_at),
        SortOption("random", R.string.sort_random)
    )
    StashFilterMode.GROUPS -> listOf(
        SortOption("date", R.string.sort_date),
        SortOption("name", R.string.sort_name),
        SortOption("rating", R.string.sort_rating),
        SortOption("scenes_count", R.string.sort_scene_count),
        SortOption("duration", R.string.sort_duration),
        SortOption("created_at", R.string.sort_created_at),
        SortOption("random", R.string.sort_random)
    )
}

/**
 * Compact, universal filter + search + random + layout toolbar for nested sub-lists
 * (PerformerDetail, StudioDetail, TagDetail, etc.) so every sub-list has full filtering & sorting!
 */
@Composable
fun InlineSubListFilterBar(
    spec: ListQuerySpec,
    onSearchChange: (String) -> Unit,
    onOpenFilterSheet: () -> Unit,
    onRandomPick: () -> Unit,
    onReshuffleRandom: () -> Unit,
    onClearSavedPreset: () -> Unit,
    isMasonry: Boolean? = null,
    onToggleMasonry: (() -> Unit)? = null
) {
    var searchOpen by rememberSaveable { mutableStateOf(spec.searchQuery.isNotEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = onOpenFilterSheet,
                leadingIcon = {
                    BadgedBox(badge = { if (spec.hasActiveCriteria) Badge() }) {
                        Icon(painter = painterResource(R.drawable.ic_filter_list), contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                },
                label = { Text(stringResource(R.string.title_filter_and_sort)) }
            )

            AssistChip(
                onClick = onRandomPick,
                leadingIcon = { Icon(painter = painterResource(R.drawable.ic_casino), contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(stringResource(R.string.action_random_jump)) }
            )

            if (spec.sortField == "random") {
                IconButton(onClick = onReshuffleRandom) {
                    Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = stringResource(R.string.action_random_reshuffle))
                }
            }

            Spacer(Modifier.weight(1f))

            if (isMasonry != null && onToggleMasonry != null) {
                IconButton(onClick = onToggleMasonry) {
                    Icon(
                        painter = painterResource(if (isMasonry) R.drawable.ic_grid_view else R.drawable.ic_dashboard),
                        contentDescription = null
                    )
                }
            }

            IconButton(onClick = {
                if (searchOpen && spec.searchQuery.isNotEmpty()) onSearchChange("")
                searchOpen = !searchOpen
            }) {
                Icon(
                    painter = painterResource(if (searchOpen) R.drawable.ic_close else R.drawable.ic_search),
                    contentDescription = stringResource(R.string.action_search)
                )
            }
        }

        if (spec.appliedSavedFilterName != null) {
            InputChip(
                selected = true,
                onClick = onClearSavedPreset,
                label = { Text(spec.appliedSavedFilterName) },
                leadingIcon = { Icon(painter = painterResource(R.drawable.ic_bookmark), contentDescription = null, modifier = Modifier.size(15.dp)) },
                trailingIcon = { Icon(painter = painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(15.dp)) }
            )
        }

        AnimatedVisibility(visible = searchOpen) {
            OutlinedTextField(
                value = spec.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("${stringResource(R.string.action_search)}...") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                trailingIcon = {
                    if (spec.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(painter = painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.action_clear))
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSortSheet(
    mode: StashFilterMode,
    currentSpec: ListQuerySpec,
    defaultSortField: String,
    defaultSortDirection: SortDirection = SortDirection.DESC,
    repository: StashRepository,
    onApply: (ListQuerySpec) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sortOptions = remember(mode) { sortOptionsForMode(mode) }

    var draft by remember(currentSpec) {
        mutableStateOf(
            if (currentSpec.sortField.isBlank()) {
                currentSpec.copy(sortField = defaultSortField, sortDirection = defaultSortDirection)
            } else {
                currentSpec
            }
        )
    }

    var savedFilters by remember { mutableStateOf<List<SavedFilterDto>>(emptyList()) }
    var directory by remember { mutableStateOf(FilterDirectoryData()) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }
    var isEditingPresets by rememberSaveable { mutableStateOf(false) }
    var presetPendingDelete by remember { mutableStateOf<SavedFilterDto?>(null) }

    LaunchedEffect(mode) {
        runSuspendCatching { repository.graphQl.findSavedFilters(mode) }
            .onSuccess { savedFilters = it }
        runSuspendCatching { repository.graphQl.fetchFilterDirectory() }
            .onSuccess { directory = it }
    }

    StableModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.title_filter_and_sort), style = MaterialTheme.typography.titleLarge)
                Row {
                    TextButton(onClick = { showSavePresetDialog = true }) {
                        Icon(painter = painterResource(R.drawable.ic_bookmark_add), contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_save_current_filter))
                    }
                    TextButton(onClick = {
                        draft = draft.resetUserCriteria(defaultSortField, defaultSortDirection)
                    }) {
                        Text(stringResource(R.string.action_reset))
                    }
                }
            }

            // 1. Server Saved Filters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.saved_filters_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (savedFilters.isNotEmpty()) {
                    TextButton(
                        onClick = { isEditingPresets = !isEditingPresets },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            if (isEditingPresets) {
                                stringResource(R.string.action_done_managing)
                            } else {
                                stringResource(R.string.action_manage_presets)
                            }
                        )
                    }
                }
            }
            if (savedFilters.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_saved_filters),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    savedFilters.forEach { preset ->
                        val isApplied = draft.appliedSavedFilterId == preset.id
                        InputChip(
                            selected = isApplied,
                            onClick = {
                                if (isEditingPresets) {
                                    presetPendingDelete = preset
                                } else {
                                    val nextSpec = if (isApplied) {
                                        draft.resetUserCriteria(defaultSortField, defaultSortDirection)
                                    } else {
                                        StashFilterTranslator.applySavedFilterToSpec(draft, preset, defaultSortField)
                                    }
                                    onApply(nextSpec)
                                    onDismiss()
                                }
                            },
                            label = { Text(preset.name) },
                            leadingIcon = {
                                Icon(painter = painterResource(R.drawable.ic_bookmark), contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            trailingIcon = if (isEditingPresets) {
                                {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete_outline),
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null
                        )
                    }
                }
            }

            HorizontalDivider()

            // 2. Sort Field & Direction
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.sort_field_title), style = MaterialTheme.typography.titleSmall)
                if (draft.sortField == "random") {
                    TextButton(onClick = {
                        draft = draft.copy(randomSeed = Random.nextInt(10_000_000, 99_999_999))
                    }) {
                        Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_random_reshuffle))
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                sortOptions.forEach { opt ->
                    FilterChip(
                        selected = draft.sortField == opt.field,
                        onClick = {
                            draft = draft.copy(
                                sortField = opt.field,
                                randomSeed = if (opt.field == "random") Random.nextInt(10_000_000, 99_999_999) else draft.randomSeed
                            )
                        },
                        label = { Text(stringResource(opt.labelRes)) }
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = draft.sortDirection == SortDirection.DESC,
                    onClick = { draft = draft.copy(sortDirection = SortDirection.DESC) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                ) {
                    Text(stringResource(R.string.sort_desc))
                }
                SegmentedButton(
                    selected = draft.sortDirection == SortDirection.ASC,
                    onClick = { draft = draft.copy(sortDirection = SortDirection.ASC) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                ) {
                    Text(stringResource(R.string.sort_asc))
                }
            }

            HorizontalDivider()

            // 3. Status & Boolean Criteria
            Text(stringResource(R.string.quick_filters_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (mode != StashFilterMode.GROUPS && mode != StashFilterMode.SCENE_MARKERS) {
                    val favLabel = if (mode in setOf(StashFilterMode.PERFORMERS, StashFilterMode.STUDIOS, StashFilterMode.TAGS)) {
                        stringResource(R.string.filter_favorites_only)
                    } else {
                        stringResource(R.string.filter_performer_favorite)
                    }
                    FilterChip(
                        selected = draft.favoritesOnly,
                        onClick = { draft = draft.copy(favoritesOnly = !draft.favoritesOnly) },
                        label = { Text(favLabel) }
                    )
                }

                if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES, StashFilterMode.STUDIOS)) {
                    FilterChip(
                        selected = draft.organizedOnly == true,
                        onClick = {
                            draft = draft.copy(organizedOnly = if (draft.organizedOnly == true) null else true)
                        },
                        label = { Text(stringResource(R.string.filter_organized_true)) }
                    )
                    FilterChip(
                        selected = draft.organizedOnly == false,
                        onClick = {
                            draft = draft.copy(organizedOnly = if (draft.organizedOnly == false) null else false)
                        },
                        label = { Text(stringResource(R.string.filter_organized_false)) }
                    )
                }

                if (mode == StashFilterMode.SCENES) {
                    FilterChip(
                        selected = draft.hasMarkers == true,
                        onClick = { draft = draft.copy(hasMarkers = if (draft.hasMarkers == true) null else true) },
                        label = { Text(stringResource(R.string.filter_has_markers)) }
                    )
                }

                if (mode == StashFilterMode.GALLERIES) {
                    FilterChip(
                        selected = draft.hasChapters == true,
                        onClick = { draft = draft.copy(hasChapters = if (draft.hasChapters == true) null else true) },
                        label = { Text(stringResource(R.string.filter_has_chapters)) }
                    )
                }
            }

            if (mode == StashFilterMode.IMAGES && draft.galleryId == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.filter_standalone_images), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.filter_standalone_images_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = draft.standaloneImagesOnly,
                        onCheckedChange = { draft = draft.copy(standaloneImagesOnly = it) }
                    )
                }
            }

            // 4. Rating, O-Counter, Duration
            if (mode !in setOf(StashFilterMode.TAGS, StashFilterMode.SCENE_MARKERS)) {
                Text(stringResource(R.string.filter_rating_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        null to stringResource(R.string.orient_all),
                        20 to "★ 1+",
                        40 to "★ 2+",
                        60 to "★ 3+",
                        80 to "★ 4+",
                        90 to "★ 4.5+",
                        -1 to stringResource(R.string.state_unrated)
                    ).forEach { (valRating, label) ->
                        FilterChip(
                            selected = draft.minRating100 == valRating,
                            onClick = { draft = draft.copy(minRating100 = valRating) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.PERFORMERS)) {
                Text(stringResource(R.string.filter_o_counter_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        null to stringResource(R.string.orient_all),
                        1 to "≥ 1",
                        3 to "≥ 3",
                        5 to "≥ 5",
                        10 to "≥ 10"
                    ).forEach { (v, label) ->
                        FilterChip(
                            selected = draft.oCounterMin == v,
                            onClick = { draft = draft.copy(oCounterMin = v) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            if (mode == StashFilterMode.SCENES) {
                Text(stringResource(R.string.filter_duration_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val durPresets = listOf(
                        Triple(null, null, stringResource(R.string.orient_all)),
                        Triple(null, 300, stringResource(R.string.dur_under_5m)),
                        Triple(300, 1200, stringResource(R.string.dur_5_20m)),
                        Triple(1200, 3600, stringResource(R.string.dur_20_60m)),
                        Triple(3600, null, stringResource(R.string.dur_over_60m))
                    )
                    durPresets.forEach { (dMin, dMax, label) ->
                        FilterChip(
                            selected = draft.durationMinSec == dMin && draft.durationMaxSec == dMax,
                            onClick = { draft = draft.copy(durationMinSec = dMin, durationMaxSec = dMax) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // 5. Orientation & Resolution
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES)) {
                Text(stringResource(R.string.filter_orientation_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "PORTRAIT" to stringResource(R.string.orient_portrait),
                        "LANDSCAPE" to stringResource(R.string.orient_landscape),
                        "SQUARE" to stringResource(R.string.orient_square)
                    ).forEach { (value, label) ->
                        val checked = value in draft.orientations
                        FilterChip(
                            selected = checked,
                            onClick = {
                                val next = if (checked) draft.orientations - value else draft.orientations + value
                                draft = draft.copy(orientations = next)
                            },
                            label = { Text(label) }
                        )
                    }
                }
            }

            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES)) {
                Text(stringResource(R.string.filter_resolution_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        null to stringResource(R.string.res_any),
                        "STANDARD" to "720p+",
                        "STANDARD_HD" to "1080p+",
                        "FULL_HD" to "2K+",
                        "QUAD_HD" to "4K+"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = draft.minResolution == value,
                            onClick = { draft = draft.copy(minResolution = value, resolutionModifier = "GREATER_THAN") },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // 6. Multi-Select Performers / Studios / Tags Pickers
            if (draft.fixedPerformerId == null &&
                directory.performers.isNotEmpty() &&
                mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES, StashFilterMode.GROUPS, StashFilterMode.SCENE_MARKERS)
            ) {
                MultiLookupSelectorSection(
                    title = stringResource(R.string.filter_performers_title),
                    options = directory.performers,
                    selectedIds = draft.performerIds,
                    modifier = draft.performerModifier,
                    onUpdate = { ids, mod -> draft = draft.copy(performerIds = ids, performerModifier = mod) }
                )
            }

            if (draft.fixedStudioId == null &&
                directory.studios.isNotEmpty() &&
                mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES, StashFilterMode.PERFORMERS, StashFilterMode.GROUPS)
            ) {
                MultiLookupSelectorSection(
                    title = stringResource(R.string.filter_studios_title),
                    options = directory.studios,
                    selectedIds = draft.studioIds,
                    modifier = draft.studioModifier,
                    allowIncludesAll = false,
                    onUpdate = { ids, mod -> draft = draft.copy(studioIds = ids, studioModifier = mod) }
                )
            }

            if (draft.fixedTagId == null &&
                directory.tags.isNotEmpty() &&
                mode != StashFilterMode.TAGS
            ) {
                MultiLookupSelectorSection(
                    title = stringResource(R.string.filter_tags_title),
                    options = directory.tags,
                    selectedIds = draft.tagIds,
                    modifier = draft.tagModifier,
                    onUpdate = { ids, mod -> draft = draft.copy(tagIds = ids, tagModifier = mod) }
                )
            }

            // 7. Missing Metadata Inspector
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES, StashFilterMode.PERFORMERS)) {
                Text(stringResource(R.string.filter_missing_property_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val missingOpts = buildList {
                        add(null to stringResource(R.string.orient_all))
                        add("title" to stringResource(R.string.sort_title))
                        if (mode != StashFilterMode.PERFORMERS) {
                            add("studio" to stringResource(R.string.tab_studios))
                            add("performers" to stringResource(R.string.nav_performers))
                        }
                        add("tags" to stringResource(R.string.tab_tags))
                        if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES)) {
                            add("date" to stringResource(R.string.sort_date))
                        }
                    }
                    missingOpts.forEach { (field, label) ->
                        FilterChip(
                            selected = draft.missingField == field,
                            onClick = { draft = draft.copy(missingField = field) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    onApply(draft)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text(stringResource(R.string.save_filter_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = newPresetName,
                    onValueChange = { newPresetName = it },
                    label = { Text(stringResource(R.string.filter_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newPresetName.isNotBlank(),
                    onClick = {
                        val nameToSave = newPresetName.trim()
                        showSavePresetDialog = false
                        scope.launch {
                            runSuspendCatching {
                                repository.graphQl.saveFilterPreset(
                                    mode = mode,
                                    name = nameToSave,
                                    spec = draft,
                                    defaultSort = defaultSortField,
                                    directory = directory
                                )
                            }.onSuccess { created ->
                                savedFilters = savedFilters + created
                                draft = draft.copy(
                                    appliedSavedFilterId = created.id,
                                    appliedSavedFilterName = created.name
                                )
                                newPresetName = ""
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    presetPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { presetPendingDelete = null },
            title = { Text(stringResource(R.string.delete_preset_title)) },
            text = { Text(stringResource(R.string.delete_preset_confirm_fmt, target.name)) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        presetPendingDelete = null
                        scope.launch {
                            runSuspendCatching { repository.graphQl.destroySavedFilter(target.id) }
                                .onSuccess {
                                    val updated = savedFilters.filterNot { it.id == target.id }
                                    savedFilters = updated
                                    if (updated.isEmpty()) isEditingPresets = false
                                    if (draft.appliedSavedFilterId == target.id) {
                                        draft = draft.resetUserCriteria(defaultSortField, defaultSortDirection)
                                    }
                                }
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { presetPendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiLookupSelectorSection(
    title: String,
    options: List<FilterLookupItem>,
    selectedIds: List<String>,
    modifier: String,
    allowIncludesAll: Boolean = true,
    onUpdate: (List<String>, String) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(selectedIds.isNotEmpty()) }
    var filterText by rememberSaveable { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedIds.isEmpty()) title else "$title (${selectedIds.size})",
                    style = MaterialTheme.typography.titleSmall
                )
                OutlinedButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (expanded) {
                            stringResource(R.string.action_close)
                        } else {
                            stringResource(R.string.action_edit)
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val modChoices = buildList {
                        add("INCLUDES" to stringResource(R.string.modifier_includes_any))
                        if (allowIncludesAll) add("INCLUDES_ALL" to stringResource(R.string.modifier_includes_all))
                        add("EXCLUDES" to stringResource(R.string.modifier_excludes))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        modChoices.forEach { (mVal, mLabel) ->
                            FilterChip(
                                selected = modifier == mVal,
                                onClick = { onUpdate(selectedIds, mVal) },
                                label = { Text(mLabel) }
                            )
                        }
                    }

                    if (options.size > 10) {
                        OutlinedTextField(
                            value = filterText,
                            onValueChange = { filterText = it },
                            placeholder = { Text("${stringResource(R.string.action_search)}...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val filtered = remember(options, filterText, selectedIds) {
                        val q = filterText.trim()
                        val matching = if (q.isEmpty()) options else options.filter { it.name.contains(q, ignoreCase = true) }
                        (options.filter { it.id in selectedIds } + matching).distinctBy { it.id }.take(40)
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        filtered.forEach { item ->
                            val isSel = item.id in selectedIds
                            FilterChip(
                                selected = isSel,
                                onClick = {
                                    val next = if (isSel) selectedIds - item.id else selectedIds + item.id
                                    onUpdate(next, modifier)
                                },
                                label = { Text(item.name) }
                            )
                        }
                    }
                }
            }
        }
    }
}
