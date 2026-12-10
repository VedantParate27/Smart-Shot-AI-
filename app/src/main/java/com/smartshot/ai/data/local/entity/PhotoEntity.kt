package com.smartshot.ai.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity storing metadata, hashes, quality metrics, and gate results for a photo inside
 * an [AnalysisSessionEntity]. Does not store raw image bytes or OCR text.
 */
@Entity(
    tableName = "photo",
    foreignKeys = [
        ForeignKey(
            entity = AnalysisSessionEntity::class,
            parentColumns = ["sessionId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["contentHash"]),
    ],
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true)
    val photoId: Long = 0L,
    val sessionId: Long,
    val uriString: String,
    val contentHash: String? = null,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateTakenMillis: Long? = null,
    val mimeType: String,
    val dHash: Long? = null,
    val sharpness: Float = 0f,
    val exposure: Float = 0f,
    val noise: Float = 0f,
    val faceCount: Int? = null,
    val eyeScore: Float? = null,
    val smileScore: Float? = null,
    val gateFlags: Int = 0,
    val status: PhotoAnalysisStatus = PhotoAnalysisStatus.PENDING,
    val failReason: String? = null,
    val analysisVersion: Int = CURRENT_ANALYSIS_VERSION,
) {
    companion object {
        const val CURRENT_ANALYSIS_VERSION: Int = 1
    }
}
