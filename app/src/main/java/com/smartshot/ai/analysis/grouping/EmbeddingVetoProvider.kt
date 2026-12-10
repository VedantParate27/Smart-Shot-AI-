package com.smartshot.ai.analysis.grouping

import kotlin.math.sqrt

/**
 * Decision returned by an optional ML [EmbeddingVetoProvider] when evaluating whether two
 * candidate photos are semantically distinct despite a perceptual hash match.
 */
data class EmbeddingVetoDecision(
    val veto: Boolean,
    val similarityScore: Float? = null,
    val reason: String? = null,
)

/**
 * Optional semantic veto hook for future on-device embedding models (such as DINOv2-Small or
 * MobileNetV3) without coupling [PhotoGrouper] to TFLite/ONNX/Android runtime dependencies.
 */
fun interface EmbeddingVetoProvider {
    fun evaluatePair(a: PhotoCandidate, b: PhotoCandidate): EmbeddingVetoDecision
}

/**
 * Default no-op implementation used when semantic embeddings are not enabled.
 */
object NoOpEmbeddingVetoProvider : EmbeddingVetoProvider {
    override fun evaluatePair(a: PhotoCandidate, b: PhotoCandidate): EmbeddingVetoDecision =
        EmbeddingVetoDecision(veto = false, similarityScore = null, reason = null)
}

/**
 * Pure-Kotlin cosine-similarity veto provider ready for precomputed DINOv2-Small / MobileNetV3
 * vectors stored in `photo_embedding`. Pairs missing either embedding are not vetoed.
 */
class CosineEmbeddingVetoProvider(
    private val embeddingsByPhotoId: Map<Long, FloatArray>,
    private val minCosineSimilarity: Float = 0.80f,
) : EmbeddingVetoProvider {

    override fun evaluatePair(a: PhotoCandidate, b: PhotoCandidate): EmbeddingVetoDecision {
        val vecA = embeddingsByPhotoId[a.photoId] ?: return EmbeddingVetoDecision(veto = false)
        val vecB = embeddingsByPhotoId[b.photoId] ?: return EmbeddingVetoDecision(veto = false)
        if (vecA.size != vecB.size || vecA.isEmpty()) {
            return EmbeddingVetoDecision(veto = false)
        }

        val cosine = cosineSimilarity(vecA, vecB)
        val veto = cosine < minCosineSimilarity
        return EmbeddingVetoDecision(
            veto = veto,
            similarityScore = cosine,
            reason = if (veto) {
                "Embedding cosine %.3f < %.3f".format(cosine, minCosineSimilarity)
            } else {
                null
            },
        )
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val va = a[i].toDouble()
            val vb = b[i].toDouble()
            dot += va * vb
            normA += va * va
            normB += vb * vb
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom <= 1e-12) return 0f
        return (dot / denom).toFloat().coerceIn(-1f, 1f)
    }
}
