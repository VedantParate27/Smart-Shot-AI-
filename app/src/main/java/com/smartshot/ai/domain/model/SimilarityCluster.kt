package com.parthmore.smartshotai.domain.model

/**
 * A group of exact duplicate or visually similar photos detected during a local scan.
 *
 * TODO(Phase 2): Include cluster type (e.g., EXACT_DUPLICATE, NEAR_DUPLICATE, BURST_SHOT)
 *  and average similarity distance once perceptual hashing / grouping is implemented.
 */
data class SimilarityCluster(
    val clusterId: String,
    val photos: List<PhotoItem>,
    val recommendedPhotoId: Long? = null,
    val similarityConfidence: Float = 0f,
) {
    /**
     * Estimated bytes that could be reclaimed by keeping only the recommended (or first) photo
     * in this cluster and removing the remaining duplicates.
     */
    val potentialSavingsBytes: Long
        get() {
            if (photos.size <= 1) return 0L
            val keepId = recommendedPhotoId ?: photos.first().id
            return photos
                .filterNot { it.id == keepId }
                .sumOf { it.sizeBytes }
        }
}
