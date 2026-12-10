package com.smartshot.ai.analysis.grouping

import com.smartshot.ai.analysis.model.LumaImage

/**
 * Pure-Kotlin photo descriptor consumed by [PhotoGrouper].
 */
data class PhotoCandidate(
    val photoId: Long,
    val contentHash: String? = null,
    val sizeBytes: Long,
    val dHash: Long? = null,
    val dateTakenMillis: Long? = null,
    val width: Int = 0,
    val height: Int = 0,
    val lumaThumbnail: LumaImage? = null,
)
