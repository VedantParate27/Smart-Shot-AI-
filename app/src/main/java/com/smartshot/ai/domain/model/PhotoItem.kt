package com.parthmore.smartshotai.domain.model

/**
 * Pure Kotlin domain representation of a photo stored on the device.
 *
 * Uses [contentUri] as a [String] to keep the domain layer decoupled from Android framework types.
 *
 * TODO(Phase 2): Add perceptual hash (pHash/dHash) and embedding metadata fields if needed for
 *  in-memory clustering previews.
 */
data class PhotoItem(
    val id: Long,
    val contentUri: String,
    val displayName: String,
    val bucketName: String? = null,
    val dateTakenMillis: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String = "image/jpeg",
    val qualityScore: QualityScore? = null,
)
