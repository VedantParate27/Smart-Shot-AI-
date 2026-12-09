package com.parthmore.smartshotai.data.repository

import com.parthmore.smartshotai.data.local.db.PhotoDao
import com.parthmore.smartshotai.data.mediastore.MediaStoreDataSource
import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.SimilarityCluster
import com.parthmore.smartshotai.domain.repository.MediaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Offline-first implementation of [MediaRepository] coordinating [MediaStoreDataSource] and
 * local Room persistence via [PhotoDao].
 *
 * TODO(Phase 1): Inject dependencies via Hilt (`@Inject constructor`) and bind this class to
 *  [MediaRepository] in a `@Module` (`@Binds`).
 * TODO(Phase 1): Map between `PhotoEntity` and domain `PhotoItem` with dedicated mapper functions.
 * TODO(Phase 2): Persist and stream [SimilarityCluster] groupings from Room.
 */
class MediaRepositoryImpl(
    private val mediaStoreDataSource: MediaStoreDataSource,
    private val photoDao: PhotoDao? = null,
) : MediaRepository {

    // Temporary in-memory fallback until Room DAO wiring is enabled in Phase 1.
    private val cachedClusters = MutableStateFlow<List<SimilarityCluster>>(emptyList())

    override fun observePhotos(): Flow<List<PhotoItem>> {
        // TODO(Phase 1): Map `photoDao.observeAllPhotos()` entities to domain `PhotoItem` models.
        return flowOf(emptyList())
    }

    override fun observeSimilarityClusters(): Flow<List<SimilarityCluster>> {
        // TODO(Phase 2): Stream clustered results from Room instead of an empty StateFlow.
        return cachedClusters.asStateFlow()
    }

    override suspend fun scanDevicePhotos(): Int {
        val devicePhotos = mediaStoreDataSource.queryDevicePhotos()
        // TODO(Phase 1): Convert to PhotoEntity list, upsert via photoDao, and prune deleted IDs.
        return devicePhotos.size
    }

    override suspend fun getPhotoById(photoId: Long): PhotoItem? {
        // TODO(Phase 1): Query `photoDao.getPhotoById(photoId)` and map to domain `PhotoItem`.
        return null
    }

    override suspend fun deletePhotos(photoIds: Collection<Long>): Int {
        if (photoIds.isEmpty()) return 0
        val deletedCount = mediaStoreDataSource.deletePhotos(photoIds)
        if (deletedCount > 0) {
            photoDao?.deleteByIds(photoIds)
        }
        return deletedCount
    }
}
