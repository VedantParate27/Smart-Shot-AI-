package com.smartshot.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.smartshot.ai.data.local.entity.PhotoAnalysisStatus
import com.smartshot.ai.data.local.entity.PhotoEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for reading, persisting, and updating analyzed [PhotoEntity] rows.
 */
@Dao
interface PhotoDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(photos: List<PhotoEntity>): List<Long>

    @Upsert
    suspend fun upsertAll(photos: List<PhotoEntity>)

    @Query("SELECT * FROM photo WHERE photoId = :photoId LIMIT 1")
    suspend fun getById(photoId: Long): PhotoEntity?

    @Query("SELECT * FROM photo WHERE sessionId = :sessionId ORDER BY photoId ASC")
    suspend fun getBySession(sessionId: Long): List<PhotoEntity>

    @Query("SELECT * FROM photo WHERE sessionId = :sessionId ORDER BY photoId ASC")
    fun observeBySession(sessionId: Long): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photo ORDER BY dateTakenMillis DESC, photoId DESC")
    fun observeAllPhotos(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photo WHERE sessionId = :sessionId AND contentHash = :contentHash")
    suspend fun getByContentHash(sessionId: Long, contentHash: String): List<PhotoEntity>

    @Query(
        """
        UPDATE photo
        SET contentHash = :contentHash,
            dHash = :dHash,
            sharpness = :sharpness,
            exposure = :exposure,
            noise = :noise,
            faceCount = :faceCount,
            eyeScore = :eyeScore,
            smileScore = :smileScore,
            gateFlags = :gateFlags,
            width = :width,
            height = :height,
            status = :status,
            failReason = :failReason,
            analysisVersion = :analysisVersion
        WHERE photoId = :photoId
        """,
    )
    suspend fun updateAnalysisResult(
        photoId: Long,
        contentHash: String?,
        dHash: Long?,
        sharpness: Float,
        exposure: Float,
        noise: Float,
        faceCount: Int?,
        eyeScore: Float?,
        smileScore: Float?,
        gateFlags: Int,
        width: Int,
        height: Int,
        status: PhotoAnalysisStatus,
        failReason: String?,
        analysisVersion: Int,
    ): Int

    @Query("UPDATE photo SET status = :status, failReason = :failReason WHERE photoId = :photoId")
    suspend fun updateStatus(photoId: Long, status: PhotoAnalysisStatus, failReason: String?): Int

    @Query("UPDATE photo SET contentHash = :contentHash, sizeBytes = :sizeBytes WHERE photoId = :photoId")
    suspend fun updateContentHashAndSize(photoId: Long, contentHash: String?, sizeBytes: Long): Int

    @Query("UPDATE photo SET gateFlags = :gateFlags WHERE photoId = :photoId")
    suspend fun updateGateFlags(photoId: Long, gateFlags: Int): Int

    @Query("DELETE FROM photo WHERE photoId IN (:photoIds)")
    suspend fun deleteByIds(photoIds: Collection<Long>): Int
}
