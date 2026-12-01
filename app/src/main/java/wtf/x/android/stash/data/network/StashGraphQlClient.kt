package wtf.x.android.stash.data.network

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import wtf.x.android.stash.R
import wtf.x.android.stash.core.util.AppLocaleManager
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.local.SettingsDataStore
import wtf.x.android.stash.data.model.AuthMode
import wtf.x.android.stash.data.model.ConnectionTestResult
import wtf.x.android.stash.data.model.FilterLookupItem
import wtf.x.android.stash.data.model.Gallery
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.PagedResult
import wtf.x.android.stash.data.model.Performer
import wtf.x.android.stash.data.model.SavedFilterDto
import wtf.x.android.stash.data.model.Scene
import wtf.x.android.stash.data.model.SceneMarker
import wtf.x.android.stash.data.model.ServerGeneralConfig
import wtf.x.android.stash.data.model.ServerProfile
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.model.StashGroup
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.model.StashJob
import wtf.x.android.stash.data.model.StashLogEntry
import wtf.x.android.stash.data.model.StashStats
import wtf.x.android.stash.data.model.StashVersion
import wtf.x.android.stash.data.model.Studio
import wtf.x.android.stash.data.model.SystemStatus
import wtf.x.android.stash.data.model.Tag
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.system.measureTimeMillis

data class ServerDashboardData(
    val systemStatus: SystemStatus,
    val version: StashVersion,
    val stats: StashStats,
    val jobs: List<StashJob>,
    val generalConfig: ServerGeneralConfig
)

data class FilterDirectoryData(
    val performers: List<FilterLookupItem> = emptyList(),
    val studios: List<FilterLookupItem> = emptyList(),
    val tags: List<FilterLookupItem> = emptyList()
)

@Singleton
class StashGraphQlClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: DynamicStashHttpClient,
    private val settingsDataStore: SettingsDataStore,
    private val json: Json
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    var onMutationCommitted: (() -> Unit)? = null

    suspend fun executeRaw(
        query: String,
        variables: JsonObject = JsonObject(emptyMap()),
        profileOverride: ServerProfile? = null
    ): JsonObject = withContext(Dispatchers.IO) {
        val profile = profileOverride ?: settingsDataStore.getActiveServerSnapshot()
            ?: throw IllegalStateException(AppLocaleManager.getString(context, R.string.err_no_server_configured))

        val baseUrl = profile.normalizedBaseUrl
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            throw IllegalArgumentException(AppLocaleManager.getString(context, R.string.err_invalid_server_scheme))
        }

        if (profile.authMode == AuthMode.CREDENTIALS &&
            profile.username.isNotBlank() &&
            settingsDataStore.getSessionCookie(profile.id).isNullOrBlank()
        ) {
            httpClient.performLogin(profile).getOrThrow()
        }

        val requestPayload = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }
        val bodyString = json.encodeToString(JsonObject.serializer(), requestPayload)

        val request = Request.Builder()
            .url("$baseUrl/graphql")
            .header("Accept", "application/json")
            .post(bodyString.toRequestBody(jsonMediaType))
            .tag(ServerProfile::class.java, profile)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code == 401) {
                throw IllegalStateException(AppLocaleManager.getString(context, R.string.err_auth_failed))
            }
            if (response.code == 403) {
                throw IllegalStateException(AppLocaleManager.getString(context, R.string.err_access_denied))
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} ${response.message}")
            }
            val rawBody = response.body.string()
            val root = json.parseToJsonElement(rawBody).jsonObject
            val errors = root["errors"]?.jsonArray
            if (!errors.isNullOrEmpty()) {
                val msg = errors.first().jsonObject["message"]?.jsonPrimitive?.content
                    ?: AppLocaleManager.getString(context, R.string.err_server_request_failed)
                throw IllegalStateException(msg)
            }
            val dataObj = root["data"]?.jsonObject
                ?: throw IllegalStateException(AppLocaleManager.getString(context, R.string.err_empty_server_response))
            if (profileOverride == null && query.trimStart().startsWith("mutation", ignoreCase = true)) {
                onMutationCommitted?.invoke()
            }
            dataObj
        }
    }

    suspend fun testConnection(profile: ServerProfile): ConnectionTestResult = withContext(Dispatchers.IO) {
        var data: JsonObject? = null
        var err: Throwable? = null
        val elapsed = measureTimeMillis {
            runSuspendCatching {
                if (profile.authMode == AuthMode.CREDENTIALS && profile.username.isNotBlank()) {
                    settingsDataStore.updateSessionCookie(profile.id, null)
                    httpClient.performLogin(profile).getOrThrow()
                }
                executeRaw(StashQueries.CONNECTION_CHECK, profileOverride = profile)
            }.onSuccess { data = it }
                .onFailure { err = it }
        }

        val d = data
        if (d != null) {
            val status = json.decodeFromJsonElement<SystemStatus>(d.getValue("systemStatus"))
            val ver = json.decodeFromJsonElement<StashVersion>(d.getValue("version"))
            val stats = json.decodeFromJsonElement<StashStats>(d.getValue("stats"))
            ConnectionTestResult(
                success = true,
                latencyMs = elapsed,
                stashVersion = ver.version ?: ver.hash,
                buildHash = ver.hash,
                os = status.os,
                sceneCount = stats.sceneCount,
                imageCount = stats.imageCount,
                galleryCount = stats.galleryCount
            )
        } else {
            ConnectionTestResult(
                success = false,
                latencyMs = elapsed,
                errorMessage = err?.message ?: AppLocaleManager.getString(context, R.string.err_connection_failed)
            )
        }
    }

    suspend fun fetchDashboard(): ServerDashboardData {
        val data = executeRaw(StashQueries.SERVER_DASHBOARD)
        val status = json.decodeFromJsonElement<SystemStatus>(data.getValue("systemStatus"))
        val ver = json.decodeFromJsonElement<StashVersion>(data.getValue("version"))
        val stats = json.decodeFromJsonElement<StashStats>(data.getValue("stats"))
        val jobs = data["jobQueue"]?.takeIf { it !is JsonNull }?.let {
            json.decodeFromJsonElement<List<StashJob>>(it)
        }.orEmpty()
        val generalCfg = data["configuration"]?.jsonObject?.get("general")?.let {
            json.decodeFromJsonElement<ServerGeneralConfig>(it)
        } ?: ServerGeneralConfig()
        return ServerDashboardData(status, ver, stats, jobs, generalCfg)
    }

    suspend fun fetchLogs(): List<StashLogEntry> {
        val data = executeRaw(StashQueries.SERVER_LOGS)
        return json.decodeFromJsonElement<List<StashLogEntry>>(data.getValue("logs")).take(150)
    }

    // --- Saved Filters & Lookup Directory ---

    suspend fun findSavedFilters(mode: StashFilterMode): List<SavedFilterDto> {
        val vars = buildJsonObject { put("mode", mode.name) }
        val data = executeRaw(StashQueries.FIND_SAVED_FILTERS, vars)
        return json.decodeFromJsonElement(data.getValue("findSavedFilters"))
    }

    suspend fun saveFilterPreset(
        mode: StashFilterMode,
        name: String,
        spec: ListQuerySpec,
        defaultSort: String,
        directory: FilterDirectoryData
    ): SavedFilterDto {
        val findFilter = buildJsonObject {
            if (spec.searchQuery.isNotBlank()) put("q", spec.searchQuery.trim())
            put("sort", if (spec.sortField.isNotBlank()) spec.resolvedSort else defaultSort)
            put("direction", spec.sortDirection.name)
        }
        val objFilter = StashFilterTranslator.specToSavedObjectFilter(
            mode = mode,
            spec = spec,
            performerMap = directory.performers.associate { it.id to it.name },
            studioMap = directory.studios.associate { it.id to it.name },
            tagMap = directory.tags.associate { it.id to it.name }
        )
        val input = buildJsonObject {
            put("mode", mode.name)
            put("name", name.trim())
            put("find_filter", findFilter)
            put("object_filter", objFilter)
        }
        val data = executeRaw(StashQueries.MUTATION_SAVE_FILTER, buildJsonObject { put("input", input) })
        return json.decodeFromJsonElement(data.getValue("saveFilter"))
    }

    suspend fun destroySavedFilter(id: String) {
        val input = buildJsonObject { put("id", id) }
        executeRaw(StashQueries.MUTATION_DESTROY_SAVED_FILTER, buildJsonObject { put("input", input) })
    }

    suspend fun fetchFilterDirectory(): FilterDirectoryData {
        val data = executeRaw(StashQueries.FILTER_LOOKUP_DIRECTORY)
        val perfs = data["findPerformers"]?.jsonObject?.get("performers")?.jsonArray?.mapNotNull {
            val o = it.jsonObject
            FilterLookupItem(
                id = o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                name = o["name"]?.jsonPrimitive?.content ?: ""
            )
        }.orEmpty()
        val studios = data["findStudios"]?.jsonObject?.get("studios")?.jsonArray?.mapNotNull {
            val o = it.jsonObject
            FilterLookupItem(
                id = o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                name = o["name"]?.jsonPrimitive?.content ?: ""
            )
        }.orEmpty()
        val tags = data["findTags"]?.jsonObject?.get("tags")?.jsonArray?.mapNotNull {
            val o = it.jsonObject
            FilterLookupItem(
                id = o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                name = o["name"]?.jsonPrimitive?.content ?: ""
            )
        }.orEmpty()
        return FilterDirectoryData(performers = perfs, studios = studios, tags = tags)
    }

    // --- Paginated Find Queries ---

    private fun buildFindFilter(
        page: Int,
        perPage: Int,
        spec: ListQuerySpec,
        defaultSort: String,
        allowedSorts: Set<String>? = null
    ): JsonObject = buildJsonObject {
        put("page", page)
        put("per_page", perPage)
        if (spec.searchQuery.isNotBlank()) {
            put("q", spec.searchQuery.trim())
        }
        val candidate = if (spec.sortField.isNotBlank()) spec.resolvedSort else defaultSort
        val safeSort = when {
            candidate.startsWith("random_") -> candidate
            allowedSorts == null || candidate in allowedSorts -> candidate
            else -> defaultSort
        }
        put("sort", safeSort)
        put("direction", spec.sortDirection.name)
    }

    suspend fun findScenes(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<Scene> {
        val sceneFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.SCENES, spec)
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = "date"))
            if (sceneFilter.isNotEmpty()) put("scene_filter", sceneFilter)
        }
        val res = executeRaw(StashQueries.FIND_SCENES, vars).getValue("findScenes").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("scenes"))
        )
    }

    suspend fun findSceneDetail(id: String): Scene {
        val vars = buildJsonObject { put("id", id) }
        val node = executeRaw(StashQueries.FIND_SCENE_DETAIL, vars)["findScene"]
            ?.takeIf { it !is JsonNull }
            ?: throw IllegalArgumentException("Scene #$id not found")
        return json.decodeFromJsonElement(node)
    }

    suspend fun findSceneMarkers(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<SceneMarker> {
        val markerFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.SCENE_MARKERS, spec)
        val markerAllowed = setOf("title", "seconds", "duration", "scene_id", "scenes_updated_at", "created_at", "updated_at")
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = "created_at", allowedSorts = markerAllowed))
            if (markerFilter.isNotEmpty()) put("scene_marker_filter", markerFilter)
        }
        val res = executeRaw(StashQueries.FIND_SCENE_MARKERS, vars).getValue("findSceneMarkers").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("scene_markers"))
        )
    }

    suspend fun findImages(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<StashImage> {
        val imageFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.IMAGES, spec)
        val defaultSort = if (spec.galleryId != null) "path" else "created_at"
        val imageAllowed = setOf("path", "title", "date", "created_at", "updated_at", "rating", "o_counter", "filesize", "resolution", "file_mod_time", "file_count", "performer_age", "performer_count", "tag_count")
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = defaultSort, allowedSorts = imageAllowed))
            if (imageFilter.isNotEmpty()) put("image_filter", imageFilter)
        }
        val res = executeRaw(StashQueries.FIND_IMAGES, vars).getValue("findImages").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("images"))
        )
    }

    suspend fun findImageDetail(id: String): StashImage {
        val vars = buildJsonObject { put("id", id) }
        val node = executeRaw(StashQueries.FIND_IMAGE_DETAIL, vars)["findImage"]
            ?.takeIf { it !is JsonNull }
            ?: throw IllegalArgumentException("Image #$id not found")
        return json.decodeFromJsonElement(node)
    }

    suspend fun findGalleries(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<Gallery> {
        val galFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.GALLERIES, spec)
        val galAllowed = setOf("path", "title", "date", "created_at", "updated_at", "rating", "images_count", "file_count", "file_mod_time", "performer_age", "performer_count", "tag_count")
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = "date", allowedSorts = galAllowed))
            if (galFilter.isNotEmpty()) put("gallery_filter", galFilter)
        }
        val res = executeRaw(StashQueries.FIND_GALLERIES, vars).getValue("findGalleries").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("galleries"))
        )
    }

    suspend fun findGalleryDetail(id: String): Gallery {
        val vars = buildJsonObject { put("id", id) }
        val node = executeRaw(StashQueries.FIND_GALLERY_DETAIL, vars)["findGallery"]
            ?.takeIf { it !is JsonNull }
            ?: throw IllegalArgumentException("Gallery #$id not found")
        return json.decodeFromJsonElement(node)
    }

    suspend fun findPerformers(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<Performer> {
        val perfFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.PERFORMERS, spec)
        val perfAllowed = setOf("name", "created_at", "updated_at", "rating", "o_counter", "last_o_at", "scenes_count", "images_count", "galleries_count", "play_count", "last_played_at", "latest_scene", "scenes_duration", "scenes_size", "birthdate", "height", "weight", "career_start", "career_end", "tag_count")
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = "name", allowedSorts = perfAllowed))
            if (perfFilter.isNotEmpty()) put("performer_filter", perfFilter)
        }
        val res = executeRaw(StashQueries.FIND_PERFORMERS, vars).getValue("findPerformers").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("performers"))
        )
    }

    suspend fun findPerformerDetail(id: String): Performer {
        val vars = buildJsonObject { put("id", id) }
        val node = executeRaw(StashQueries.FIND_PERFORMER_DETAIL, vars)["findPerformer"]
            ?.takeIf { it !is JsonNull }
            ?: throw IllegalArgumentException("Performer #$id not found")
        return json.decodeFromJsonElement(node)
    }

    suspend fun findStudios(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<Studio> {
        val studioFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.STUDIOS, spec)
        val studioAllowed = setOf("name", "created_at", "updated_at", "rating", "scenes_count", "images_count", "galleries_count", "o_counter", "performer_count", "child_count", "tag_count")
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = "name", allowedSorts = studioAllowed))
            if (studioFilter.isNotEmpty()) put("studio_filter", studioFilter)
        }
        val res = executeRaw(StashQueries.FIND_STUDIOS, vars).getValue("findStudios").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("studios"))
        )
    }

    suspend fun findStudioDetail(id: String): Studio {
        val vars = buildJsonObject { put("id", id) }
        val node = executeRaw(StashQueries.FIND_STUDIO_DETAIL, vars)["findStudio"]
            ?.takeIf { it !is JsonNull }
            ?: throw IllegalArgumentException("Studio #$id not found")
        return json.decodeFromJsonElement(node)
    }

    suspend fun findTags(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<Tag> {
        val tagFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.TAGS, spec)
        val tagAllowed = setOf("name", "created_at", "updated_at", "scenes_count", "images_count", "galleries_count", "performers_count", "studios_count", "groups_count", "scene_markers_count")
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = "name", allowedSorts = tagAllowed))
            if (tagFilter.isNotEmpty()) put("tag_filter", tagFilter)
        }
        val res = executeRaw(StashQueries.FIND_TAGS, vars).getValue("findTags").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("tags"))
        )
    }

    suspend fun findTagDetail(id: String): Tag {
        val vars = buildJsonObject { put("id", id) }
        val node = executeRaw(StashQueries.FIND_TAG_DETAIL, vars)["findTag"]
            ?.takeIf { it !is JsonNull }
            ?: throw IllegalArgumentException("Tag #$id not found")
        return json.decodeFromJsonElement(node)
    }

    suspend fun findGroups(page: Int, perPage: Int, spec: ListQuerySpec): PagedResult<StashGroup> {
        val groupFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.GROUPS, spec)
        val groupAllowed = setOf("name", "date", "created_at", "updated_at", "rating", "duration", "scenes_count", "o_counter", "tag_count")
        val vars = buildJsonObject {
            put("filter", buildFindFilter(page, perPage, spec, defaultSort = "date", allowedSorts = groupAllowed))
            if (groupFilter.isNotEmpty()) put("group_filter", groupFilter)
        }
        val res = executeRaw(StashQueries.FIND_GROUPS, vars).getValue("findGroups").jsonObject
        return PagedResult(
            count = res.getValue("count").jsonPrimitive.int,
            items = json.decodeFromJsonElement(res.getValue("groups"))
        )
    }

    suspend fun findGroupDetail(id: String): StashGroup {
        val vars = buildJsonObject { put("id", id) }
        val node = executeRaw(StashQueries.FIND_GROUP_DETAIL, vars)["findGroup"]
            ?.takeIf { it !is JsonNull }
            ?: throw IllegalArgumentException("Group #$id not found")
        return json.decodeFromJsonElement(node)
    }

    // --- Sparse Mutations ---

    suspend fun updateScene(
        id: String,
        title: String? = null,
        details: String? = null,
        rating100: Int? = null,
        clearRating: Boolean = false,
        organized: Boolean? = null,
        studioId: String? = null,
        performerIds: List<String>? = null,
        tagIds: List<String>? = null
    ) {
        val input = buildJsonObject {
            put("id", id)
            title?.let { put("title", it) }
            details?.let { put("details", it) }
            if (clearRating) put("rating100", JsonNull) else rating100?.let { put("rating100", it) }
            organized?.let { put("organized", it) }
            studioId?.let { put("studio_id", it.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull) }
            performerIds?.let { put("performer_ids", JsonArray(it.map(::JsonPrimitive))) }
            tagIds?.let { put("tag_ids", JsonArray(it.map(::JsonPrimitive))) }
        }
        executeRaw(StashQueries.MUTATION_SCENE_UPDATE, buildJsonObject { put("input", input) })
    }

    suspend fun saveSceneActivity(id: String, resumeTimeSec: Double, playDurationSec: Double) {
        val vars = buildJsonObject {
            put("id", id)
            put("resume_time", resumeTimeSec)
            put("playDuration", playDurationSec)
        }
        executeRaw(StashQueries.MUTATION_SCENE_SAVE_ACTIVITY, vars)
    }

    suspend fun incrementScenePlay(id: String): Int {
        val data = executeRaw(StashQueries.MUTATION_SCENE_ADD_PLAY, buildJsonObject { put("id", id) })
        return data.getValue("sceneAddPlay").jsonObject.getValue("count").jsonPrimitive.int
    }

    suspend fun incrementSceneO(id: String): Int {
        val data = executeRaw(StashQueries.MUTATION_SCENE_ADD_O, buildJsonObject { put("id", id) })
        return data.getValue("sceneAddO").jsonObject.getValue("count").jsonPrimitive.int
    }

    suspend fun decrementSceneO(id: String): Int {
        val data = executeRaw(StashQueries.MUTATION_SCENE_DELETE_O, buildJsonObject { put("id", id) })
        return data.getValue("sceneDeleteO").jsonObject.getValue("count").jsonPrimitive.int
    }

    suspend fun resetSceneO(id: String): Int {
        val data = executeRaw(StashQueries.MUTATION_SCENE_RESET_O, buildJsonObject { put("id", id) })
        return data.getValue("sceneResetO").jsonPrimitive.int
    }

    suspend fun updateImage(
        id: String,
        title: String? = null,
        details: String? = null,
        photographer: String? = null,
        rating100: Int? = null,
        clearRating: Boolean = false,
        organized: Boolean? = null,
        studioId: String? = null,
        performerIds: List<String>? = null,
        tagIds: List<String>? = null
    ) {
        val input = buildJsonObject {
            put("id", id)
            title?.let { put("title", it) }
            details?.let { put("details", it) }
            photographer?.let { put("photographer", it) }
            if (clearRating) put("rating100", JsonNull) else rating100?.let { put("rating100", it) }
            organized?.let { put("organized", it) }
            studioId?.let { put("studio_id", it.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull) }
            performerIds?.let { put("performer_ids", JsonArray(it.map(::JsonPrimitive))) }
            tagIds?.let { put("tag_ids", JsonArray(it.map(::JsonPrimitive))) }
        }
        executeRaw(StashQueries.MUTATION_IMAGE_UPDATE, buildJsonObject { put("input", input) })
    }

    suspend fun incrementImageO(id: String): Int {
        val data = executeRaw(StashQueries.MUTATION_IMAGE_INCREMENT_O, buildJsonObject { put("id", id) })
        return data.getValue("imageIncrementO").jsonPrimitive.int
    }

    suspend fun decrementImageO(id: String): Int {
        val data = executeRaw(StashQueries.MUTATION_IMAGE_DECREMENT_O, buildJsonObject { put("id", id) })
        return data.getValue("imageDecrementO").jsonPrimitive.int
    }

    suspend fun resetImageO(id: String): Int {
        val data = executeRaw(StashQueries.MUTATION_IMAGE_RESET_O, buildJsonObject { put("id", id) })
        return data.getValue("imageResetO").jsonPrimitive.int
    }

    suspend fun updateGallery(
        id: String,
        title: String? = null,
        details: String? = null,
        photographer: String? = null,
        rating100: Int? = null,
        clearRating: Boolean = false,
        organized: Boolean? = null
    ) {
        val input = buildJsonObject {
            put("id", id)
            title?.let { put("title", it) }
            details?.let { put("details", it) }
            photographer?.let { put("photographer", it) }
            if (clearRating) put("rating100", JsonNull) else rating100?.let { put("rating100", it) }
            organized?.let { put("organized", it) }
        }
        executeRaw(StashQueries.MUTATION_GALLERY_UPDATE, buildJsonObject { put("input", input) })
    }

    suspend fun updatePerformer(
        id: String,
        favorite: Boolean? = null,
        rating100: Int? = null,
        clearRating: Boolean = false,
        details: String? = null
    ) {
        val input = buildJsonObject {
            put("id", id)
            favorite?.let { put("favorite", it) }
            if (clearRating) put("rating100", JsonNull) else rating100?.let { put("rating100", it) }
            details?.let { put("details", it) }
        }
        executeRaw(StashQueries.MUTATION_PERFORMER_UPDATE, buildJsonObject { put("input", input) })
    }

    suspend fun updateStudio(
        id: String,
        favorite: Boolean? = null,
        organized: Boolean? = null,
        rating100: Int? = null,
        clearRating: Boolean = false,
        details: String? = null
    ) {
        val input = buildJsonObject {
            put("id", id)
            favorite?.let { put("favorite", it) }
            organized?.let { put("organized", it) }
            if (clearRating) put("rating100", JsonNull) else rating100?.let { put("rating100", it) }
            details?.let { put("details", it) }
        }
        executeRaw(StashQueries.MUTATION_STUDIO_UPDATE, buildJsonObject { put("input", input) })
    }

    suspend fun updateTag(id: String, favorite: Boolean? = null, description: String? = null) {
        val input = buildJsonObject {
            put("id", id)
            favorite?.let { put("favorite", it) }
            description?.let { put("description", it) }
        }
        executeRaw(StashQueries.MUTATION_TAG_UPDATE, buildJsonObject { put("input", input) })
    }

    suspend fun updateGroup(
        id: String,
        rating100: Int? = null,
        clearRating: Boolean = false,
        synopsis: String? = null
    ) {
        val input = buildJsonObject {
            put("id", id)
            if (clearRating) put("rating100", JsonNull) else rating100?.let { put("rating100", it) }
            synopsis?.let { put("synopsis", it) }
        }
        executeRaw(StashQueries.MUTATION_GROUP_UPDATE, buildJsonObject { put("input", input) })
    }

    // --- Server Maintenance Tasks ---

    suspend fun triggerMetadataScan(
        generateCovers: Boolean = true,
        generatePreviews: Boolean = true,
        generateSprites: Boolean = true,
        generateThumbnails: Boolean = true
    ): String {
        val input = buildJsonObject {
            put("scanGenerateCovers", generateCovers)
            put("scanGeneratePreviews", generatePreviews)
            put("scanGenerateSprites", generateSprites)
            put("scanGenerateThumbnails", generateThumbnails)
        }
        val data = executeRaw(StashQueries.MUTATION_METADATA_SCAN, buildJsonObject { put("input", input) })
        return data.getValue("metadataScan").jsonPrimitive.content
    }

    suspend fun triggerMetadataGenerate(
        covers: Boolean = true,
        sprites: Boolean = true,
        previews: Boolean = true,
        markers: Boolean = true,
        phashes: Boolean = true
    ): String {
        val input = buildJsonObject {
            put("covers", covers)
            put("sprites", sprites)
            put("previews", previews)
            put("markers", markers)
            put("phashes", phashes)
        }
        val data = executeRaw(StashQueries.MUTATION_METADATA_GENERATE, buildJsonObject { put("input", input) })
        return data.getValue("metadataGenerate").jsonPrimitive.content
    }

    suspend fun triggerAutoTag(): String {
        val input = buildJsonObject {
            put("performers", JsonArray(listOf(JsonPrimitive("*"))))
            put("studios", JsonArray(listOf(JsonPrimitive("*"))))
            put("tags", JsonArray(listOf(JsonPrimitive("*"))))
        }
        val data = executeRaw(StashQueries.MUTATION_METADATA_AUTOTAG, buildJsonObject { put("input", input) })
        return data.getValue("metadataAutoTag").jsonPrimitive.content
    }

    suspend fun triggerVerifyPaths(): String {
        val data = executeRaw(StashQueries.MUTATION_VERIFY_PATHS)
        return data.getValue("verifyPaths").jsonPrimitive.content
    }

    suspend fun triggerOptimiseDatabase(): String {
        val data = executeRaw(StashQueries.MUTATION_OPTIMISE_DB)
        return data.getValue("optimiseDatabase").jsonPrimitive.content
    }

    suspend fun stopJob(jobId: String) {
        executeRaw(StashQueries.MUTATION_STOP_JOB, buildJsonObject { put("job_id", jobId) })
    }

    suspend fun stopAllJobs() {
        executeRaw(StashQueries.MUTATION_STOP_ALL_JOBS)
    }
}
