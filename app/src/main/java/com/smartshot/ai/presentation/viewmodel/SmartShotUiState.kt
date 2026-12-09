package com.parthmore.smartshotai.presentation.viewmodel

import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.SimilarityCluster

/**
 * Immutable UI state for the SmartShot AI presentation layer.
 *
 * TODO(Phase 2): Add scan progress percentage and active filter/sort mode fields.
 * TODO(Phase 5): Add pending scoped-storage `IntentSender` event handling for API 30+ cleanup.
 */
data class SmartShotUiState(
    val isScanning: Boolean = false,
    val photos: List<PhotoItem> = emptyList(),
    val clusters: List<SimilarityCluster> = emptyList(),
    val selectedPhotoIds: Set<Long> = emptySet(),
    val activeClusterId: String? = null,
    val totalReclaimedBytes: Long = 0L,
    val statusMessage: String? = null,
) {
    val totalPhotosCount: Int
        get() = photos.size

    val potentialSavingsBytes: Long
        get() = clusters.sumOf { it.potentialSavingsBytes }

    val activeCluster: SimilarityCluster?
        get() = clusters.firstOrNull { it.clusterId == activeClusterId }

    val estimatedSelectedReclaimBytes: Long
        get() {
            if (selectedPhotoIds.isEmpty()) return 0L
            return photos
                .filter { it.id in selectedPhotoIds }
                .sumOf { it.sizeBytes }
        }
}
