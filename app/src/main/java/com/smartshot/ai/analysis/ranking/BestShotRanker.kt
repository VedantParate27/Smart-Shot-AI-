package com.smartshot.ai.analysis.ranking

import kotlin.math.abs

/**
 * Bitmask constants stored in `photo.gateFlags` for quality/blur/exposure/face-gate evaluation.
 */
object GateFlags {
    const val NONE: Int = 0
    const val FAILED_BLUR: Int = 1 shl 0
    const val FAILED_EXPOSURE: Int = 1 shl 1
    const val FAILED_NOISE: Int = 1 shl 2
    const val FAILED_EYES_CLOSED: Int = 1 shl 3

    /**
     * Informational non-disqualifying flag set when faces are present but turned, too small, or
     * otherwise unclassifiable for eye-state estimation.
     */
    const val EYES_UNKNOWN: Int = 1 shl 4

    const val DISQUALIFYING_MASK: Int =
        FAILED_BLUR or FAILED_EXPOSURE or FAILED_NOISE or FAILED_EYES_CLOSED

    fun describeFailures(gateFlags: Int): List<String> = buildList {
        if ((gateFlags and FAILED_BLUR) != 0) add("blurry")
        if ((gateFlags and FAILED_EXPOSURE) != 0) add("poor exposure")
        if ((gateFlags and FAILED_NOISE) != 0) add("heavy noise")
        if ((gateFlags and FAILED_EYES_CLOSED) != 0) add("eyes closed")
    }
}

/**
 * Pure-Kotlin photo metrics input for [BestShotRanker].
 */
data class RankablePhoto(
    val photoId: Long,
    val sharpness: Float,
    val exposure: Float,
    val noise: Float,
    val faceCount: Int? = null,
    val eyeScore: Float? = null,
    val smileScore: Float? = null,
    val hasUnclassifiableFaces: Boolean = false,
    val sizeBytes: Long = 0L,
    val dateTakenMillis: Long? = null,
)

/**
 * Configurable gates, score weights, and tie/close-call epsilons for [BestShotRanker].
 */
data class RankingConfig(
    val minSharpnessGate: Float = 0.25f,
    val minExposureGate: Float = 0.25f,
    val minNoiseGate: Float = 0.15f,
    val minEyeScoreGate: Float = 0.35f,
    val sharpnessWeight: Float = 0.40f,
    val exposureWeight: Float = 0.25f,
    val noiseWeight: Float = 0.15f,
    val eyeWeight: Float = 0.12f,
    val smileWeight: Float = 0.08f,
    val tieDeadbandEpsilon: Float = 0.015f,
    val closeCallEpsilon: Float = 0.03f,
)

data class RankedCandidate(
    val photoId: Long,
    val keeperScore: Float,
    val gateFlags: Int,
    val passedGates: Boolean,
    val isKeeper: Boolean,
)

data class BestShotDecision(
    val recommendedKeepPhotoId: Long?,
    val selectionReason: String,
    val isCloseCall: Boolean,
    val allFailedGates: Boolean,
    val rankedCandidates: List<RankedCandidate>,
)

/**
 * Evaluates quality/face gates, renormalizes optional face weights when absent, resolves near-ties
 * with a deterministic deadband tie-breaker, flags close calls, and generates human-readable
 * selection explanations.
 */
class BestShotRanker(
    private val config: RankingConfig = RankingConfig(),
) {

    private data class Evaluated(
        val photo: RankablePhoto,
        val keeperScore: Float,
        val gateFlags: Int,
    ) {
        val disqualifyingFailureCount: Int
            get() = Integer.bitCount(gateFlags and GateFlags.DISQUALIFYING_MASK)

        val passedGates: Boolean
            get() = disqualifyingFailureCount == 0
    }

    fun rank(candidates: List<RankablePhoto>): BestShotDecision {
        if (candidates.isEmpty()) {
            return BestShotDecision(
                recommendedKeepPhotoId = null,
                selectionReason = "No candidates to rank",
                isCloseCall = false,
                allFailedGates = false,
                rankedCandidates = emptyList(),
            )
        }

        val evaluated = candidates.map { evaluate(it) }
        val passers = evaluated.filter { it.passedGates }
        val failers = evaluated.filterNot { it.passedGates }

        val winner: Evaluated
        val isCloseCall: Boolean
        val allFailedGates: Boolean
        val selectionReason: String

        if (passers.isNotEmpty()) {
            allFailedGates = false
            val sortedPassers = passers.sortedWith(passerOrderComparator())
            val topScore = sortedPassers.first().keeperScore
            val tieBand = sortedPassers.filter { topScore - it.keeperScore <= config.tieDeadbandEpsilon }
            winner = tieBand.minWith(deterministicTieBreakerComparator())

            val runnerUp = sortedPassers.firstOrNull { it.photo.photoId != winner.photo.photoId }
            isCloseCall = runnerUp != null &&
                abs(winner.keeperScore - runnerUp.keeperScore) <= config.closeCallEpsilon

            selectionReason = buildPasserReason(
                winner = winner,
                runnerUp = runnerUp,
                totalPassers = sortedPassers.size,
                totalFailers = failers.size,
                isCloseCall = isCloseCall,
            )
        } else {
            allFailedGates = true
            val sortedFailers = failers.sortedWith(failerOrderComparator())
            val fewestFailures = sortedFailers.first().disqualifyingFailureCount
            val sameFailureTier = sortedFailers.filter {
                it.disqualifyingFailureCount == fewestFailures
            }
            val topFailerScore = sameFailureTier.first().keeperScore
            val tieBand = sameFailureTier.filter {
                topFailerScore - it.keeperScore <= config.tieDeadbandEpsilon
            }
            winner = tieBand.minWith(deterministicTieBreakerComparator())

            val runnerUp = sameFailureTier.firstOrNull { it.photo.photoId != winner.photo.photoId }
            isCloseCall = runnerUp != null &&
                abs(winner.keeperScore - runnerUp.keeperScore) <= config.closeCallEpsilon

            val failedLabels = GateFlags.describeFailures(winner.gateFlags)
                .ifEmpty { listOf("quality threshold") }
                .joinToString(", ")
            selectionReason = if (isCloseCall) {
                "Close call (all shots failed gates: $failedLabels); kept least-bad candidate"
            } else {
                "All shots failed quality gates ($failedLabels); picked least-bad candidate"
            }
        }

        val orderedDisplay = if (passers.isNotEmpty()) {
            val orderedPassers = listOf(winner) +
                passers.sortedWith(passerOrderComparator()).filterNot { it.photo.photoId == winner.photo.photoId }
            orderedPassers + failers.sortedWith(failerOrderComparator())
        } else {
            listOf(winner) +
                failers.sortedWith(failerOrderComparator()).filterNot { it.photo.photoId == winner.photo.photoId }
        }

        val rankedList = orderedDisplay.map { item ->
            RankedCandidate(
                photoId = item.photo.photoId,
                keeperScore = item.keeperScore,
                gateFlags = item.gateFlags,
                passedGates = item.passedGates,
                isKeeper = item.photo.photoId == winner.photo.photoId,
            )
        }

        return BestShotDecision(
            recommendedKeepPhotoId = winner.photo.photoId,
            selectionReason = selectionReason,
            isCloseCall = isCloseCall,
            allFailedGates = allFailedGates,
            rankedCandidates = rankedList,
        )
    }

    private fun evaluate(photo: RankablePhoto): Evaluated {
        val sharpness = photo.sharpness.coerceIn(0f, 1f)
        val exposure = photo.exposure.coerceIn(0f, 1f)
        val noise = photo.noise.coerceIn(0f, 1f)

        var gateFlags = GateFlags.NONE
        if (sharpness < config.minSharpnessGate) gateFlags = gateFlags or GateFlags.FAILED_BLUR
        if (exposure < config.minExposureGate) gateFlags = gateFlags or GateFlags.FAILED_EXPOSURE
        if (noise < config.minNoiseGate) gateFlags = gateFlags or GateFlags.FAILED_NOISE

        val facesPresent = (photo.faceCount ?: 0) > 0
        val eyeScoreUsable = photo.eyeScore != null && !photo.hasUnclassifiableFaces
        if (eyeScoreUsable) {
            val eye = photo.eyeScore!!.coerceIn(0f, 1f)
            if (eye < config.minEyeScoreGate) {
                gateFlags = gateFlags or GateFlags.FAILED_EYES_CLOSED
            }
        } else if (facesPresent || photo.hasUnclassifiableFaces) {
            // Turned/small/occluded faces are marked unknown rather than disqualifying the shot.
            gateFlags = gateFlags or GateFlags.EYES_UNKNOWN
        }

        var weightedSum = sharpness * config.sharpnessWeight +
            exposure * config.exposureWeight +
            noise * config.noiseWeight
        var activeWeight = config.sharpnessWeight + config.exposureWeight + config.noiseWeight

        if (eyeScoreUsable) {
            weightedSum += photo.eyeScore!!.coerceIn(0f, 1f) * config.eyeWeight
            activeWeight += config.eyeWeight
        }

        val smileScoreUsable = photo.smileScore != null && !photo.hasUnclassifiableFaces
        if (smileScoreUsable) {
            weightedSum += photo.smileScore!!.coerceIn(0f, 1f) * config.smileWeight
            activeWeight += config.smileWeight
        }

        val normalizedScore = if (activeWeight > 0f) {
            (weightedSum / activeWeight).coerceIn(0f, 1f)
        } else {
            0f
        }

        return Evaluated(
            photo = photo,
            keeperScore = normalizedScore,
            gateFlags = gateFlags,
        )
    }

    private fun passerOrderComparator(): Comparator<Evaluated> =
        compareByDescending<Evaluated> { it.keeperScore }
            .thenComparing(deterministicTieBreakerComparator())

    private fun failerOrderComparator(): Comparator<Evaluated> =
        compareBy<Evaluated> { it.disqualifyingFailureCount }
            .thenByDescending { it.keeperScore }
            .thenComparing(deterministicTieBreakerComparator())

    private fun deterministicTieBreakerComparator(): Comparator<Evaluated> =
        compareByDescending<Evaluated> { it.photo.sharpness }
            .thenByDescending { it.photo.exposure }
            .thenByDescending { it.photo.noise }
            .thenByDescending { it.photo.sizeBytes }
            .thenBy { it.photo.dateTakenMillis ?: Long.MAX_VALUE }
            .thenBy { it.photo.photoId }

    private fun buildPasserReason(
        winner: Evaluated,
        runnerUp: Evaluated?,
        totalPassers: Int,
        totalFailers: Int,
        isCloseCall: Boolean,
    ): String {
        if (totalPassers == 1 && totalFailers > 0) {
            return "Only shot passing quality gates"
        }

        val w = winner.photo
        val r = runnerUp?.photo

        val coreTrait = when {
            w.eyeScore != null && !w.hasUnclassifiableFaces &&
                (r == null || (w.eyeScore - (r.eyeScore ?: 0f)) >= 0.08f) ->
                "Best eyes-open expression and sharpness"

            r != null && w.sharpness >= r.sharpness && w.exposure >= r.exposure ->
                "Sharpest and best exposed"

            r != null && (w.sharpness - r.sharpness) >= 0.05f ->
                "Sharpest with clean detail"

            r != null && (w.exposure - r.exposure) >= 0.05f ->
                "Best exposed and sharpest balance"

            w.sharpness >= 0.70f && w.exposure >= 0.70f ->
                "Sharp & well-exposed"

            else ->
                "Highest overall quality score"
        }

        return if (isCloseCall) {
            "Close call: ${coreTrait.replaceFirstChar { it.lowercase() }}"
        } else {
            coreTrait
        }
    }
}
