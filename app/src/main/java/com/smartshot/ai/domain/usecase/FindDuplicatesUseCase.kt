package com.parthmore.smartshotai.domain.usecase

import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.SimilarityCluster

/**
 * Groups exact duplicates, burst shots, and visually similar photos into [SimilarityCluster]s.
 *
 * TODO(Phase 2): Implement offline perceptual hashing (dHash/pHash) and Hamming distance
 *  clustering with configurable similarity thresholds.
 * TODO(Phase 3): Use [com.parthmore.smartshotai.domain.model.QualityScore] to automatically
 *  select `recommendedPhotoId` (Best Shot) within each cluster.
 */
class FindDuplicatesUseCase {

    suspend operator fun invoke(photos: List<PhotoItem>): List<SimilarityCluster> {
        // TODO(Phase 2): Replace stub with perceptual hash computation and clustering algorithm.
        return emptyList()
    }
}
