package com.smartshot.ai.analysis.decode

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.max

/**
 * Decodes image [Uri]s from [ContentResolver] into bounded [Bitmap]s (~1024 px on the long side),
 * applying EXIF orientation transforms and isolating [OutOfMemoryError] per image.
 *
 * Privacy guarantee: streams directly from [ContentResolver] without copying raw image bytes to
 * disk or retaining raw byte buffers / OCR text.
 */
class SafeBitmapDecoder(
    private val contentResolver: ContentResolver,
) {

    sealed interface DecodeResult {
        data class Success(
            val bitmap: Bitmap,
            val originalWidth: Int,
            val originalHeight: Int,
            val sampleSize: Int,
            val exifOrientation: Int,
        ) : DecodeResult

        data class Failure(
            val reason: FailureReason,
            val detail: String? = null,
        ) : DecodeResult
    }

    enum class FailureReason {
        EMPTY_OR_INVALID_STREAM,
        UNSUPPORTED_OR_CORRUPT_IMAGE,
        SECURITY_EXCEPTION,
        IO_ERROR,
        OUT_OF_MEMORY,
        UNKNOWN_ERROR,
    }

    /**
     * Decodes [uri] into a bounded [Bitmap] whose longest side does not exceed [maxLongSidePx].
     */
    suspend fun decode(
        uri: Uri,
        maxLongSidePx: Int = DEFAULT_MAX_LONG_SIDE_PX,
    ): DecodeResult = withContext(Dispatchers.IO) {
        val targetMax = maxLongSidePx.coerceAtLeast(MIN_LONG_SIDE_PX)
        var decoded: Bitmap? = null

        try {
            val exifOrientation = readExifOrientation(uri)

            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            val boundsStream = contentResolver.openInputStream(uri)
                ?: return@withContext DecodeResult.Failure(
                    reason = FailureReason.EMPTY_OR_INVALID_STREAM,
                    detail = "openInputStream returned null during bounds pass for $uri",
                )
            boundsStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            val rawWidth = boundsOptions.outWidth
            val rawHeight = boundsOptions.outHeight
            if (rawWidth <= 0 || rawHeight <= 0) {
                return@withContext DecodeResult.Failure(
                    reason = FailureReason.UNSUPPORTED_OR_CORRUPT_IMAGE,
                    detail = "Invalid bounds (${rawWidth}x$rawHeight) for $uri",
                )
            }

            val sampleSize = calculateInSampleSize(
                rawWidth = rawWidth,
                rawHeight = rawHeight,
                maxLongSidePx = targetMax,
            )

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decodeStream = contentResolver.openInputStream(uri)
                ?: return@withContext DecodeResult.Failure(
                    reason = FailureReason.EMPTY_OR_INVALID_STREAM,
                    detail = "openInputStream returned null during pixel pass for $uri",
                )
            decoded = decodeStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext DecodeResult.Failure(
                reason = FailureReason.UNSUPPORTED_OR_CORRUPT_IMAGE,
                detail = "BitmapFactory.decodeStream returned null for $uri",
            )

            val finalBitmap = applyExifAndBound(
                source = decoded,
                exifOrientation = exifOrientation,
                maxLongSidePx = targetMax,
            )
            if (finalBitmap !== decoded) {
                decoded.recycle()
                decoded = null
            }

            DecodeResult.Success(
                bitmap = finalBitmap,
                originalWidth = rawWidth,
                originalHeight = rawHeight,
                sampleSize = sampleSize,
                exifOrientation = exifOrientation,
            )
        } catch (oom: OutOfMemoryError) {
            decoded?.recycle()
            DecodeResult.Failure(
                reason = FailureReason.OUT_OF_MEMORY,
                detail = oom.message ?: "OutOfMemoryError decoding $uri",
            )
        } catch (se: SecurityException) {
            decoded?.recycle()
            DecodeResult.Failure(
                reason = FailureReason.SECURITY_EXCEPTION,
                detail = se.message ?: "SecurityException reading $uri",
            )
        } catch (ioe: IOException) {
            decoded?.recycle()
            DecodeResult.Failure(
                reason = FailureReason.IO_ERROR,
                detail = ioe.message ?: "IOException reading $uri",
            )
        } catch (ce: CancellationException) {
            decoded?.recycle()
            throw ce
        } catch (t: Throwable) {
            decoded?.recycle()
            DecodeResult.Failure(
                reason = FailureReason.UNKNOWN_ERROR,
                detail = "${t::class.java.simpleName}: ${t.message}",
            )
        }
    }

    private fun readExifOrientation(uri: Uri): Int {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            // Formats without EXIF headers (or streams that don't expose EXIF) fall back to normal.
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxLongSidePx: Int,
    ): Int {
        val longSide = max(rawWidth, rawHeight)
        var sampleSize = 1
        while (longSide / sampleSize > maxLongSidePx) {
            sampleSize *= 2
        }
        return sampleSize.coerceAtLeast(1)
    }

    private fun applyExifAndBound(
        source: Bitmap,
        exifOrientation: Int,
        maxLongSidePx: Int,
    ): Bitmap {
        val matrix = Matrix()
        when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }

        val longSide = max(source.width, source.height)
        if (longSide > maxLongSidePx) {
            val scale = maxLongSidePx.toFloat() / longSide.toFloat()
            matrix.postScale(scale, scale)
        }

        if (matrix.isIdentity) {
            return source
        }

        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    companion object {
        const val DEFAULT_MAX_LONG_SIDE_PX: Int = 1024
        private const val MIN_LONG_SIDE_PX: Int = 64

        fun exifOrientationName(orientation: Int): String = when (orientation) {
            ExifInterface.ORIENTATION_NORMAL -> "NORMAL"
            ExifInterface.ORIENTATION_ROTATE_90 -> "ROTATE_90"
            ExifInterface.ORIENTATION_ROTATE_180 -> "ROTATE_180"
            ExifInterface.ORIENTATION_ROTATE_270 -> "ROTATE_270"
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> "FLIP_H"
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> "FLIP_V"
            ExifInterface.ORIENTATION_TRANSPOSE -> "TRANSPOSE"
            ExifInterface.ORIENTATION_TRANSVERSE -> "TRANSVERSE"
            ExifInterface.ORIENTATION_UNDEFINED -> "UNDEFINED"
            else -> "OTHER($orientation)"
        }
    }
}
