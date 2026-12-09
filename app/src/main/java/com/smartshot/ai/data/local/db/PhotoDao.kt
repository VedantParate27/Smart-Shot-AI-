package com.parthmore.smartshotai.data.local.db

import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for reading and updating cached photo scan records in Room.
 *
 * TODO(Phase 1): Annotate with `@Dao` and bind `@Query`, `@Upsert`, and `@Delete` annotations
 *  to the `photos` table.
 * TODO(Phase 2): Add queries for grouping photos by `clusterId` and fetching unhashed items.
 */
interface PhotoDao {

    // TODO(Phase 1): @Query("SELECT * FROM photos ORDER BY dateTakenMillis DESC")
    fun observeAllPhotos(): Flow<List<PhotoEntity>>

    // TODO(Phase 1): @Query("SELECT * FROM photos WHERE id = :photoId LIMIT 1")
    suspend fun getPhotoById(photoId: Long): PhotoEntity?

    // TODO(Phase 1): @Upsert
    suspend fun upsertPhotos(photos: List<PhotoEntity>)

    // TODO(Phase 1): @Query("DELETE FROM photos WHERE id IN (:photoIds)")
    suspend fun deleteByIds(photoIds: Collection<Long>): Int
}
