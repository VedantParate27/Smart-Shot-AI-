package com.smartshot.ai.analysis.model

/**
 * Pure-Kotlin normalized luma image (`0.0f..1.0f` row-major) with zero Android framework
 * dependencies, shared across perceptual hashing, grouping comparisons, and quality scoring.
 */
data class LumaImage(
    val width: Int,
    val height: Int,
    val luma: FloatArray,
) {
    init {
        require(width > 0) { "width must be positive, got $width" }
        require(height > 0) { "height must be positive, got $height" }
        require(luma.size == width * height) {
            "luma size (${luma.size}) must equal width * height (${width * height})"
        }
    }

    fun at(x: Int, y: Int): Float = luma[y * width + x]

    /**
     * Resamples this luma plane into [targetWidth] x [targetHeight] using area averaging when
     * shrinking or bilinear sampling when enlarging.
     */
    fun resample(targetWidth: Int, targetHeight: Int): LumaImage {
        require(targetWidth > 0 && targetHeight > 0) {
            "Target dimensions must be positive: ${targetWidth}x$targetHeight"
        }
        if (width == targetWidth && height == targetHeight) return this

        val out = FloatArray(targetWidth * targetHeight)
        val scaleX = width.toFloat() / targetWidth.toFloat()
        val scaleY = height.toFloat() / targetHeight.toFloat()

        for (ty in 0 until targetHeight) {
            val syStart = ty * scaleY
            val syEnd = (ty + 1) * scaleY
            val y0 = syStart.toInt().coerceIn(0, height - 1)
            val y1 = kotlin.math.ceil(syEnd.toDouble()).toInt().coerceIn(y0 + 1, height)

            for (tx in 0 until targetWidth) {
                val sxStart = tx * scaleX
                val sxEnd = (tx + 1) * scaleX
                val x0 = sxStart.toInt().coerceIn(0, width - 1)
                val x1 = kotlin.math.ceil(sxEnd.toDouble()).toInt().coerceIn(x0 + 1, width)

                var sum = 0f
                var count = 0
                for (sy in y0 until y1) {
                    val rowOffset = sy * width
                    for (sx in x0 until x1) {
                        sum += luma[rowOffset + sx]
                        count++
                    }
                }
                out[ty * targetWidth + tx] = if (count > 0) sum / count else 0f
            }
        }

        return LumaImage(width = targetWidth, height = targetHeight, luma = out)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LumaImage) return false
        return width == other.width && height == other.height && luma.contentEquals(other.luma)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + luma.contentHashCode()
        return result
    }

    companion object {
        /**
         * Converts packed ARGB `0xAARRGGBB` pixel values into a normalized [LumaImage] using
         * Rec. 601 luminance weights.
         */
        fun fromArgbPixels(width: Int, height: Int, argbPixels: IntArray): LumaImage {
            require(width > 0 && height > 0) { "Dimensions must be positive: ${width}x$height" }
            require(argbPixels.size == width * height) {
                "Pixel buffer length (${argbPixels.size}) must equal ${width * height}"
            }

            val luma = FloatArray(argbPixels.size)
            for (i in argbPixels.indices) {
                val px = argbPixels[i]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                luma[i] = ((0.299f * r + 0.587f * g + 0.114f * b) / 255f).coerceIn(0f, 1f)
            }
            return LumaImage(width = width, height = height, luma = luma)
        }
    }
}
