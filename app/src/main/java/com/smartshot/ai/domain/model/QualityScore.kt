package com.parthmore.smartshotai.domain.model

/**
 * Aggregated technical and aesthetic quality metrics for a single [PhotoItem].
 *
 * All normalized scores are represented in the range `0.0f..1.0f` where higher is better.
 *
 * TODO(Phase 3): Populate [sharpnessScore] and [isBlurry] via OpenCV Laplacian variance.
 * TODO(Phase 4): Populate [faceQualityScore] via Google ML Kit Face Detection (eyes open,
 *  smiling probability, and head pose).
 */
data class QualityScore(
    val overallScore: Float,
    val sharpnessScore: Float,
    val exposureScore: Float = 0f,
    val faceQualityScore: Float? = null,
    val isBlurry: Boolean = false,
    val isBestShotCandidate: Boolean = false,
)
