package com.parthmore.smartshotai.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Presentation state holder coordinating gallery scanning, cluster inspection, and cleanup.
 *
 * TODO(Phase 1): Annotate with `@HiltViewModel` and inject `MediaRepository`,
 *  `ScanPhotosUseCase`, `FindDuplicatesUseCase`, `AnalyzePhotoQualityUseCase`, and
 *  `CleanupPhotosUseCase` via `@Inject constructor`.
 * TODO(Phase 1): Collect `mediaRepository.observePhotos()` and
 *  `mediaRepository.observeSimilarityClusters()` into [uiState].
 */
class SmartShotViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(SmartShotUiState())
    val uiState: StateFlow<SmartShotUiState> = _uiState.asStateFlow()

    /**
     * Triggers an offline MediaStore scan and similarity/quality analysis pipeline.
     *
     * TODO(Phase 1): Invoke `scanPhotosUseCase()` and update state with indexed results.
     * TODO(Phase 2): Chain `findDuplicatesUseCase()` and `analyzePhotoQualityUseCase()`.
     */
    fun startScan() {
        if (_uiState.value.isScanning) return

        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, statusMessage = null) }
            // TODO(Phase 1): Replace stub with ScanPhotosUseCase + analysis pipeline.
            _uiState.update { it.copy(isScanning = false) }
        }
    }

    /**
     * Selects a [com.parthmore.smartshotai.domain.model.SimilarityCluster] for comparison.
     */
    fun openCluster(clusterId: String?) {
        _uiState.update { it.copy(activeClusterId = clusterId) }
    }

    /**
     * Toggles whether [photoId] is staged for cleanup.
     */
    fun togglePhotoSelection(photoId: Long) {
        _uiState.update { state ->
            val updated = if (photoId in state.selectedPhotoIds) {
                state.selectedPhotoIds - photoId
            } else {
                state.selectedPhotoIds + photoId
            }
            state.copy(selectedPhotoIds = updated)
        }
    }

    /**
     * Stages every photo in [clusterId] except its `recommendedPhotoId` (or first photo).
     */
    fun selectDuplicatesInCluster(clusterId: String) {
        _uiState.update { state ->
            val cluster = state.clusters.firstOrNull { it.clusterId == clusterId }
                ?: return@update state
            if (cluster.photos.size <= 1) return@update state

            val keepId = cluster.recommendedPhotoId ?: cluster.photos.first().id
            val duplicateIds = cluster.photos
                .filterNot { it.id == keepId }
                .map { it.id }

            state.copy(selectedPhotoIds = state.selectedPhotoIds + duplicateIds)
        }
    }

    /**
     * Clears all staged photo selections.
     */
    fun clearSelection() {
        _uiState.update { it.copy(selectedPhotoIds = emptySet()) }
    }

    /**
     * Executes cleanup of staged photo IDs.
     *
     * TODO(Phase 5): Invoke `cleanupPhotosUseCase(selectedIds)` and handle Android 11+
     *  `IntentSender` confirmation requests before updating reclaimed byte totals.
     */
    fun confirmCleanup() {
        val selectedIds = _uiState.value.selectedPhotoIds
        if (selectedIds.isEmpty()) return

        viewModelScope.launch {
            // TODO(Phase 5): Call cleanupPhotosUseCase(selectedIds) and update reclaimed bytes.
            _uiState.update { it.copy(selectedPhotoIds = emptySet()) }
        }
    }
}
