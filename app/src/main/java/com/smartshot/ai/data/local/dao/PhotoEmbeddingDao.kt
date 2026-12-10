package com.smartshot.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.smartshot.ai.data.local.entity.PhotoEmbeddingEntity

/**
 * DAO for optional ML feature embeddings stored in [PhotoEmbeddingEntity].
 */
@Dao
interface PhotoEmbeddingDao {

    @Upsert
    suspend fun upsert(embedding: PhotoEmbeddingEntity)

    @Upsert
    suspend fun upsertAll(embeddings: List<PhotoEmbeddingEntity>)

    @Query("SELECT * FROM photo_embedding WHERE photoId = :photoId AND modelVersion = :modelVersion LIMIT 1")
    suspend fun getForPhoto(photoId: Long, modelVersion: String): PhotoEmbeddingEntity?

    @Query(
        """
        SELECT pe.* FROM photo_embedding pe
        INNER JOIN photo p ON p.photoId = pe.photoId
        WHERE p.sessionId = :sessionId AND pe.modelVersion = :modelVersion
        """,
    )
    suspend fun getForSessionAndModel(sessionId: Long, modelVersion: String): List<PhotoEmbeddingEntity>

    @Query("DELETE FROM photo_embedding WHERE photoId = :photoId")
    suspend fun deleteForPhoto(photoId: Long): Int
}
