package wtf.x.android.stash.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import wtf.x.android.stash.BuildConfig
import wtf.x.android.stash.R
import wtf.x.android.stash.core.media.ProgressiveImageLoader
import wtf.x.android.stash.core.util.AppLocaleManager
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.core.util.labelRes
import wtf.x.android.stash.data.model.AppLanguage
import wtf.x.android.stash.data.model.AppSettings
import wtf.x.android.stash.data.model.AuthMode
import wtf.x.android.stash.data.model.ImageFitMode
import wtf.x.android.stash.data.model.ImageGridLayout
import wtf.x.android.stash.data.model.ImageReadingMode
import wtf.x.android.stash.data.model.MainCategory
import wtf.x.android.stash.data.model.PreferredStreamQuality
import wtf.x.android.stash.data.model.RatingDisplayMode
import wtf.x.android.stash.data.model.ServerProfile
import wtf.x.android.stash.data.model.ThemeMode
import wtf.x.android.stash.data.repository.StashRepository
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    val repository: StashRepository,
    private val progressiveLoader: ProgressiveImageLoader
) : ViewModel() {

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            repository.settingsStore.updateSettings(transform)
        }
    }

    fun switchServer(profile: ServerProfile) {
        viewModelScope.launch {
            repository.settingsStore.setActiveServer(profile.id)
            repository.triggerGlobalRefresh()
        }
    }

    fun toggleCategoryVisibility(category: MainCategory, onBlocked: () -> Unit) {
        viewModelScope.launch {
            val current = repository.settingsStore.settingsFlow.value
            val isHidden = category in current.hiddenCategories
            if (!isHidden && current.visibleCategories.size <= 1) {
                onBlocked()
                return@launch
            }
            val updatedHidden = if (isHidden) {
                current.hiddenCategories - category
            } else {
                current.hiddenCategories + category
            }
            repository.settingsStore.updateSettings { it.copy(hiddenCategories = updatedHidden) }
        }
    }

    fun moveCategory(category: MainCategory, direction: Int) {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { current ->
                val list = (current.categoryOrder + MainCategory.defaultOrder).distinct().toMutableList()
                val idx = list.indexOf(category)
                val target = (idx + direction).coerceIn(0, list.lastIndex)
                if (idx >= 0 && idx != target) {
                    val item = list.removeAt(idx)
                    list.add(target, item)
                }
                current.copy(categoryOrder = list)
            }
        }
    }

    suspend fun computeImageCacheBytes(): Long = withContext(Dispatchers.IO) {
        val loader = SingletonImageLoader.get(appContext)
        val diskBytes = loader.diskCache?.size ?: 0L
        val memBytes = loader.memoryCache?.size ?: 0L
        diskBytes + memBytes + progressiveLoader.diskCacheBytes()
    }

    fun clearImageCache(onCleared: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val loader = SingletonImageLoader.get(appContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
            progressiveLoader.clearDiskCache()
            withContext(Dispatchers.Main) { onCleared() }
        }
    }

    fun clearSearchHistory(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.settingsStore.clearSearchHistory()
            onDone()
        }
    }

    fun exportConfigToClipboard(includeServers: Boolean, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val payload = repository.settingsStore.exportBackupJson(includeServers)
            val cm = appContext.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("StashConfig", payload))
            onDone(AppLocaleManager.getString(appContext, R.string.config_exported_toast))
        }
    }

    fun importConfigFromClipboard(onDone: (String) -> Unit) {
        viewModelScope.launch {
            val cm = appContext.getSystemService(ClipboardManager::class.java)
            val raw = cm?.primaryClip?.getItemAt(0)?.coerceToText(appContext)?.toString()
            if (raw.isNullOrBlank()) {
                onDone(AppLocaleManager.getString(appContext, R.string.clipboard_empty_toast))
                return@launch
            }
            val ok = repository.settingsStore.importBackupJson(raw)
            if (ok) {
                AppLocaleManager.applyLanguage(appContext, repository.settingsStore.settingsFlow.value.language)
                repository.triggerGlobalRefresh()
                onDone(AppLocaleManager.getString(appContext, R.string.config_imported_toast))
            } else {
                onDone(AppLocaleManager.getString(appContext, R.string.config_invalid_toast))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAddServer: () -> Unit,
    onEditServer: (String) -> Unit,
    onOpenServerAdmin: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.repository.settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val servers by viewModel.repository.settingsStore.serversFlow.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    val activeLanguage = AppLocaleManager.currentLanguage(context)

    LaunchedEffect(Unit) {
        cacheBytes = viewModel.computeImageCacheBytes()
    }

    val orderedCategories = remember(settings.categoryOrder) {
        (settings.categoryOrder + MainCategory.defaultOrder).distinct()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. Servers & Server Console
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_servers_section)) {
                    servers.forEach { profile ->
                        val isActive = profile.id == activeServer?.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.switchServer(profile)
                                    val msg = resources.getString(R.string.switched_server_fmt, profile.name)
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(if (isActive) R.drawable.ic_check_circle else R.drawable.ic_dns),
                                    contentDescription = null,
                                    tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(profile.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val modeText = when (profile.authMode) {
                                        AuthMode.CREDENTIALS -> "${stringResource(R.string.username_label)}: ${profile.username}"
                                        AuthMode.API_KEY -> stringResource(R.string.auth_api_key)
                                        AuthMode.NONE -> stringResource(R.string.auth_none)
                                    }
                                    Text(
                                        text = "${profile.normalizedBaseUrl}  $modeText",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onEditServer(profile.id) }) {
                                    Icon(painter = painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.action_edit))
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onAddServer,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_add_server))
                        }
                        Button(
                            onClick = onOpenServerAdmin,
                            enabled = activeServer != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_storage), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.server_console_btn))
                        }
                    }
                }
            }

            // 2. Appearance & Language
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_appearance_section)) {
                    Text(stringResource(R.string.language_title), style = MaterialTheme.typography.titleSmall)
                    val langOptions = listOf(
                        AppLanguage.SYSTEM to stringResource(R.string.lang_system),
                        AppLanguage.ZH to stringResource(R.string.lang_zh),
                        AppLanguage.EN to stringResource(R.string.lang_en)
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        langOptions.forEachIndexed { index, (lang, label) ->
                            SegmentedButton(
                                selected = activeLanguage == lang,
                                onClick = {
                                    viewModel.update { it.copy(language = lang) }
                                    AppLocaleManager.applyLanguage(context, lang)
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = langOptions.size)
                            ) {
                                Text(label)
                            }
                        }
                    }

                    Text(stringResource(R.string.theme_mode_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                            ThemeMode.LIGHT to stringResource(R.string.theme_light),
                            ThemeMode.DARK to stringResource(R.string.theme_dark)
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.update { it.copy(themeMode = mode) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = stringResource(R.string.dynamic_color_title),
                        subtitle = stringResource(R.string.dynamic_color_desc),
                        checked = settings.dynamicColor,
                        onCheckedChange = { v -> viewModel.update { it.copy(dynamicColor = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.pure_black_dark_title),
                        subtitle = stringResource(R.string.pure_black_dark_desc),
                        checked = settings.pureBlackDark,
                        onCheckedChange = { v -> viewModel.update { it.copy(pureBlackDark = v) } }
                    )

                    Text(stringResource(R.string.rating_format_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.ratingDisplayMode == RatingDisplayMode.STARS_5,
                            onClick = { viewModel.update { it.copy(ratingDisplayMode = RatingDisplayMode.STARS_5) } },
                            label = { Text(stringResource(R.string.rating_stars_5)) }
                        )
                        FilterChip(
                            selected = settings.ratingDisplayMode == RatingDisplayMode.SCORE_100,
                            onClick = { viewModel.update { it.copy(ratingDisplayMode = RatingDisplayMode.SCORE_100) } },
                            label = { Text(stringResource(R.string.rating_score_100)) }
                        )
                    }

                    SettingsSwitchRow(
                        title = stringResource(R.string.card_badges_title),
                        subtitle = stringResource(R.string.card_badges_desc),
                        checked = settings.showCardMetadataBadges,
                        onCheckedChange = { v -> viewModel.update { it.copy(showCardMetadataBadges = v) } }
                    )

                    Text(stringResource(R.string.page_size_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(20, 30, 50).forEach { sz ->
                            FilterChip(
                                selected = settings.pageSize == sz,
                                onClick = { viewModel.update { it.copy(pageSize = sz) } },
                                label = { Text(stringResource(R.string.per_page_fmt, sz)) }
                            )
                        }
                    }
                }
            }

            // 3. Navigation Tabs
            item {
                SettingsGroupCard(
                    title = stringResource(R.string.settings_categories_section),
                    subtitle = stringResource(R.string.settings_categories_desc)
                ) {
                    orderedCategories.forEachIndexed { idx, cat ->
                        val visible = cat !in settings.hiddenCategories
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${stringResource(cat.labelRes())}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.moveCategory(cat, -1) },
                                enabled = idx > 0
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_arrow_upward), contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { viewModel.moveCategory(cat, 1) },
                                enabled = idx < orderedCategories.lastIndex
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_arrow_downward), contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Switch(
                                checked = visible,
                                onCheckedChange = {
                                    viewModel.toggleCategoryVisibility(cat) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                resources.getString(R.string.keep_at_least_one_category)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }

                    HorizontalDivider()
                    Text(stringResource(R.string.startup_category_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        settings.visibleCategories.forEach { cat ->
                            FilterChip(
                                selected = settings.defaultCategory == cat,
                                onClick = { viewModel.update { it.copy(defaultCategory = cat) } },
                                label = { Text(stringResource(cat.labelRes())) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = stringResource(R.string.always_show_nav_labels_title),
                        subtitle = stringResource(R.string.always_show_nav_labels_desc),
                        checked = settings.alwaysShowNavLabels,
                        onCheckedChange = { v -> viewModel.update { it.copy(alwaysShowNavLabels = v) } }
                    )
                }
            }

            // 4. Image Viewer
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_viewer_section)) {
                    Text(stringResource(R.string.preload_ahead_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 1, 2, 3, 5).forEach { count ->
                            val label = if (count == 0) {
                                stringResource(R.string.preload_off)
                            } else {
                                stringResource(R.string.preload_count_fmt, count)
                            }
                            FilterChip(
                                selected = settings.preloadAheadCount == count,
                                onClick = { viewModel.update { it.copy(preloadAheadCount = count) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = stringResource(R.string.preload_wifi_only_title),
                        subtitle = stringResource(R.string.preload_wifi_only_desc),
                        checked = settings.preloadOnlyOnWifi,
                        onCheckedChange = { v -> viewModel.update { it.copy(preloadOnlyOnWifi = v) } }
                    )

                    Text(stringResource(R.string.default_reading_mode_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ImageReadingMode.LEFT_TO_RIGHT to stringResource(R.string.reading_mode_ltr),
                            ImageReadingMode.RIGHT_TO_LEFT to stringResource(R.string.reading_mode_rtl),
                            ImageReadingMode.VERTICAL_CONTINUOUS to stringResource(R.string.reading_mode_webtoon)
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.imageReadingMode == mode,
                                onClick = { viewModel.update { it.copy(imageReadingMode = mode) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text(stringResource(R.string.default_fit_mode_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ImageFitMode.FIT_SCREEN to stringResource(R.string.fit_screen),
                            ImageFitMode.FIT_WIDTH to stringResource(R.string.fit_width),
                            ImageFitMode.CROP_FILL to stringResource(R.string.fit_crop)
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.imageFitMode == mode,
                                onClick = { viewModel.update { it.copy(imageFitMode = mode) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text(stringResource(R.string.grid_layout_and_cols_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.imageGridLayout == ImageGridLayout.MASONRY,
                            onClick = { viewModel.update { it.copy(imageGridLayout = ImageGridLayout.MASONRY) } },
                            label = { Text(stringResource(R.string.layout_masonry)) }
                        )
                        FilterChip(
                            selected = settings.imageGridLayout == ImageGridLayout.UNIFORM_GRID,
                            onClick = { viewModel.update { it.copy(imageGridLayout = ImageGridLayout.UNIFORM_GRID) } },
                            label = { Text(stringResource(R.string.layout_uniform_grid)) }
                        )
                        listOf(2, 3, 4).forEach { col ->
                            FilterChip(
                                selected = settings.imageGridColumns == col,
                                onClick = { viewModel.update { it.copy(imageGridColumns = col) } },
                                label = { Text(pluralStringResource(R.plurals.columns_fmt, col, col)) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = stringResource(R.string.edge_tap_turn_title),
                        subtitle = stringResource(R.string.edge_tap_turn_desc),
                        checked = settings.tapZonesPageTurn,
                        onCheckedChange = { v -> viewModel.update { it.copy(tapZonesPageTurn = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.volume_key_turn_title),
                        subtitle = stringResource(R.string.volume_key_turn_desc),
                        checked = settings.volumeKeysPageTurn,
                        onCheckedChange = { v -> viewModel.update { it.copy(volumeKeysPageTurn = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.show_filmstrip_title),
                        subtitle = stringResource(R.string.show_filmstrip_desc),
                        checked = settings.showFilmstripInViewer,
                        onCheckedChange = { v -> viewModel.update { it.copy(showFilmstripInViewer = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.ultra_hdr_title),
                        subtitle = stringResource(R.string.ultra_hdr_desc),
                        checked = settings.enableHdrImages,
                        onCheckedChange = { v -> viewModel.update { it.copy(enableHdrImages = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.keep_screen_on_title),
                        subtitle = stringResource(R.string.keep_screen_on_desc),
                        checked = settings.keepScreenOnWhileReading,
                        onCheckedChange = { v -> viewModel.update { it.copy(keepScreenOnWhileReading = v) } }
                    )

                    Text(stringResource(R.string.slideshow_interval_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 4, 6, 10).forEach { sec ->
                            FilterChip(
                                selected = settings.slideshowIntervalSeconds == sec,
                                onClick = { viewModel.update { it.copy(slideshowIntervalSeconds = sec) } },
                                label = { Text(stringResource(R.string.seconds_fmt, sec)) }
                            )
                        }
                    }
                }
            }

            // 5. Video Playback
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_video_section)) {
                    Text(stringResource(R.string.preferred_quality_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            PreferredStreamQuality.DIRECT to stringResource(R.string.quality_direct),
                            PreferredStreamQuality.HLS_AUTO to stringResource(R.string.quality_adaptive),
                            PreferredStreamQuality.FULL_HD_1080P to "1080p",
                            PreferredStreamQuality.HD_720P to "720p",
                            PreferredStreamQuality.SD_480P to "480p"
                        ).forEach { (q, label) ->
                            FilterChip(
                                selected = settings.preferredStreamQuality == q,
                                onClick = { viewModel.update { it.copy(preferredStreamQuality = q) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = stringResource(R.string.auto_play_title),
                        subtitle = stringResource(R.string.auto_play_desc),
                        checked = settings.autoPlayVideo,
                        onCheckedChange = { v -> viewModel.update { it.copy(autoPlayVideo = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.auto_resume_title),
                        subtitle = stringResource(R.string.auto_resume_desc),
                        checked = settings.autoResumeScene,
                        onCheckedChange = { v -> viewModel.update { it.copy(autoResumeScene = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.sync_activity_title),
                        subtitle = stringResource(R.string.sync_activity_desc),
                        checked = settings.syncPlaybackToServer,
                        onCheckedChange = { v -> viewModel.update { it.copy(syncPlaybackToServer = v) } }
                    )

                    Text(stringResource(R.string.double_tap_seek_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30).forEach { sec ->
                            FilterChip(
                                selected = settings.doubleTapSeekSeconds == sec,
                                onClick = { viewModel.update { it.copy(doubleTapSeekSeconds = sec) } },
                                label = { Text(stringResource(R.string.seconds_fmt, sec)) }
                            )
                        }
                    }

                    Text(stringResource(R.string.loop_short_video_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 15, 30, 60).forEach { sec ->
                            val label = if (sec == 0) {
                                stringResource(R.string.loop_off)
                            } else {
                                "≤ ${stringResource(R.string.seconds_fmt, sec)}"
                            }
                            FilterChip(
                                selected = settings.loopShortVideosSeconds == sec,
                                onClick = { viewModel.update { it.copy(loopShortVideosSeconds = sec) } },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // 6. Privacy & Security
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_privacy_section)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.biometric_lock_title),
                        subtitle = stringResource(R.string.biometric_lock_desc),
                        checked = settings.biometricLockEnabled,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable) {
                                val bm = BiometricManager.from(context)
                                val canAuth = bm.canAuthenticate(
                                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                )
                                if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                                    viewModel.update { it.copy(biometricLockEnabled = true) }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(resources.getString(R.string.biometric_unavailable))
                                    }
                                }
                            } else {
                                viewModel.update { it.copy(biometricLockEnabled = false) }
                            }
                        }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.secure_screen_title),
                        subtitle = stringResource(R.string.secure_screen_desc),
                        checked = settings.secureScreenFlag,
                        onCheckedChange = { v -> viewModel.update { it.copy(secureScreenFlag = v) } }
                    )

                    SettingsSwitchRow(
                        title = stringResource(R.string.sfw_blur_title),
                        subtitle = stringResource(R.string.sfw_blur_desc),
                        checked = settings.sfwBlurMode,
                        onCheckedChange = { v -> viewModel.update { it.copy(sfwBlurMode = v) } }
                    )

                    OutlinedButton(
                        onClick = {
                            viewModel.clearSearchHistory {
                                scope.launch {
                                    snackbarHostState.showSnackbar(resources.getString(R.string.search_history_cleared))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.clear_search_history_btn))
                    }
                }
            }

            // 7. Storage & Backup
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_storage_section)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.image_cache_usage_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${Formatters.formatBytes(cacheBytes)} / ${settings.diskCacheSizeMb} MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                viewModel.clearImageCache {
                                    cacheBytes = 0L
                                    scope.launch {
                                        snackbarHostState.showSnackbar(resources.getString(R.string.image_cache_cleared))
                                    }
                                }
                            }
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_cleaning_services), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.clear_cache_btn))
                        }
                    }

                    Text(stringResource(R.string.disk_cache_limit_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(256, 512, 1024, 2048).forEach { mb ->
                            val label = if (mb >= 1024) "${mb / 1024} GB" else "$mb MB"
                            FilterChip(
                                selected = settings.diskCacheSizeMb == mb,
                                onClick = { viewModel.update { it.copy(diskCacheSizeMb = mb) } },
                                label = { Text(label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.exportConfigToClipboard(includeServers = true) { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_content_copy), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.export_config_btn))
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.importConfigFromClipboard { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_content_paste), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.import_config_btn))
                        }
                    }
                }
            }

            // 8. About
            item {
                val repoUrl = "https://github.com/xWTF/stash-android"
                SettingsGroupCard(title = stringResource(R.string.settings_about_section)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.about_version_label), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching { uriHandler.openUri(repoUrl) }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.about_repo_label), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "github.com/xWTF/stash-android",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.ic_open_in_new),
                                contentDescription = stringResource(R.string.about_repo_label),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
