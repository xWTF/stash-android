package wtf.x.android.stash.ui.screens.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.AppLocaleManager
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.StashLogEntry
import wtf.x.android.stash.data.network.ServerDashboardData
import wtf.x.android.stash.data.repository.StashRepository
import wtf.x.android.stash.ui.components.ErrorRetryState
import wtf.x.android.stash.ui.components.LoadingBox
import javax.inject.Inject

@HiltViewModel
class ServerAdminViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    val repository: StashRepository
) : ViewModel() {
    private val _dashboard = MutableStateFlow<ServerDashboardData?>(null)
    val dashboard: StateFlow<ServerDashboardData?> = _dashboard.asStateFlow()

    private val _logs = MutableStateFlow<List<StashLogEntry>>(emptyList())
    val logs: StateFlow<List<StashLogEntry>> = _logs.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _error.value = null
            runSuspendCatching { repository.graphQl.fetchDashboard() }
                .onSuccess { _dashboard.value = it }
                .onFailure { _error.value = it.message ?: "Error" }
            runSuspendCatching { repository.graphQl.fetchLogs() }
                .onSuccess { _logs.value = it.take(40) }
        }
    }

    fun runTask(@StringRes nameRes: Int, block: suspend () -> String, onFeedback: (String) -> Unit) {
        viewModelScope.launch {
            runSuspendCatching { block() }
                .onSuccess { jobId ->
                    val taskName = AppLocaleManager.getString(appContext, nameRes)
                    onFeedback(AppLocaleManager.getString(appContext, R.string.task_started_fmt, taskName, jobId))
                    refresh()
                }
                .onFailure { e ->
                    onFeedback("${e.message}")
                }
        }
    }

    fun cancelJob(jobId: String) {
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.stopJob(jobId) }
            refresh()
        }
    }

    fun cancelAllJobs() {
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.stopAllJobs() }
            refresh()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerAdminScreen(
    onBack: () -> Unit,
    viewModel: ServerAdminViewModel = hiltViewModel()
) {
    val dashboard by viewModel.dashboard.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val activeServer by viewModel.repository.settingsStore.activeServerFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    val hasRunningJobs = dashboard?.jobs?.any { it.status in listOf("READY", "RUNNING", "STOPPING") } == true
    LaunchedEffect(hasRunningJobs) {
        while (hasRunningJobs) {
            delay(1800L)
            viewModel.refresh()
        }
    }

    val consoleTitle = stringResource(R.string.server_console_btn)
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(activeServer?.name?.let { "$consoleTitle ($it)" } ?: consoleTitle)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = stringResource(R.string.action_refresh))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        when {
            error != null && dashboard == null -> ErrorRetryState(
                message = error ?: "",
                onRetry = viewModel::refresh,
                modifier = Modifier.padding(innerPadding)
            )
            dashboard == null -> LoadingBox(Modifier.padding(innerPadding))
            else -> {
                val data = dashboard!!
                val stats = data.stats
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        bottom = innerPadding.calculateBottomPadding() + 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Server Version & System Status
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Stash ${data.version.version ?: data.version.hash}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${data.systemStatus.os ?: "-"}  ${data.systemStatus.status}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (data.generalConfig.stashes.isNotEmpty()) {
                                    Text(
                                        text = data.generalConfig.stashes.joinToString { it.path },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }

                    // Stats Grid
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(stringResource(R.string.server_stats_title), style = MaterialTheme.typography.titleMedium)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    StatTile(stringResource(R.string.nav_scenes), "${stats.sceneCount}", Formatters.formatBytes(stats.scenesSize))
                                    StatTile(stringResource(R.string.nav_images), "${stats.imageCount}", Formatters.formatBytes(stats.imagesSize))
                                    StatTile(stringResource(R.string.nav_galleries), "${stats.galleryCount}", null)
                                    StatTile(stringResource(R.string.nav_performers), "${stats.performerCount}", null)
                                    StatTile(stringResource(R.string.tab_studios), "${stats.studioCount}", null)
                                    StatTile(stringResource(R.string.tab_tags), "${stats.tagCount}", null)
                                    StatTile(stringResource(R.string.tab_groups), "${stats.groupCount}", null)
                                    StatTile(
                                        stringResource(R.string.filter_play_count_title),
                                        "${stats.totalPlayCount}",
                                        "${stringResource(R.string.o_counter_label)} ${stats.totalOCount}"
                                    )
                                }
                            }
                        }
                    }

                    // Server Maintenance Tasks
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(stringResource(R.string.server_tasks_title), style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            viewModel.runTask(R.string.task_scan, { viewModel.repository.graphQl.triggerMetadataScan() }) {
                                                scope.launch { snackbarHostState.showSnackbar(it) }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_scanner), contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.task_scan))
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.runTask(R.string.task_generate, { viewModel.repository.graphQl.triggerMetadataGenerate() }) {
                                                scope.launch { snackbarHostState.showSnackbar(it) }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_video_settings), contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.task_generate))
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.runTask(R.string.task_auto_tag, { viewModel.repository.graphQl.triggerAutoTag() }) {
                                                scope.launch { snackbarHostState.showSnackbar(it) }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_auto_awesome), contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.task_auto_tag), maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.runTask(R.string.task_verify_paths, { viewModel.repository.graphQl.triggerVerifyPaths() }) {
                                                scope.launch { snackbarHostState.showSnackbar(it) }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_find_in_page), contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.task_verify_paths), maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.runTask(R.string.task_optimise_db, { viewModel.repository.graphQl.triggerOptimiseDatabase() }) {
                                                scope.launch { snackbarHostState.showSnackbar(it) }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_build), contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.task_optimise_db), maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    // Active & Recent Job Queue
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${stringResource(R.string.job_queue_title)} (${data.jobs.size})", style = MaterialTheme.typography.titleMedium)
                                    if (hasRunningJobs) {
                                        OutlinedButton(onClick = viewModel::cancelAllJobs) {
                                            Text(stringResource(R.string.stop_all_jobs_btn))
                                        }
                                    }
                                }
                                if (data.jobs.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.no_running_jobs),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    data.jobs.forEach { job ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${job.description} (${job.status})",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    if (job.status in listOf("READY", "RUNNING")) {
                                                        IconButton(onClick = { viewModel.cancelJob(job.id) }) {
                                                            Icon(painter = painterResource(R.drawable.ic_cancel), contentDescription = stringResource(R.string.action_cancel))
                                                        }
                                                    }
                                                }
                                                job.progress?.takeIf { it >= 0.0 }?.let { p ->
                                                    val normalized = if (p > 1.0) (p / 100.0).toFloat() else p.toFloat()
                                                    Spacer(Modifier.height(6.dp))
                                                    LinearProgressIndicator(
                                                        progress = { normalized.coerceIn(0f, 1f) },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Server Recent Logs
                    if (logs.isNotEmpty()) {
                        item {
                            Text(stringResource(R.string.recent_logs_title), style = MaterialTheme.typography.titleMedium)
                        }
                        items(logs.take(25)) { entry ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "[${entry.level}] ${entry.message}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, sub: String?) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.width(102.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
            if (!sub.isNullOrBlank()) {
                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
