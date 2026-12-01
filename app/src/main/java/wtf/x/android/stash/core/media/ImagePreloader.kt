package wtf.x.android.stash.core.media

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import wtf.x.android.stash.data.local.SettingsDataStore
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.network.DynamicStashHttpClient
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

object StashCacheKeys {
    fun thumb(resolvedUrl: String): String = "stash_thumb_$resolvedUrl"
    fun full(resolvedUrl: String): String = "stash_full_$resolvedUrl"
}

enum class PreloadState {
    IDLE,
    LOADING,
    READY
}

@Singleton
class ImagePreloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: DynamicStashHttpClient,
    private val settingsStore: SettingsDataStore,
    private val progressiveLoader: ProgressiveImageLoader
) {
    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val _preloadStates = MutableStateFlow<Map<String, PreloadState>>(emptyMap())
    val preloadStates: StateFlow<Map<String, PreloadState>> = _preloadStates.asStateFlow()

    fun onViewerPageSettled(
        images: List<StashImage>,
        settledIndex: Int
    ) {
        val settings = settingsStore.settingsFlow.value
        val ahead = settings.preloadAheadCount
        if (ahead <= 0 || images.isEmpty()) {
            cancelAll()
            return
        }
        if (settings.preloadOnlyOnWifi && !isOnUnmeteredWifi()) {
            return
        }

        // Ordered by reading urgency: +1 first, +2 second, -1 third, then +3..+ahead
        val rankedTargets = buildList<Pair<Int, Int>> {
            var rank = 1
            if (settledIndex + 1 in images.indices) add((settledIndex + 1) to rank++)
            if (ahead >= 2 && settledIndex + 2 in images.indices) add((settledIndex + 2) to rank++)
            if (settledIndex - 1 in images.indices) add((settledIndex - 1) to rank++)
            for (offset in 3..ahead) {
                val idx = settledIndex + offset
                if (idx in images.indices) add(idx to rank++)
            }
        }

        val keepIds = rankedTargets.map { (idx, _) -> images[idx].id }.toSet() +
            setOfNotNull(images.getOrNull(settledIndex)?.id)

        // Cancel queued preloads outside the current window (any preload already inside native ImageDecoder
        // finishes uninterrupted via NonCancellable and writes to RAM cache cleanly!)
        val staleIds = activeJobs.keys.filter { it !in keepIds }
        for (staleId in staleIds) {
            activeJobs.remove(staleId)?.cancel()
            _preloadStates.update { cur ->
                if (cur[staleId] == PreloadState.LOADING) cur - staleId else cur
            }
        }

        for ((idx, distanceRank) in rankedTargets) {
            val item = images[idx]
            if (_preloadStates.value[item.id] == PreloadState.READY) continue
            if (activeJobs[item.id]?.isActive == true) continue

            val fullUrl = httpClient.resolveMediaUrl(item.paths.image ?: item.paths.thumbnail) ?: continue
            _preloadStates.update { it + (item.id to PreloadState.LOADING) }

            val job = preloadScope.launch {
                try {
                    val ok = progressiveLoader.preloadFullImage(
                        fullUrl = fullUrl,
                        distanceRank = distanceRank,
                        preferWideGamutHdr = settings.enableHdrImages
                    )
                    activeJobs.remove(item.id)
                    if (ok) {
                        _preloadStates.update { it + (item.id to PreloadState.READY) }
                    } else {
                        _preloadStates.update { it - item.id }
                    }
                } catch (ce: CancellationException) {
                    activeJobs.remove(item.id)
                    _preloadStates.update { cur ->
                        if (cur[item.id] == PreloadState.LOADING) cur - item.id else cur
                    }
                    throw ce
                } catch (_: Throwable) {
                    activeJobs.remove(item.id)
                    _preloadStates.update { it - item.id }
                }
            }
            activeJobs[item.id] = job
        }
    }

    fun preloadThumbnails(rawUrls: List<String>) {
        val imageLoader = SingletonImageLoader.get(context)
        for (raw in rawUrls) {
            val resolved = httpClient.resolveMediaUrl(raw) ?: continue
            val req = ImageRequest.Builder(context)
                .data(resolved)
                .memoryCacheKey(StashCacheKeys.thumb(resolved))
                .allowHardware(true)
                .size(Size(540, 540))
                .scale(Scale.FIT)
                .precision(Precision.INEXACT)
                .build()
            imageLoader.enqueue(req)
        }
    }

    fun cancelAll() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        _preloadStates.update { cur -> cur.filterValues { it == PreloadState.READY } }
    }

    private fun isOnUnmeteredWifi(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
