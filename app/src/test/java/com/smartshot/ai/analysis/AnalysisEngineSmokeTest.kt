package com.smartshot.ai.analysis

import com.smartshot.ai.analysis.grouping.EmbeddingVetoDecision
import com.smartshot.ai.analysis.grouping.EmbeddingVetoProvider
import com.smartshot.ai.analysis.grouping.GroupKind
import com.smartshot.ai.analysis.grouping.PhotoCandidate
import com.smartshot.ai.analysis.grouping.PhotoGrouper
import com.smartshot.ai.analysis.hash.DHashCalculator
import com.smartshot.ai.analysis.hash.Sha256Hasher
import com.smartshot.ai.analysis.model.LumaImage
import com.smartshot.ai.analysis.quality.PhotoQualityAnalyzer
import com.smartshot.ai.analysis.ranking.BestShotRanker
import com.smartshot.ai.analysis.ranking.GateFlags
import com.smartshot.ai.analysis.ranking.RankablePhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/**
 * Pure-JVM unit smoke tests for the Phase 1 `analysis` engine (`hash`, `grouping`, `quality`,
 * and `ranking`).
 */
class AnalysisEngineSmokeTest {

    @Test
    fun sha256Hasher_identicalBytesMatchAndGroup_differentBytesDiffer() {
        val payloadA1 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val payloadA2 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val payloadB = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 9)
        val uniqueSizePayload = byteArrayOf(42, 43, 44)

        val digestA1 = Sha256Hasher.hash(payloadA1)
        val digestA2 = Sha256Hasher.hash(ByteArrayInputStream(payloadA2), bufferSize = 3)
        val digestB = Sha256Hasher.hash(payloadB)

        assertEquals(64, digestA1.length)
        assertEquals(digestA1, digestA2)
        assertNotEquals(digestA1, digestB)

        val items = listOf(
            "a1" to payloadA1,
            "a2" to payloadA2,
            "b" to payloadB,
            "unique" to uniqueSizePayload,
        )
        var hashedUniqueItem = false
        val buckets = Sha256Hasher.findExactDuplicateBuckets(
            items = items,
            sizeSelector = { (_, bytes) -> bytes.size.toLong() },
            hashProvider = { (id, bytes) ->
                if (id == "unique") hashedUniqueItem = true
                Sha256Hasher.hash(bytes)
            },
        )

        assertFalse("Singleton size items should be skipped before hashing", hashedUniqueItem)
        assertEquals(1, buckets.size)
        val dupIds = buckets.getValue(digestA1).map { it.first }
        assertEquals(listOf("a1", "a2"), dupIds)
    }

    @Test
    fun dHashCalculator_identicalZero_similarLow_differentHigh() {
        val width = 36
        val height = 32

        val rising = createHorizontalGradient(width, height, inverted = false)
        val slightlyPerturbed = createHorizontalGradient(width, height, inverted = false) { x, y, v ->
            // Perturb only a small patch on the top-left so overall horizontal structure stays aligned.
            if (x < 4 && y < 4) (v + 0.08f).coerceIn(0f, 1f) else v
        }
        val falling = createHorizontalGradient(width, height, inverted = true)

        val hashRising = DHashCalculator.compute(rising)
        val hashRisingCopy = DHashCalculator.compute(rising.copy(luma = rising.luma.copyOf()))
        val hashSimilar = DHashCalculator.compute(slightlyPerturbed)
        val hashFalling = DHashCalculator.compute(falling)

        assertEquals(0, DHashCalculator.hammingDistance(hashRising, hashRisingCopy))

        val similarDistance = DHashCalculator.hammingDistance(hashRising, hashSimilar)
        val differentDistance = DHashCalculator.hammingDistance(hashRising, hashFalling)

        assertTrue("Expected low Hamming distance for similar image, was $similarDistance", similarDistance <= 8)
        assertTrue(
            "Expected high Hamming distance for inverted gradient, was $differentDistance",
            differentDistance >= 48,
        )
    }

    @Test
    fun photoGrouper_collapsesExactAndClustersNearDuplicates_leavesUnrelatedInMisc() {
        val grouper = PhotoGrouper()

        val burstThumbA = createHorizontalGradient(16, 16, inverted = false)
        val burstThumbB = createHorizontalGradient(16, 16, inverted = false) { x, y, v ->
            if (x == 0 && y == 0) (v + 0.02f).coerceIn(0f, 1f) else v
        }
        val unrelatedThumb = createHorizontalGradient(16, 16, inverted = true)

        val burstHash = DHashCalculator.compute(burstThumbA)
        val burstHashSlightlyShifted = burstHash xor 0b11L // Hamming distance = 2
        val unrelatedHash = DHashCalculator.compute(unrelatedThumb)

        val candidates = listOf(
            PhotoCandidate(
                photoId = 10L,
                contentHash = "sha256_exact_pair",
                sizeBytes = 2_000_000L,
                dHash = burstHash,
                dateTakenMillis = 200L,
            ),
            PhotoCandidate(
                photoId = 5L,
                contentHash = "sha256_exact_pair",
                sizeBytes = 2_000_000L,
                dHash = burstHash,
                dateTakenMillis = 100L,
            ),
            PhotoCandidate(
                photoId = 20L,
                contentHash = "sha256_burst_1",
                sizeBytes = 2_100_000L,
                dHash = burstHash,
                dateTakenMillis = 300L,
                lumaThumbnail = burstThumbA,
            ),
            PhotoCandidate(
                photoId = 21L,
                contentHash = "sha256_burst_2",
                sizeBytes = 2_150_000L,
                dHash = burstHashSlightlyShifted,
                dateTakenMillis = 310L,
                lumaThumbnail = burstThumbB,
            ),
            PhotoCandidate(
                photoId = 30L,
                contentHash = "sha256_unrelated",
                sizeBytes = 1_800_000L,
                dHash = unrelatedHash,
                dateTakenMillis = 400L,
                lumaThumbnail = unrelatedThumb,
            ),
            PhotoCandidate(
                photoId = 31L,
                contentHash = null,
                sizeBytes = 1_500_000L,
                dHash = null,
                dateTakenMillis = 500L,
            ),
        )

        val outcome = grouper.group(candidates)

        assertEquals(1, outcome.exactDuplicateGroups.size)
        val exactGroup = outcome.exactDuplicateGroups.single()
        assertEquals(GroupKind.EXACT_DUPLICATE, exactGroup.kind)
        assertEquals(listOf(5L, 10L), exactGroup.photoIds)
        assertEquals(5L, exactGroup.representativePhotoId)

        assertEquals(1, outcome.nearDuplicateGroups.size)
        val nearGroup = outcome.nearDuplicateGroups.single()
        assertEquals(GroupKind.NEAR_DUPLICATE, nearGroup.kind)
        assertEquals(listOf(20L, 21L), nearGroup.photoIds)

        val misc = outcome.miscGroup
        assertNotNull(misc)
        assertEquals(GroupKind.MISC, misc!!.kind)
        assertEquals(listOf(30L, 31L), misc.photoIds)
    }

    @Test
    fun photoGrouper_respectsEmbeddingVetoProvider() {
        val thumb = createHorizontalGradient(16, 16, inverted = false)
        val hash = DHashCalculator.compute(thumb)
        val vetoingGrouper = PhotoGrouper(
            embeddingVetoProvider = EmbeddingVetoProvider { a, b ->
                val veto = (a.photoId == 1L && b.photoId == 2L) || (a.photoId == 2L && b.photoId == 1L)
                EmbeddingVetoDecision(veto = veto, similarityScore = if (veto) 0.25f else 0.95f)
            },
        )

        val outcome = vetoingGrouper.group(
            listOf(
                PhotoCandidate(photoId = 1L, sizeBytes = 1000L, dHash = hash, lumaThumbnail = thumb),
                PhotoCandidate(photoId = 2L, sizeBytes = 1100L, dHash = hash, lumaThumbnail = thumb),
            ),
        )

        assertTrue(outcome.nearDuplicateGroups.isEmpty())
        assertEquals(listOf(1L, 2L), outcome.miscGroup?.photoIds)
    }

    @Test
    fun photoQualityAnalyzerAndBestShotRanker_sharpBeatsBlurryAndDarkNoisy() {
        val sharpImage = createSyntheticSharpWellExposedImage(64, 64)
        val blurryImage = createSyntheticBlurryImage(64, 64)
        val darkNoisyImage = createSyntheticDarkNoisyImage(64, 64)

        val sharpMetrics = PhotoQualityAnalyzer.analyze(sharpImage)
        val blurryMetrics = PhotoQualityAnalyzer.analyze(blurryImage)
        val darkNoisyMetrics = PhotoQualityAnalyzer.analyze(darkNoisyImage)

        assertTrue(
            "Sharp image (${sharpMetrics.sharpness}) should beat blurry (${blurryMetrics.sharpness})",
            sharpMetrics.sharpness > blurryMetrics.sharpness,
        )
        assertTrue(
            "Sharp image exposure (${sharpMetrics.exposure}) should beat dark noisy (${darkNoisyMetrics.exposure})",
            sharpMetrics.exposure > darkNoisyMetrics.exposure,
        )
        assertTrue(
            "Clean sharp image noise score (${sharpMetrics.noise}) should beat noisy (${darkNoisyMetrics.noise})",
            sharpMetrics.noise > darkNoisyMetrics.noise,
        )

        val ranker = BestShotRanker()
        val decision = ranker.rank(
            listOf(
                RankablePhoto(
                    photoId = 1L,
                    sharpness = blurryMetrics.sharpness,
                    exposure = blurryMetrics.exposure,
                    noise = blurryMetrics.noise,
                    sizeBytes = 2_000_000L,
                ),
                RankablePhoto(
                    photoId = 2L,
                    sharpness = sharpMetrics.sharpness,
                    exposure = sharpMetrics.exposure,
                    noise = sharpMetrics.noise,
                    sizeBytes = 2_100_000L,
                ),
                RankablePhoto(
                    photoId = 3L,
                    sharpness = darkNoisyMetrics.sharpness,
                    exposure = darkNoisyMetrics.exposure,
                    noise = darkNoisyMetrics.noise,
                    sizeBytes = 1_900_000L,
                ),
            ),
        )

        assertEquals(2L, decision.recommendedKeepPhotoId)
        assertFalse(decision.allFailedGates)
        assertTrue(decision.selectionReason.isNotBlank())
        assertTrue(decision.rankedCandidates.first().isKeeper)
    }

    @Test
    fun bestShotRanker_handlesCloseCalls_unclassifiableFaces_andAllGatedFallback() {
        val ranker = BestShotRanker()

        // Close call: two high-scoring candidates within closeCallEpsilon (0.03) and tie deadband.
        val closeCallDecision = ranker.rank(
            listOf(
                RankablePhoto(
                    photoId = 100L,
                    sharpness = 0.82f,
                    exposure = 0.80f,
                    noise = 0.85f,
                    sizeBytes = 2_000_000L,
                ),
                RankablePhoto(
                    photoId = 101L,
                    sharpness = 0.83f,
                    exposure = 0.79f,
                    noise = 0.85f,
                    faceCount = 1,
                    eyeScore = null,
                    hasUnclassifiableFaces = true,
                    sizeBytes = 2_200_000L,
                ),
            ),
        )

        assertEquals(101L, closeCallDecision.recommendedKeepPhotoId)
        assertTrue(closeCallDecision.isCloseCall)
        assertFalse(closeCallDecision.allFailedGates)
        assertTrue(closeCallDecision.selectionReason.startsWith("Close call"))
        val unclassifiableCandidate = closeCallDecision.rankedCandidates.first { it.photoId == 101L }
        assertTrue(unclassifiableCandidate.passedGates)
        assertTrue((unclassifiableCandidate.gateFlags and GateFlags.EYES_UNKNOWN) != 0)

        // All-gated fallback: every candidate fails quality gates, least-bad must still be chosen.
        val fallbackDecision = ranker.rank(
            listOf(
                RankablePhoto(
                    photoId = 200L,
                    sharpness = 0.10f,
                    exposure = 0.12f,
                    noise = 0.10f,
                    sizeBytes = 1_500_000L,
                ),
                RankablePhoto(
                    photoId = 201L,
                    sharpness = 0.20f,
                    exposure = 0.45f,
                    noise = 0.50f,
                    sizeBytes = 1_800_000L,
                ),
            ),
        )

        assertEquals(201L, fallbackDecision.recommendedKeepPhotoId)
        assertTrue(fallbackDecision.allFailedGates)
        assertTrue(fallbackDecision.selectionReason.isNotBlank())
        assertTrue(fallbackDecision.selectionReason.contains("failed", ignoreCase = true))
        assertTrue(fallbackDecision.rankedCandidates.first().isKeeper)
        assertEquals(201L, fallbackDecision.rankedCandidates.first().photoId)
    }

    private fun createHorizontalGradient(
        width: Int,
        height: Int,
        inverted: Boolean,
        transform: (x: Int, y: Int, value: Float) -> Float = { _, _, v -> v },
    ): LumaImage {
        val luma = FloatArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val base = if (width > 1) x.toFloat() / (width - 1).toFloat() else 0.5f
                val raw = if (inverted) 1f - base else base
                luma[y * width + x] = transform(x, y, raw)
            }
        }
        return LumaImage(width = width, height = height, luma = luma)
    }

    private fun createSyntheticSharpWellExposedImage(width: Int, height: Int): LumaImage {
        val luma = FloatArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                // Smooth midtone regions + crisp high-contrast geometric rectangles for strong edges.
                val inBox = (x in 16 until 48) && (y in 16 until 48)
                val inInnerStripe = (x in 24 until 40) && ((y / 4) % 2 == 0)
                luma[y * width + x] = when {
                    inInnerStripe -> 0.82f
                    inBox -> 0.22f
                    else -> 0.48f
                }
            }
        }
        return LumaImage(width = width, height = height, luma = luma)
    }

    private fun createSyntheticBlurryImage(width: Int, height: Int): LumaImage {
        val luma = FloatArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                // Very gentle smooth cosine/ramp transition with minimal per-pixel gradient.
                val nx = x.toFloat() / width.toFloat()
                val ny = y.toFloat() / height.toFloat()
                luma[y * width + x] = 0.44f + 0.04f * nx + 0.04f * ny
            }
        }
        return LumaImage(width = width, height = height, luma = luma)
    }

    private fun createSyntheticDarkNoisyImage(width: Int, height: Int): LumaImage {
        val luma = FloatArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                // Crushed dark background + high-frequency grain across patches.
                val checker = if (((x + y) % 2) == 0) 0.07f else -0.07f
                val base = if (y < height / 2) 0.01f else 0.09f
                luma[y * width + x] = (base + checker).coerceIn(0f, 1f)
            }
        }
        return LumaImage(width = width, height = height, luma = luma)
    }
}
