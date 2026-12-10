package com.smartshot.ai.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Represents a cluster of exact duplicates, near-duplicate bursts, or unmatched miscellaneous
 * photos within an [AnalysisSessionEntity].
 */
@Entity(
    tableName = "photo_group",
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
    ],
)
data class PhotoGroupEntity(
    @PrimaryKey(autoGenerate = true)
    val groupId: Long = 0L,
    val sessionId: Long,
    val kind: PhotoGroupKind,
    val recommendedKeepPhotoId: Long? = null,
    val selectionReason: String,
    val isCloseCall: Boolean = false,
    val reclaimableBytes: Long = 0L,
    val status: GroupReviewStatus = GroupReviewStatus.UNREVIEWED,
)
