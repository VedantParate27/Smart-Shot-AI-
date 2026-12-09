package com.parthmore.smartshotai.domain.usecase

import com.parthmore.smartshotai.domain.repository.MediaRepository

/**
 * Executes safe photo cleanup (trash or permanent delete) and updates local scan state.
 *
 * TODO(Phase 5): Integrate scoped-storage batch trash/delete requests (`MediaStore.createTrashRequest`
 *  on API 30+ and fallback handling on API 29) and return a summary of reclaimed bytes.
 * TODO(Phase 5): Inject via Hilt (`@Inject constructor`) once DI modules are configured.
 */
class CleanupPhotosUseCase(
    private val mediaRepository: MediaRepository,
) {
    suspend operator fun invoke(photoIds: Collection<Long>): Int {
        if (photoIds.isEmpty()) return 0
        // TODO(Phase 5): Validate selection, execute MediaStore deletion, and prune Room entries.
        return mediaRepository.deletePhotos(photoIds)
    }
}
