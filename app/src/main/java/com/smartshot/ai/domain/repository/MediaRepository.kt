package com.parthmore.smartshotai.domain.repository

import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.SimilarityCluster
import kotlinx.coroutines.flow.Flow

/**
 * Contract for accessing device photos, cached scan results, and safe deletion operations.
 *
 * Implemented in the `data` layer by combining Android MediaStore and the local Room database.
 */
interface MediaRepository {

    /**
     * Streams all indexed photos from the local cache.
     */
    fun observePhotos(): Flow<List<PhotoItem>>

    /**
     * Streams detected duplicate and near-duplicate photo clusters.
     */
    fun observeSimilarityClusters(): Flow<List<SimilarityCluster>>

    /**
     * Queries MediaStore for the latest on-device photos and syncs them to local storage.
     *
     * @return Total number of photos indexed during the scan.
     */
    suspend fun scanDevicePhotos(): Int

    /**
     * Retrieves a single [PhotoItem] by its MediaStore ID, or `null` if not found.
     */
    suspend fun getPhotoById(photoId: Long): PhotoItem?

    /**
     * Requests deletion or trashing of the specified photo IDs.
     *
     * TODO(Phase 5): Return a typed result that can surface Android 11+ (API 30+)
     *  `IntentSender` confirmation requests to the UI for scoped storage deletion.
     */
    suspend fun deletePhotos(photoIds: Collection<Long>): Int
}
