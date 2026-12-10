package com.smartshot.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Represents one offline photo-analysis session initiated from the Photo Picker or Share Sheet.
 */
@Entity(tableName = "analysis_session")
data class AnalysisSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val sessionId: Long = 0L,
    val createdAtMillis: Long,
    val inputSource: SessionInputSource,
    val imageCount: Int,
    val status: SessionStatus = SessionStatus.CREATED,
)
