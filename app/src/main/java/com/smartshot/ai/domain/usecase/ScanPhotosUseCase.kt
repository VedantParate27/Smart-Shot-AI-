package com.parthmore.smartshotai.domain.usecase

import com.parthmore.smartshotai.domain.repository.MediaRepository

/**
 * Coordinates an offline scan of on-device photos via [MediaRepository].
 *
 * TODO(Phase 1): Inject via Hilt (`@Inject constructor`) once DI modules are added.
 * TODO(Phase 2): Emit incremental scan progress (e.g., via `Flow<ScanProgress>`) and support
 *  cancellation / incremental rescanning based on `DATE_MODIFIED`.
 */
class ScanPhotosUseCase(
    private val mediaRepository: MediaRepository,
) {
    suspend operator fun invoke(): Int {
        // TODO(Phase 2): Trigger MediaStore scan, diff against Room cache, and queue analysis.
        return mediaRepository.scanDevicePhotos()
    }
}
