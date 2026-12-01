package wtf.x.android.stash.ui.screens.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import wtf.x.android.stash.data.local.SettingsDataStore
import wtf.x.android.stash.data.model.AuthMode
import wtf.x.android.stash.data.model.ConnectionTestResult
import wtf.x.android.stash.data.model.CustomHeader
import wtf.x.android.stash.data.model.ServerProfile
import wtf.x.android.stash.data.repository.StashRepository
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ServerSetupViewModel @Inject constructor(
    private val repository: StashRepository,
    val settingsStore: SettingsDataStore
) : ViewModel() {

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    private val _testResult = MutableStateFlow<ConnectionTestResult?>(null)
    val testResult: StateFlow<ConnectionTestResult?> = _testResult.asStateFlow()

    fun getExistingProfile(serverId: String?): ServerProfile? {
        if (serverId == null) return null
        return settingsStore.serversFlow.value.find { it.id == serverId }
    }

    fun testConnection(profile: ServerProfile) {
        viewModelScope.launch {
            _testing.value = true
            _testResult.value = null
            _testResult.value = repository.graphQl.testConnection(profile)
            _testing.value = false
        }
    }

    fun saveServer(profile: ServerProfile, onSaved: () -> Unit) {
        viewModelScope.launch {
            val tested = _testResult.value
            val enriched = if (tested?.success == true && tested.stashVersion != null) {
                profile.copy(lastConnectedVersion = tested.stashVersion)
            } else profile
            settingsStore.upsertServer(enriched, setActive = true)
            repository.triggerGlobalRefresh()
            onSaved()
        }
    }

    fun deleteServer(serverId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            settingsStore.deleteServer(serverId)
            repository.triggerGlobalRefresh()
            onDeleted()
        }
    }
}

@Composable
fun ServerSetupScreen(
    serverId: String?,
    isInitialOnboarding: Boolean,
    onBack: (() -> Unit)?,
    onCompleted: () -> Unit,
    viewModel: ServerSetupViewModel = hiltViewModel()
) {
    val existing = remember(serverId) { viewModel.getExistingProfile(serverId) }
    val servers by viewModel.settingsStore.serversFlow.collectAsStateWithLifecycle()
    val isTesting by viewModel.testing.collectAsStateWithLifecycle()
    val testResult by viewModel.testResult.collectAsStateWithLifecycle()

    var profileId by remember(existing) { mutableStateOf(existing?.id ?: UUID.randomUUID().toString()) }
    var name by remember(existing) { mutableStateOf(existing?.name ?: "Stash") }
    var baseUrl by remember(existing) { mutableStateOf(existing?.baseUrl ?: "http://") }
    var authMode by remember(existing) { mutableStateOf(existing?.authMode ?: AuthMode.CREDENTIALS) }
    var username by remember(existing) { mutableStateOf(existing?.username ?: "") }
    var password by remember(existing) { mutableStateOf(existing?.password ?: "") }
    var apiKey by remember(existing) { mutableStateOf(existing?.apiKey ?: "") }
    var trustSelfSigned by remember(existing) { mutableStateOf(existing?.trustSelfSignedCerts ?: false) }
    var showPassword by remember { mutableStateOf(false) }
    var showAdvanced by remember(existing) {
        mutableStateOf(existing?.customHeaders?.isNotEmpty() == true || existing?.trustSelfSignedCerts == true)
    }
    val customHeaders = remember(existing) {
        mutableStateListOf<CustomHeader>().apply {
            addAll(existing?.customHeaders.orEmpty())
        }
    }

    LaunchedEffect(existing) {
        existing?.let {
            profileId = it.id
            name = it.name
            baseUrl = it.baseUrl
            authMode = it.authMode
            username = it.username
            password = it.password
            apiKey = it.apiKey
            trustSelfSigned = it.trustSelfSignedCerts
        }
    }

    fun buildDraft(): ServerProfile = ServerProfile(
        id = profileId,
        name = name.trim().ifEmpty { "Stash" },
        baseUrl = baseUrl.trim().trimEnd('/'),
        authMode = authMode,
        username = username.trim(),
        password = password,
        apiKey = apiKey.trim(),
        customHeaders = customHeaders.filter { it.name.isNotBlank() },
        trustSelfSignedCerts = trustSelfSigned
    )

    val canSubmit = baseUrl.trim().startsWith("http://") || baseUrl.trim().startsWith("https://")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            isInitialOnboarding -> stringResource(R.string.connect_server_title)
                            existing != null -> stringResource(R.string.edit_server_title)
                            else -> stringResource(R.string.add_server_title)
                        }
                    )
                },
                navigationIcon = {
                    if (onBack != null && !isInitialOnboarding) {
                        IconButton(onClick = onBack) {
                            Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                        }
                    }
                },
                actions = {
                    if (existing != null && servers.size > 1) {
                        IconButton(onClick = { viewModel.deleteServer(existing.id, onCompleted) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete_outline),
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.server_name_label)) },
                placeholder = { Text(stringResource(R.string.server_name_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text(stringResource(R.string.server_url_label)) },
                placeholder = { Text("http://192.168.1.10:9999") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next
                ),
                supportingText = { Text(stringResource(R.string.server_url_supporting)) },
                modifier = Modifier.fillMaxWidth()
            )

            Text(stringResource(R.string.auth_method_title), style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = authMode == AuthMode.CREDENTIALS,
                    onClick = { authMode = AuthMode.CREDENTIALS },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                    icon = { Icon(painter = painterResource(R.drawable.ic_person), contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text(stringResource(R.string.auth_credentials))
                }
                SegmentedButton(
                    selected = authMode == AuthMode.API_KEY,
                    onClick = { authMode = AuthMode.API_KEY },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                    icon = { Icon(painter = painterResource(R.drawable.ic_key), contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text(stringResource(R.string.auth_api_key))
                }
                SegmentedButton(
                    selected = authMode == AuthMode.NONE,
                    onClick = { authMode = AuthMode.NONE },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    icon = { Icon(painter = painterResource(R.drawable.ic_lock_open), contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text(stringResource(R.string.auth_none))
                }
            }

            AnimatedVisibility(visible = authMode == AuthMode.CREDENTIALS) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(stringResource(R.string.username_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.password_label)) },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    painter = painterResource(if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                                    contentDescription = null
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            AnimatedVisibility(visible = authMode == AuthMode.API_KEY) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.api_key_label)) },
                    placeholder = { Text(stringResource(R.string.api_key_hint)) },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                painter = painterResource(if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                                contentDescription = null
                            )
                        }
                    },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            TextButton(
                onClick = { showAdvanced = !showAdvanced },
                modifier = Modifier.align(Alignment.Start)
            ) {
                Text(
                    if (showAdvanced) {
                        stringResource(R.string.hide_advanced_network)
                    } else {
                        stringResource(R.string.show_advanced_network)
                    }
                )
            }

            AnimatedVisibility(visible = showAdvanced) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.trust_self_signed_title), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    stringResource(R.string.trust_self_signed_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = trustSelfSigned, onCheckedChange = { trustSelfSigned = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.custom_headers_title), style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { customHeaders.add(CustomHeader("", "")) }) {
                                Icon(painter = painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_add_header))
                            }
                        }

                        customHeaders.forEachIndexed { idx, h ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = h.name,
                                    onValueChange = { customHeaders[idx] = h.copy(name = it) },
                                    label = { Text(stringResource(R.string.header_name_label)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = h.value,
                                    onValueChange = { customHeaders[idx] = h.copy(value = it) },
                                    label = { Text(stringResource(R.string.header_value_label)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { customHeaders.removeAt(idx) }) {
                                    Icon(painter = painterResource(R.drawable.ic_delete_outline), contentDescription = stringResource(R.string.action_delete))
                                }
                            }
                        }
                    }
                }
            }

            // Connection Test Result Banner
            testResult?.let { res ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (res.success) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(if (res.success) R.drawable.ic_check_circle else R.drawable.ic_error_outline),
                            contentDescription = null,
                            tint = if (res.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            if (res.success) {
                                Text(
                                    text = "${stringResource(R.string.connection_ok_prefix)}  ${res.latencyMs} ms  Stash ${res.stashVersion ?: ""}".trim(),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${stringResource(R.string.nav_scenes)} ${res.sceneCount ?: 0}  " +
                                        "${stringResource(R.string.nav_images)} ${res.imageCount ?: 0}  " +
                                        "${stringResource(R.string.nav_galleries)} ${res.galleryCount ?: 0}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                Text(stringResource(R.string.connection_failed_title), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = res.errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.testConnection(buildDraft()) },
                    enabled = canSubmit && !isTesting,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(painter = painterResource(R.drawable.ic_speed), contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_test_connection))
                }

                Button(
                    onClick = { viewModel.saveServer(buildDraft(), onCompleted) },
                    enabled = canSubmit && !isTesting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (isInitialOnboarding) {
                            stringResource(R.string.action_save_and_enter)
                        } else {
                            stringResource(R.string.action_save_and_enable)
                        }
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
