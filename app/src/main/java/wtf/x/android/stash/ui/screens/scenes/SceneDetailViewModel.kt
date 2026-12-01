package wtf.x.android.stash.ui.screens.scenes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import wtf.x.android.stash.core.util.runSuspendCatching
import wtf.x.android.stash.data.model.PreferredStreamQuality
import wtf.x.android.stash.data.model.Scene
import wtf.x.android.stash.data.model.SceneStreamEndpoint
import wtf.x.android.stash.data.repository.StashRepository
import javax.inject.Inject

@HiltViewModel
class SceneDetailViewModel @Inject constructor(
    val repository: StashRepository
) : ViewModel() {
    private val _scene = MutableStateFlow<Scene?>(null)
    val scene: StateFlow<Scene?> = _scene.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var recordedPlayThisSession = false

    fun load(sceneId: String) {
        viewModelScope.launch {
            _error.value = null
            runSuspendCatching { repository.graphQl.findSceneDetail(sceneId) }
                .onSuccess { _scene.value = it }
                .onFailure { _error.value = it.message ?: "Failed to load scene" }
        }
    }

    fun selectDefaultStream(scene: Scene, pref: PreferredStreamQuality): SceneStreamEndpoint? {
        val streams = scene.sceneStreams
        if (streams.isEmpty()) {
            return scene.paths.stream?.let { SceneStreamEndpoint(url = it, label = "Direct") }
        }
        return when (pref) {
            PreferredStreamQuality.DIRECT -> streams.firstOrNull {
                it.label?.contains("Direct", ignoreCase = true) == true
            } ?: streams.first()

            PreferredStreamQuality.HLS_AUTO -> streams.firstOrNull {
                it.mimeType?.contains("mpegurl", ignoreCase = true) == true
            } ?: streams.first()

            PreferredStreamQuality.FULL_HD_1080P -> streams.firstOrNull {
                it.label?.contains("1080", ignoreCase = true) == true
            } ?: streams.first()

            PreferredStreamQuality.HD_720P -> streams.firstOrNull {
                it.label?.contains("720", ignoreCase = true) == true
            } ?: streams.first()

            PreferredStreamQuality.SD_480P -> streams.firstOrNull {
                it.label?.contains("480", ignoreCase = true) == true
            } ?: streams.first()
        }
    }

    fun syncActivity(sceneId: String, positionMs: Long, watchedDeltaSec: Double) {
        if (!repository.settingsStore.settingsFlow.value.syncPlaybackToServer) return
        viewModelScope.launch {
            runSuspendCatching {
                if (!recordedPlayThisSession && watchedDeltaSec >= 4.0) {
                    recordedPlayThisSession = true
                    repository.graphQl.incrementScenePlay(sceneId)
                }
                repository.graphQl.saveSceneActivity(
                    id = sceneId,
                    resumeTimeSec = positionMs / 1000.0,
                    playDurationSec = watchedDeltaSec.coerceAtLeast(0.0)
                )
            }
        }
    }

    fun incrementO(onDone: (Int) -> Unit) {
        val sc = _scene.value ?: return
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.incrementSceneO(sc.id) }
                .onSuccess { count ->
                    _scene.value = _scene.value?.copy(oCounter = count)
                    onDone(count)
                }
        }
    }

    fun decrementO(onDone: (Int) -> Unit) {
        val sc = _scene.value ?: return
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.decrementSceneO(sc.id) }
                .onSuccess { count ->
                    _scene.value = _scene.value?.copy(oCounter = count)
                    onDone(count)
                }
        }
    }

    fun resetO(onDone: (Int) -> Unit) {
        val sc = _scene.value ?: return
        viewModelScope.launch {
            runSuspendCatching { repository.graphQl.resetSceneO(sc.id) }
                .onSuccess { count ->
                    _scene.value = _scene.value?.copy(oCounter = count)
                    onDone(count)
                }
        }
    }

    fun quickRateScene(newRating100: Int?) {
        val sc = _scene.value ?: return
        _scene.value = sc.copy(rating100 = newRating100)
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateScene(
                    id = sc.id,
                    rating100 = newRating100,
                    clearRating = newRating100 == null
                )
            }
        }
    }

    fun toggleOrganized(onResult: (Boolean) -> Unit) {
        val sc = _scene.value ?: return
        val next = !sc.organized
        _scene.value = sc.copy(organized = next)
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateScene(id = sc.id, organized = next)
            }.onSuccess {
                onResult(next)
            }.onFailure {
                _scene.value = _scene.value?.copy(organized = sc.organized)
            }
        }
    }

    fun updateMetadata(title: String, details: String, rating100: Int?, organized: Boolean?) {
        val sc = _scene.value ?: return
        viewModelScope.launch {
            runSuspendCatching {
                repository.graphQl.updateScene(
                    id = sc.id,
                    title = title,
                    details = details,
                    rating100 = rating100,
                    clearRating = rating100 == null,
                    organized = organized
                )
            }.onSuccess { load(sc.id) }
        }
    }
}
