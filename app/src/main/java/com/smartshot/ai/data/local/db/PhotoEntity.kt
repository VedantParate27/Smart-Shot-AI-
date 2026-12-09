package com.parthmore.smartshotai.data.local.db

/**
 * Local Room entity representing an indexed on-device photo and its cached analysis metadata.
 *
 * TODO(Phase 1): Annotate with `@Entity(tableName = "photos")` and add `@PrimaryKey` on [id]
 *  plus indices on `dateTakenMillis` and `perceptualHash` once Room annotations are enabled.
 * TODO(Phase 2): Store perceptual hash (`pHash`/`dHash`) and cluster assignment ID.
 * TODO(Phase 3): Store cached sharpness, exposure, and face quality metrics from OpenCV / ML Kit.
 */
data class PhotoEntity(
    val id: Long,
    val contentUri: String,
    val displayName: String,
    val bucketName: String?,
    val dateTakenMillis: Long,
    val dateModifiedSeconds: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    // TODO(Phase 2): val perceptualHash: Long? = null,
    // TODO(Phase 2): val clusterId: String? = null,
    // TODO(Phase 3): val sharpnessScore: Float? = null,
    // TODO(Phase 3): val isBlurry: Boolean = false,
    // TODO(Phase 4): val faceQualityScore: Float? = null,
)
