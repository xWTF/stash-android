package wtf.x.android.stash.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import wtf.x.android.stash.data.local.SettingsDataStore
import wtf.x.android.stash.data.model.Gallery
import wtf.x.android.stash.data.model.GalleryChapter
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.Performer
import wtf.x.android.stash.data.model.Scene
import wtf.x.android.stash.data.model.SceneMarker
import wtf.x.android.stash.data.model.StashGroup
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.model.Studio
import wtf.x.android.stash.data.model.Tag
import wtf.x.android.stash.data.network.DynamicStashHttpClient
import wtf.x.android.stash.data.network.StashGraphQlClient
import wtf.x.android.stash.data.network.StashWebSocketSubscriber
import wtf.x.android.stash.data.paging.GraphQlPageSource
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class ImageViewerSession(
    val sessionId: String = UUID.randomUUID().toString(),
    val title: String,
    val initialIndex: Int,
    val initialItems: List<StashImage>,
    val totalCount: Int = initialItems.size,
    val querySpec: ListQuerySpec? = null,
    val chapters: List<GalleryChapter> = emptyList(),
    val galleryId: String? = null
)

@Singleton
class StashRepository @Inject constructor(
    val graphQl: StashGraphQlClient,
    val settingsStore: SettingsDataStore,
    val httpClient: DynamicStashHttpClient,
    wsSubscriber: StashWebSocketSubscriber
) {
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshTrigger = MutableStateFlow(0L)

    private val mutationCounter = AtomicLong(0L)
    private val _mutationVersion = MutableStateFlow(0L)
    /** Increments on every local GraphQL mutation AND every Stash WebSocket plugin/job/scan completion event! */
    val mutationVersion: StateFlow<Long> = _mutationVersion.asStateFlow()
    private var delayedPluginHookJob: Job? = null

    private val _viewerSession = MutableStateFlow<ImageViewerSession?>(null)
    val viewerSession: StateFlow<ImageViewerSession?> = _viewerSession.asStateFlow()

    init {
        graphQl.onMutationCommitted = {
            notifyDataMutated(schedulePluginFollowUp = true)
        }
        wsSubscriber.startWatching {
            notifyDataMutated(schedulePluginFollowUp = false)
        }
    }

    fun notifyDataMutated(schedulePluginFollowUp: Boolean = false) {
        _mutationVersion.value = mutationCounter.incrementAndGet()
        if (schedulePluginFollowUp) {
            // Also schedule a short follow-up bump in case a fast Stash post-mutation plugin hook mutates parent Gallery/Scene
            delayedPluginHookJob?.cancel()
            delayedPluginHookJob = repoScope.launch {
                delay(750L)
                _mutationVersion.value = mutationCounter.incrementAndGet()
            }
        }
    }

    fun openViewerSession(session: ImageViewerSession) {
        _viewerSession.value = session
    }

    fun triggerGlobalRefresh() {
        refreshTrigger.value = System.currentTimeMillis()
        notifyDataMutated(schedulePluginFollowUp = false)
    }

    private val serverAndConfigFlow = combine(
        settingsStore.activeServerFlow,
        settingsStore.settingsFlow.map { it.pageSize }.distinctUntilChanged(),
        refreshTrigger
    ) { server, pageSize, trigger ->
        Triple(server?.id.orEmpty() + "_" + server?.normalizedBaseUrl.orEmpty() + "_" + server?.authMode, pageSize, trigger)
    }

    private fun <T : Any> buildPagedFlow(
        specFlow: Flow<ListQuerySpec>,
        fetcher: suspend (page: Int, perPage: Int, spec: ListQuerySpec) -> wtf.x.android.stash.data.model.PagedResult<T>
    ): Flow<PagingData<T>> {
        return combine(serverAndConfigFlow, specFlow) { (_, pageSize, _), spec ->
            pageSize to spec
        }.flatMapLatest { (pageSize, spec) ->
            Pager(
                config = PagingConfig(
                    pageSize = pageSize,
                    initialLoadSize = pageSize,
                    prefetchDistance = (pageSize / 2).coerceAtLeast(8),
                    enablePlaceholders = false
                ),
                pagingSourceFactory = {
                    GraphQlPageSource(perPage = pageSize) { page, perPage ->
                        fetcher(page, perPage, spec)
                    }
                }
            ).flow
        }
    }

    fun pagedScenes(specFlow: Flow<ListQuerySpec>): Flow<PagingData<Scene>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findScenes(page, perPage, spec) }

    fun pagedSceneMarkers(specFlow: Flow<ListQuerySpec>): Flow<PagingData<SceneMarker>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findSceneMarkers(page, perPage, spec) }

    fun pagedImages(specFlow: Flow<ListQuerySpec>): Flow<PagingData<StashImage>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findImages(page, perPage, spec) }

    fun pagedGalleries(specFlow: Flow<ListQuerySpec>): Flow<PagingData<Gallery>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findGalleries(page, perPage, spec) }

    fun pagedPerformers(specFlow: Flow<ListQuerySpec>): Flow<PagingData<Performer>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findPerformers(page, perPage, spec) }

    fun pagedStudios(specFlow: Flow<ListQuerySpec>): Flow<PagingData<Studio>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findStudios(page, perPage, spec) }

    fun pagedTags(specFlow: Flow<ListQuerySpec>): Flow<PagingData<Tag>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findTags(page, perPage, spec) }

    fun pagedGroups(specFlow: Flow<ListQuerySpec>): Flow<PagingData<StashGroup>> =
        buildPagedFlow(specFlow) { page, perPage, spec -> graphQl.findGroups(page, perPage, spec) }

    fun resolveUrl(rawUrl: String?): String? = httpClient.resolveMediaUrl(rawUrl)
    fun resolveExternalStreamUrl(rawUrl: String?): String? = httpClient.resolveExternalStreamUrl(rawUrl)
}
