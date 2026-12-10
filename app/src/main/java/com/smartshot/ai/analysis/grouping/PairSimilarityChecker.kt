package com.smartshot.ai.analysis.grouping

import com.smartshot.ai.analysis.hash.DHashCalculator
import com.smartshot.ai.analysis.model.LumaImage
import kotlin.math.abs
import kotlin.math.min

/**
 * Result of evaluating visual similarity between two candidate photos.
 */
data class PairSimilarityResult(
    val isSimilar: Boolean,
    val similarityScore: Float,
    val reason: String,
)

/**
 * Non-semantic pair comparator used during candidate pair filtering and linkage scoring.
 */
fun interface PairSimilarityChecker {
    fun evaluate(a: PhotoCandidate, b: PhotoCandidate, hammingDistance: Int): PairSimilarityResult
}

/**
 * Default non-semantic similarity checker combining `dHash` Hamming distance with lightweight
 * grayscale histogram intersection and thumbnail pixel agreement when thumbnails are available.
 */
class GrayscaleHistogramSimilarityChecker(
    private val maxHammingDistance: Int = 8,
    private val minHistogramSimilarity: Float = 0.72f,
    private val minCombinedSimilarity: Float = 0.78f,
    private val histogramBins: Int = 16,
    private val comparisonSize: Int = 16,
) : PairSimilarityChecker {

    override fun evaluate(
        a: PhotoCandidate,
        b: PhotoCandidate,
        hammingDistance: Int,
    ): PairSimilarityResult {
        val dHashSim = (1f - (hammingDistance.toFloat() / DHashCalculator.HASH_BITS.toFloat()))
            .coerceIn(0f, 1f)

        if (hammingDistance > maxHammingDistance) {
            return PairSimilarityResult(
                isSimilar = false,
                similarityScore = dHashSim,
                reason = "dHash distance $hammingDistance > $maxHammingDistance",
            )
        }

        val thumbA = a.lumaThumbnail
        val thumbB = b.lumaThumbnail
        if (thumbA == null || thumbB == null) {
            return PairSimilarityResult(
                isSimilar = true,
                similarityScore = dHashSim,
                reason = "dHash-only match (distance=$hammingDistance)",
            )
        }

        val normA = thumbA.resample(comparisonSize, comparisonSize)
        val normB = thumbB.resample(comparisonSize, comparisonSize)
        val histSimilarity = computeHistogramIntersection(normA, normB)
        val pixelAgreement = computePixelAgreement(normA, normB)
        val combined = (0.45f * dHashSim + 0.35f * histSimilarity + 0.20f * pixelAgreement)
            .coerceIn(0f, 1f)

        val accepted = histSimilarity >= minHistogramSimilarity && combined >= minCombinedSimilarity
        return PairSimilarityResult(
            isSimilar = accepted,
            similarityScore = combined,
            reason = if (accepted) {
                "dHash=$hammingDistance, hist=${format2(histSimilarity)}, combined=${format2(combined)}"
            } else {
                "Rejected by grayscale check (hist=${format2(histSimilarity)}, combined=${format2(combined)})"
            },
        )
    }

    private fun computeHistogramIntersection(a: LumaImage, b: LumaImage): Float {
        val histA = buildNormalizedHistogram(a.luma)
        val histB = buildNormalizedHistogram(b.luma)
        var intersection = 0f
        for (i in 0 until histogramBins) {
            intersection += min(histA[i], histB[i])
        }
        return intersection.coerceIn(0f, 1f)
    }

    private fun buildNormalizedHistogram(luma: FloatArray): FloatArray {
        val bins = FloatArray(histogramBins)
        if (luma.isEmpty()) return bins
        val invSize = 1f / luma.size.toFloat()
        for (value in luma) {
            val idx = (value.coerceIn(0f, 0.9999f) * histogramBins).toInt()
                .coerceIn(0, histogramBins - 1)
            bins[idx] += invSize
        }
        return bins
    }

    private fun computePixelAgreement(a: LumaImage, b: LumaImage): Float {
        val n = min(a.luma.size, b.luma.size)
        if (n == 0) return 0f
        var absDiffSum = 0f
        for (i in 0 until n) {
            absDiffSum += abs(a.luma[i] - b.luma[i])
        }
        return (1f - (absDiffSum / n.toFloat())).coerceIn(0f, 1f)
    }

    private fun format2(value: Float): String = "%.2f".format(value)
}
