package com.smartshot.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smartshot.ai.data.local.entity.AnalysisSessionEntity
import com.smartshot.ai.data.local.entity.SessionStatus
import kotlinx.coroutines.flow.Flow

/**
 * DAO for managing [AnalysisSessionEntity] records.
 */
@Dao
interface AnalysisSessionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: AnalysisSessionEntity): Long

    @Query("SELECT * FROM analysis_session WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getById(sessionId: Long): AnalysisSessionEntity?

    @Query("SELECT * FROM analysis_session WHERE sessionId = :sessionId LIMIT 1")
    fun observeById(sessionId: Long): Flow<AnalysisSessionEntity?>

    @Query("SELECT * FROM analysis_session ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<AnalysisSessionEntity>>

    @Query("UPDATE analysis_session SET status = :status WHERE sessionId = :sessionId")
    suspend fun updateStatus(sessionId: Long, status: SessionStatus): Int

    @Query("UPDATE analysis_session SET imageCount = :imageCount WHERE sessionId = :sessionId")
    suspend fun updateImageCount(sessionId: Long, imageCount: Int): Int

    @Query("DELETE FROM analysis_session WHERE sessionId = :sessionId")
    suspend fun deleteById(sessionId: Long): Int

    @Query("DELETE FROM analysis_session")
    suspend fun deleteAll(): Int
}
