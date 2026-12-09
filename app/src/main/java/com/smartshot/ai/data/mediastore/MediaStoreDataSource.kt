package com.parthmore.smartshotai.data.mediastore

import android.content.ContentResolver
import com.parthmore.smartshotai.domain.model.PhotoItem

/**
 * Helper responsible for querying device images and executing scoped-storage deletions via
 * Android's [android.provider.MediaStore].
 *
 * Targets `minSdk 29` (Android 10+) through `targetSdk 36.1` with strict offline privacy.
 *
 * TODO(Phase 1): Query `MediaStore.Images.Media.EXTERNAL_CONTENT_URI` using `ContentResolver.query`
 *  with projection (`_ID`, `DISPLAY_NAME`, `BUCKET_DISPLAY_NAME`, `DATE_TAKEN`, `DATE_MODIFIED`,
 *  `SIZE`, `WIDTH`, `HEIGHT`, `MIME_TYPE`) and `ContentUris.withAppendedId` for URIs.
 * TODO(Phase 1): Handle runtime permissions (`READ_MEDIA_IMAGES` on API 33+,
 *  `READ_EXTERNAL_STORAGE` on API 29-32, and `READ_MEDIA_VISUAL_USER_SELECTED` on API 34+).
 * TODO(Phase 5): Implement batch trash/delete via `MediaStore.createTrashRequest` /
 *  `MediaStore.createDeleteRequest` on API 30+ (returning an `IntentSender` for UI confirmation)
 *  and `RecoverableSecurityException` handling on API 29.
 */
class MediaStoreDataSource(
    private val contentResolver: ContentResolver,
) {

    /**
     * Queries MediaStore for all accessible on-device images.
     *
     * TODO(Phase 1): Replace stub with cursor iteration over `MediaStore.Images.Media`.
     */
    suspend fun queryDevicePhotos(): List<PhotoItem> {
        // TODO(Phase 1): Query contentResolver and map cursor rows to PhotoItem.
        return emptyList()
    }

    /**
     * Requests deletion or trashing of the given MediaStore photo IDs.
     *
     * TODO(Phase 5): Return a sealed result carrying an `IntentSender` when user consent is
     *  required by scoped storage.
     */
    suspend fun deletePhotos(photoIds: Collection<Long>): Int {
        if (photoIds.isEmpty()) return 0
        // TODO(Phase 5): Build content URIs and invoke scoped-storage delete/trash APIs.
        return 0
    }
}
