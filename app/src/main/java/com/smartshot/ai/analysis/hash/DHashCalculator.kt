package com.smartshot.ai.analysis.hash

import com.smartshot.ai.analysis.model.LumaImage

/**
 * Pure-Kotlin 64-bit difference hash (`dHash`) calculator and Hamming distance helper.
 *
 * Samples an image down to a `9 x 8` grayscale/luma grid and sets each bit `(y * 8 + x)` when
 * `luma(x, y) > luma(x + 1, y)`.
 */
object DHashCalculator {

    const val GRID_WIDTH: Int = 9
    const val GRID_HEIGHT: Int = 8
    const val HASH_BITS: Int = 64

    /**
     * Computes a 64-bit `dHash` from any [LumaImage] by resampling it to `9 x 8`.
     */
    fun compute(image: LumaImage): Long {
        val grid = if (image.width == GRID_WIDTH && image.height == GRID_HEIGHT) {
            image
        } else {
            image.resample(GRID_WIDTH, GRID_HEIGHT)
        }
        return computeFromGrid9x8(grid.luma)
    }

    /**
     * Computes a 64-bit `dHash` directly from a row-major `9 x 8` (72-element) luma buffer.
     */
    fun computeFromGrid9x8(luma9x8: FloatArray): Long {
        require(luma9x8.size == GRID_WIDTH * GRID_HEIGHT) {
            "Expected ${GRID_WIDTH * GRID_HEIGHT} luma values for 9x8 dHash grid, got ${luma9x8.size}"
        }

        var hash = 0L
        for (y in 0 until GRID_HEIGHT) {
            val rowOffset = y * GRID_WIDTH
            for (x in 0 until GRID_HEIGHT) {
                if (luma9x8[rowOffset + x] > luma9x8[rowOffset + x + 1]) {
                    val bitIndex = y * GRID_HEIGHT + x
                    hash = hash or (1L shl bitIndex)
                }
            }
        }
        return hash
    }

    /**
     * Convenience helper computing a 64-bit `dHash` from an ARGB `0xAARRGGBB` pixel buffer.
     */
    fun computeFromArgb(width: Int, height: Int, argbPixels: IntArray): Long {
        return compute(LumaImage.fromArgbPixels(width, height, argbPixels))
    }

    /**
     * Returns the Hamming bit distance (`0..64`) between two 64-bit `dHash` values.
     */
    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * Returns normalized similarity (`0.0f..1.0f`) derived from `1 - hammingDistance / 64`.
     */
    fun normalizedSimilarity(a: Long, b: Long): Float =
        1f - (hammingDistance(a, b).toFloat() / HASH_BITS.toFloat())
}
