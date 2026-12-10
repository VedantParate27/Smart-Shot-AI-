package com.smartshot.ai.analysis.quality

import com.smartshot.ai.analysis.model.LumaImage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Normalized `0.0..1.0` visual quality scores for a single image (higher is better on all axes).
 */
data class QualityMetrics(
    val sharpness: Float,
    val exposure: Float,
    val noise: Float,
)

/**
 * Pure-Kotlin image quality evaluator computing noise-aware sharpness, exposure balance, and
 * flat-patch noise cleanliness from a [LumaImage] with zero Android framework dependencies.
 */
object PhotoQualityAnalyzer {

    private const val PATCH_SIZE: Int = 8
    private const val MIN_PATCH_SIZE: Int = 4
    private const val MAX_EXPECTED_NOISE: Float = 0.08f
    private const val NOISE_FLOOR_MULTIPLIER: Float = 1.75f
    private const val SHARP_HALF_SATURATION: Float = 0.06f

    /**
     * Evaluates normalized `0.0..1.0` [QualityMetrics] from a [LumaImage].
     */
    fun analyze(image: LumaImage): QualityMetrics {
        if (image.width < 3 || image.height < 3) {
            return QualityMetrics(sharpness = 0f, exposure = computeExposure(image), noise = 1f)
        }

        val estimatedNoise = estimateFlatPatchNoise(image)
        val noiseScore = (1f - (estimatedNoise / MAX_EXPECTED_NOISE)).coerceIn(0f, 1f)
        val sharpnessScore = computeNoiseAwareSharpness(image, estimatedNoise)
        val exposureScore = computeExposure(image)

        return QualityMetrics(
            sharpness = sharpnessScore,
            exposure = exposureScore,
            noise = noiseScore,
        )
    }

    /**
     * Convenience entry point converting packed ARGB `0xAARRGGBB` pixels to [LumaImage] first.
     */
    fun analyzeArgb(width: Int, height: Int, argbPixels: IntArray): QualityMetrics {
        return analyze(LumaImage.fromArgbPixels(width, height, argbPixels))
    }

    /**
     * Estimates sensor/compression grain using the flattest 25% of non-clipped patches so
     * genuine texture/edges are not mistaken for noise.
     */
    private fun estimateFlatPatchNoise(image: LumaImage): Float {
        val w = image.width
        val h = image.height
        val luma = image.luma
        val tileSize = if (w >= PATCH_SIZE * 2 && h >= PATCH_SIZE * 2) PATCH_SIZE else MIN_PATCH_SIZE

        data class PatchStat(val gradMean: Float, val highPassMean: Float)

        val allPatches = mutableListOf<PatchStat>()
        val nonClippedPatches = mutableListOf<PatchStat>()

        var yStart = 1
        while (yStart < h - 1) {
            val yEnd = min(yStart + tileSize, h - 1)
            var xStart = 1
            while (xStart < w - 1) {
                val xEnd = min(xStart + tileSize, w - 1)

                var lumaSum = 0f
                var gradSum = 0f
                var highPassSum = 0f
                var count = 0

                for (y in yStart until yEnd) {
                    val row = y * w
                    val rowUp = (y - 1) * w
                    val rowDown = (y + 1) * w
                    for (x in xStart until xEnd) {
                        val c = luma[row + x]
                        val l = luma[row + x - 1]
                        val r = luma[row + x + 1]
                        val t = luma[rowUp + x]
                        val b = luma[rowDown + x]

                        lumaSum += c
                        gradSum += (abs(r - l) + abs(b - t)) * 0.5f
                        highPassSum += abs(4f * c - l - r - t - b) * 0.25f
                        count++
                    }
                }

                if (count > 0) {
                    val meanLuma = lumaSum / count
                    val stat = PatchStat(
                        gradMean = gradSum / count,
                        highPassMean = highPassSum / count,
                    )
                    allPatches += stat
                    if (meanLuma in 0.03f..0.97f) {
                        nonClippedPatches += stat
                    }
                }

                xStart += tileSize
            }
            yStart += tileSize
        }

        val source = if (nonClippedPatches.isNotEmpty()) nonClippedPatches else allPatches
        if (source.isEmpty()) return 0f

        val sortedByFlatness = source.sortedBy { it.gradMean }
        val flatCount = max(1, sortedByFlatness.size / 4)
        var residualSum = 0f
        for (i in 0 until flatCount) {
            residualSum += sortedByFlatness[i].highPassMean
        }
        return residualSum / flatCount.toFloat()
    }

    /**
     * Measures noise-thresholded edge energy across the top 15% sharpest interior blocks so
     * noisy/grainy soft photos cannot outscore genuinely crisp photos.
     */
    private fun computeNoiseAwareSharpness(image: LumaImage, estimatedNoise: Float): Float {
        val w = image.width
        val h = image.height
        val luma = image.luma
        val noiseFloor = estimatedNoise * NOISE_FLOOR_MULTIPLIER
        val tileSize = if (w >= PATCH_SIZE * 2 && h >= PATCH_SIZE * 2) PATCH_SIZE else MIN_PATCH_SIZE

        val blockEnergies = mutableListOf<Float>()
        var yStart = 1
        while (yStart < h - 1) {
            val yEnd = min(yStart + tileSize, h - 1)
            var xStart = 1
            while (xStart < w - 1) {
                val xEnd = min(xStart + tileSize, w - 1)

                var energySum = 0f
                var count = 0
                for (y in yStart until yEnd) {
                    val row = y * w
                    val rowUp = (y - 1) * w
                    val rowDown = (y + 1) * w
                    for (x in xStart until xEnd) {
                        val gx = (luma[row + x + 1] - luma[row + x - 1]) * 0.5f
                        val gy = (luma[rowDown + x] - luma[rowUp + x]) * 0.5f
                        val mag = sqrt(gx * gx + gy * gy)
                        val net = max(0f, mag - noiseFloor)
                        energySum += net
                        count++
                    }
                }
                if (count > 0) {
                    blockEnergies += (energySum / count.toFloat())
                }
                xStart += tileSize
            }
            yStart += tileSize
        }

        if (blockEnergies.isEmpty()) return 0f

        blockEnergies.sortDescending()
        val topCount = max(1, (blockEnergies.size * 0.15f).toInt())
        var topSum = 0f
        for (i in 0 until topCount) {
            topSum += blockEnergies[i]
        }
        val strongEdgeEnergy = topSum / topCount.toFloat()

        return if (strongEdgeEnergy <= 0f) {
            0f
        } else {
            (strongEdgeEnergy / (strongEdgeEnergy + SHARP_HALF_SATURATION)).coerceIn(0f, 1f)
        }
    }

    /**
     * Penalizes clipped highlights (`>= 0.98`) and crushed shadows (`<= 0.02`) alongside severe
     * tonal imbalance.
     */
    private fun computeExposure(image: LumaImage): Float {
        val luma = image.luma
        if (luma.isEmpty()) return 0f

        var sum = 0.0
        var clippedCount = 0
        var crushedCount = 0

        for (value in luma) {
            sum += value
            if (value >= 0.98f) clippedCount++
            if (value <= 0.02f) crushedCount++
        }

        val total = luma.size.toFloat()
        val meanLuma = (sum / total).toFloat()
        val clippedFraction = clippedCount / total
        val crushedFraction = crushedCount / total

        val midtoneBalance = 1f - (abs(meanLuma - 0.48f) / 0.48f).pow(1.4f) * 0.55f
        val clippingPenalty = (clippedFraction * 2.2f).coerceIn(0f, 0.65f)
        val crushingPenalty = (crushedFraction * 2.2f).coerceIn(0f, 0.65f)

        return (midtoneBalance - clippingPenalty - crushingPenalty).coerceIn(0f, 1f)
    }
}
