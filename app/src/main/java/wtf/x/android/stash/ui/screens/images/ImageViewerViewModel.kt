package wtf.x.android.stash.ui.screens.images

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import wtf.x.android.stash.core.media.ImagePreloader
import wtf.x.android.stash.core.media.MediaSaver
import wtf.x.android.stash.core.media.ProgressiveImageLoader
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.ImageFitMode
import wtf.x.android.stash.data.model.ImageReadingMode
import wtf.x.android.stash.data.model.StashImage
import wtf.x.android.stash.data.repository.StashRepository
import javax.inject.Inject

@HiltViewModel
class ImageViewerViewModel @Inject constructor(
    val repository: StashRepository,
    val preloader: ImagePreloader,
    val progressiveLoader: ProgressiveImageLoader,
    private val mediaSaver: MediaSaver
) : ViewModel() {

    val items = mutableStateListOf<StashImage>()
    var serverTotalCount by mutableIntStateOf(0)
        private set

    private var fetchPageSize = 40
    private var nextFetchPage = 2
    private var loadingMore = false
    private var reachedEnd = false

    init {
        repository.viewerSession.value?.let { session ->
            items.clear()
            items.addAll(session.initialItems)
            serverTotalCount = maxOf(session.totalCount, session.initialItems.size)

            val prefSize = repository.settingsStore.settingsFlow.value.pageSize.coerceAtLeast(1)
            val initCount = session.initialItems.size
            when {
                initCount > 0 && initCount % prefSize == 0 -> {
                    fetchPageSize = prefSize
                    nextFetchPage = (initCount / prefSize) + 1
                }
                initCount > 0 -> {
                    fetchPageSize = initCount
                    nextFetchPage = 2
                }
                else -> {
                    fetchPageSize = prefSize
                    nextFetchPage = 1
                }
            }
            reachedEnd = session.querySpec == null
        }
    }

    fun onPageSettled(settledIndex: Int) {
        if (items.isEmpty()) return
        val safe = settledIndex.coerceIn(0, items.lastIndex)
        preloader.onViewerPageSettled(items.toList(), safe)
        if (safe >= items.size - 6) {
            loadMoreIfAvailable()
        }
    }

    fun loadMoreIfAvailable() {
        val spec = repository.viewerSession.value?.querySpec ?: return
        if (loadingMore || reachedEnd) return
        loadingMore = true
        viewModelScope.launch {
            try {
                runSuspendCatching {
                    repository.graphQl.findImages(page = nextFetchPage, perPage = fetchPageSize, spec = spec)
                }.onSuccess { res ->
                    val existingIds = items.asSequence().map { it.id }.toHashSet()
                    val fresh = res.items.filter { it.id !in existingIds }
                    if (fresh.isNotEmpty()) {
                        items.addAll(fresh)
                        nextFetchPage++
                    }
                    serverTotalCount = maxOf(res.count, items.size)
                    if (fresh.isEmpty() || res.items.size < fetchPageSize || items.size >= res.count) {
                        reachedEnd = true
                    }
                }
            } finally {
                loadingMore = false
            }
        }
    }

    fun cycleFitMode() {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { current ->
                val next = when (current.imageFitMode) {
                    ImageFitMode.FIT_SCREEN -> ImageFitMode.FIT_WIDTH
                    ImageFitMode.FIT_WIDTH -> ImageFitMode.CROP_FILL
                    ImageFitMode.CROP_FILL -> ImageFitMode.FIT_SCREEN
                }
                current.copy(imageFitMode = next)
            }
        }
    }

    fun setReadingMode(mode: ImageReadingMode) {
        viewModelScope.launch {
            repository.settingsStore.updateSettings { it.copy(imageReadingMode = mode) }
        }
    }

    fun quickRateImage(image: StashImage, newRating100: Int?) {
        val idx = items.indexOfFirst { it.id == image.id }
        if (idx >= 0) {
            items[idx] = items[idx].copy(rating100 = newRating100)
        }
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateImage(
                    id = image.id,
                    rating100 = newRating100,
                    clearRating = newRating100 == null
                )
            }
        }
    }

    fun toggleOrganized(image: StashImage, onResult: (Boolean) -> Unit) {
        val next = !image.organized
        val idx = items.indexOfFirst { it.id == image.id }
        if (idx >= 0) {
            items[idx] = items[idx].copy(organized = next)
        }
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateImage(id = image.id, organized = next)
            }.onSuccess {
                onResult(next)
            }.onFailure {
                val rollbackIdx = items.indexOfFirst { it.id == image.id }
                if (rollbackIdx >= 0) {
                    items[rollbackIdx] = items[rollbackIdx].copy(organized = image.organized)
                }
            }
        }
    }

    fun incrementO(image: StashImage, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.incrementImageO(image.id) }
                .onSuccess { newCount ->
                    updateItemO(image.id, newCount)
                    onResult(newCount)
                }
        }
    }

    fun decrementO(image: StashImage, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.decrementImageO(image.id) }
                .onSuccess { newCount ->
                    updateItemO(image.id, newCount)
                    onResult(newCount)
                }
        }
    }

    fun resetO(image: StashImage, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.resetImageO(image.id) }
                .onSuccess { newCount ->
                    updateItemO(image.id, newCount)
                    onResult(newCount)
                }
        }
    }

    private fun updateItemO(imageId: String, newCount: Int) {
        val idx = items.indexOfFirst { it.id == imageId }
        if (idx >= 0) {
            items[idx] = items[idx].copy(oCounter = newCount)
        }
    }

    fun updateImageMetadata(
        image: StashImage,
        title: String,
        details: String,
        rating100: Int?,
        organized: Boolean?
    ) {
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateImage(
                    id = image.id,
                    title = title,
                    details = details,
                    rating100 = rating100,
                    clearRating = rating100 == null,
                    organized = organized
                )
            }.onSuccess {
                val idx = items.indexOfFirst { it.id == image.id }
                if (idx >= 0) {
                    items[idx] = items[idx].copy(
                        title = title,
                        details = details,
                        rating100 = rating100,
                        organized = organized ?: items[idx].organized
                    )
                }
            }
        }
    }

    fun saveCurrentImage(image: StashImage, onSaved: (Result<String>) -> Unit) {
        val rawUrl = image.paths.image ?: image.paths.thumbnail ?: return
        viewModelScope.launch {
            onSaved(mediaSaver.saveImageToGallery(rawUrl, image.displayTitle))
        }
    }

    override fun onCleared() {
        preloader.cancelAll()
    }
}
