package wtf.x.android.stash.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import wtf.x.android.stash.data.model.AppSettings
import wtf.x.android.stash.data.model.ServerProfile
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "stash_prefs")

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val SERVERS_JSON = stringPreferencesKey("servers_json")
        val ACTIVE_SERVER_ID = stringPreferencesKey("active_server_id")
        val APP_SETTINGS_JSON = stringPreferencesKey("app_settings_json")
        val SESSION_COOKIES_JSON = stringPreferencesKey("session_cookies_json")
        val SEARCH_HISTORY_JSON = stringPreferencesKey("search_history_json")
    }

    // Hot in-memory session cookie map (serverId -> session cookie value) for zero-latency OkHttp access
    private val sessionCookiesCache = ConcurrentHashMap<String, String>()
    private val cookieFlushSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        scope.launch {
            context.dataStore.data.map { prefs ->
                prefs[Keys.SESSION_COOKIES_JSON]?.let { raw ->
                    runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
                }.orEmpty()
            }.first().let { saved ->
                sessionCookiesCache.putAll(saved)
            }
        }
        // Debounce sliding session cookie persistence so fast image scrolling causes zero disk I/O contention!
        scope.launch {
            cookieFlushSignal.debounce(8_000L).collect {
                val snapshot = sessionCookiesCache.toMap()
                context.dataStore.edit { prefs ->
                    prefs[Keys.SESSION_COOKIES_JSON] = json.encodeToString(snapshot)
                }
            }
        }
    }

    val serversFlow: StateFlow<List<ServerProfile>> = context.dataStore.data
        .map { prefs ->
            prefs[Keys.SERVERS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<List<ServerProfile>>(raw) }.getOrNull()
            }.orEmpty()
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val activeServerIdFlow: StateFlow<String?> = context.dataStore.data
        .map { prefs -> prefs[Keys.ACTIVE_SERVER_ID] }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val activeServerFlow: StateFlow<ServerProfile?> = combine(
        serversFlow,
        activeServerIdFlow
    ) { servers, activeId ->
        servers.find { it.id == activeId } ?: servers.firstOrNull()
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val settingsFlow: StateFlow<AppSettings> = context.dataStore.data
        .map { prefs ->
            prefs[Keys.APP_SETTINGS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<AppSettings>(raw) }.getOrNull()
            } ?: AppSettings()
        }
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    val searchHistoryFlow: Flow<List<String>> = context.dataStore.data
        .map { prefs ->
            prefs[Keys.SEARCH_HISTORY_JSON]?.let { raw ->
                runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull()
            }.orEmpty()
        }

    fun getActiveServerSnapshot(): ServerProfile? = activeServerFlow.value

    fun getSessionCookie(serverId: String): String? = sessionCookiesCache[serverId]

    fun updateSessionCookie(serverId: String, cookieValue: String?) {
        val changed = if (cookieValue.isNullOrBlank()) {
            sessionCookiesCache.remove(serverId) != null
        } else {
            val prev = sessionCookiesCache.put(serverId, cookieValue)
            prev != cookieValue
        }
        if (changed) {
            cookieFlushSignal.tryEmit(Unit)
        }
    }

    suspend fun upsertServer(profile: ServerProfile, setActive: Boolean = true) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SERVERS_JSON]?.let {
                runCatching { json.decodeFromString<List<ServerProfile>>(it) }.getOrNull()
            }.orEmpty().toMutableList()
            val index = current.indexOfFirst { it.id == profile.id }
            if (index >= 0) {
                current[index] = profile
            } else {
                current.add(profile)
            }
            prefs[Keys.SERVERS_JSON] = json.encodeToString(current)
            if (setActive || prefs[Keys.ACTIVE_SERVER_ID] == null) {
                prefs[Keys.ACTIVE_SERVER_ID] = profile.id
            }
        }
    }

    suspend fun deleteServer(serverId: String) {
        sessionCookiesCache.remove(serverId)
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SERVERS_JSON]?.let {
                runCatching { json.decodeFromString<List<ServerProfile>>(it) }.getOrNull()
            }.orEmpty().filterNot { it.id == serverId }
            prefs[Keys.SERVERS_JSON] = json.encodeToString(current)
            if (prefs[Keys.ACTIVE_SERVER_ID] == serverId) {
                val nextId = current.firstOrNull()?.id
                if (nextId != null) {
                    prefs[Keys.ACTIVE_SERVER_ID] = nextId
                } else {
                    prefs.remove(Keys.ACTIVE_SERVER_ID)
                }
            }
        }
    }

    suspend fun setActiveServer(serverId: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_SERVER_ID] = serverId
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.APP_SETTINGS_JSON]?.let {
                runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull()
            } ?: AppSettings()
            prefs[Keys.APP_SETTINGS_JSON] = json.encodeToString(transform(current))
        }
    }

    suspend fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SEARCH_HISTORY_JSON]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrNull()
            }.orEmpty()
            val updated = (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) }).take(20)
            prefs[Keys.SEARCH_HISTORY_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun clearSearchHistory() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.SEARCH_HISTORY_JSON)
        }
    }

    suspend fun exportBackupJson(includeServers: Boolean): String {
        val settings = settingsFlow.first()
        val servers = if (includeServers) serversFlow.first() else emptyList()
        return json.encodeToString(BackupPayload(settings = settings, servers = servers))
    }

    suspend fun importBackupJson(rawJson: String): Boolean = runCatching {
        val payload = json.decodeFromString<BackupPayload>(rawJson)
        context.dataStore.edit { prefs ->
            prefs[Keys.APP_SETTINGS_JSON] = json.encodeToString(payload.settings)
            if (payload.servers.isNotEmpty()) {
                prefs[Keys.SERVERS_JSON] = json.encodeToString(payload.servers)
                if (prefs[Keys.ACTIVE_SERVER_ID] == null) {
                    prefs[Keys.ACTIVE_SERVER_ID] = payload.servers.first().id
                }
            }
        }
        true
    }.getOrDefault(false)
}

@kotlinx.serialization.Serializable
data class BackupPayload(
    val settings: AppSettings,
    val servers: List<ServerProfile> = emptyList()
)
