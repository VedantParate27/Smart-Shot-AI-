package com.parthmore.smartshotai.domain.usecase

import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.QualityScore

/**
 * Evaluates visual quality metrics (blur, exposure, and facial cues) for a given [PhotoItem].
 *
 * TODO(Phase 3): Compute blur/sharpness score offline using OpenCV Laplacian variance.
 * TODO(Phase 4): Integrate Google ML Kit Face Detection for eyes-open and smile heuristics.
 * TODO(Phase 4): Persist computed scores in Room to avoid recomputing unchanged photos.
 */
class AnalyzePhotoQualityUseCase {

    suspend operator fun invoke(photo: PhotoItem): QualityScore {
        // TODO(Phase 3): Replace placeholder score with OpenCV + ML Kit offline analysis.
        return QualityScore(
            overallScore = 0f,
            sharpnessScore = 0f,
            exposureScore = 0f,
            faceQualityScore = null,
            isBlurry = false,
            isBestShotCandidate = false,
        )
    }
}
