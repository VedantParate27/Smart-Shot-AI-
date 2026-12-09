package com.smartshot.ai.data.trash

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Phase 0 (Spike S2) diagnostic probe for verifying Photo Picker (`PickMultipleVisualMedia`),
 * `ACTION_SEND_MULTIPLE` shared URIs, MediaStore URI resolution, and `MediaStore.createTrashRequest`
 * behavior on real devices (API 30+).
 */
class TrashSpikeProbe(
    private val context: Context,
) {

    enum class UriResolutionMode {
        DIRECT,
        RESOLVE_MEDIASTORE,
    }

    enum class UriResolutionStatus {
        KEPT_DIRECT,
        ALREADY_MEDIASTORE,
        RESOLVED_VIA_GET_MEDIA_URI,
        RESOLVED_VIA_METADATA_QUERY,
        UNRESOLVED,
    }

    data class UriProbeItem(
        val sourceUri: Uri,
        val targetUri: Uri?,
        val status: UriResolutionStatus,
        val note: String,
    )

    sealed interface TrashRequestPrepResult {
        data class Ready(
            val intentSender: IntentSender,
            val mode: UriResolutionMode,
            val probeItems: List<UriProbeItem>,
            val submittedUris: List<Uri>,
        ) : TrashRequestPrepResult

        data class Failed(
            val reason: String,
            val mode: UriResolutionMode,
            val probeItems: List<UriProbeItem>,
            val throwable: Throwable? = null,
        ) : TrashRequestPrepResult
    }

    enum class TrashOutcomeType {
        FULL_APPROVAL,
        PARTIAL_APPROVAL,
        CANCELLED,
        FAILED_OR_UNVERIFIED,
    }

    data class TrashOutcome(
        val resultCode: Int,
        val outcomeType: TrashOutcomeType,
        val requestedCount: Int,
        val trashedCount: Int,
        val notTrashedCount: Int,
        val unknownStatusCount: Int,
        val details: List<String>,
    )

    /**
     * Computes the `PickMultipleVisualMedia` limit capped at [requestedMax] (default 100) while
     * respecting [MediaStore.getPickImagesMaxLimit] when supported by the platform.
     *
     * Note: `PickMultipleVisualMedia(maxItems)` requires `maxItems > 1`.
     */
    fun computePickLimit(requestedMax: Int = MAX_PICK_LIMIT): Int {
        val platformLimit = getPlatformPickImagesMaxLimit()
        val effective = if (platformLimit != null && platformLimit > 0) {
            minOf(requestedMax, platformLimit)
        } else {
            requestedMax
        }
        return effective.coerceAtLeast(2)
    }

    @SuppressLint("NewApi")
    fun getPlatformPickImagesMaxLimit(): Int? {
        val hasPickerApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2)
        if (!hasPickerApi) return null

        return try {
            MediaStore.getPickImagesMaxLimit()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to query MediaStore.getPickImagesMaxLimit()", t)
            null
        }
    }

    /**
     * Inspects incoming URIs and optionally attempts resolution to canonical MediaStore URIs.
     */
    suspend fun inspectAndResolve(
        uris: List<Uri>,
        mode: UriResolutionMode,
    ): List<UriProbeItem> = withContext(Dispatchers.IO) {
        uris.map { uri ->
            when (mode) {
                UriResolutionMode.DIRECT -> UriProbeItem(
                    sourceUri = uri,
                    targetUri = uri,
                    status = UriResolutionStatus.KEPT_DIRECT,
                    note = "Direct URI (${classifyUriKind(uri)})",
                )

                UriResolutionMode.RESOLVE_MEDIASTORE -> resolveToMediaStoreUri(uri)
            }
        }
    }

    /**
     * Builds a `MediaStore.createTrashRequest` [IntentSender] for API 30+ using either [uris]
     * directly or after resolving them to MediaStore URIs, capturing diagnostic errors cleanly.
     */
    suspend fun prepareTrashRequest(
        uris: List<Uri>,
        mode: UriResolutionMode,
        isTrashed: Boolean = true,
    ): TrashRequestPrepResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            return@withContext TrashRequestPrepResult.Failed(
                reason = "No URIs provided.",
                mode = mode,
                probeItems = emptyList(),
            )
        }

        val probeItems = inspectAndResolve(uris, mode)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val msg = "MediaStore.createTrashRequest requires API 30+ (device API ${Build.VERSION.SDK_INT})."
            Log.w(TAG, msg)
            return@withContext TrashRequestPrepResult.Failed(
                reason = msg,
                mode = mode,
                probeItems = probeItems,
            )
        }

        val submittedUris = probeItems.mapNotNull { it.targetUri }.distinct()
        if (submittedUris.isEmpty()) {
            val msg = "0 target URIs available after $mode resolution."
            Log.w(TAG, msg)
            return@withContext TrashRequestPrepResult.Failed(
                reason = msg,
                mode = mode,
                probeItems = probeItems,
            )
        }

        return@withContext try {
            val pendingIntent = MediaStore.createTrashRequest(
                context.contentResolver,
                submittedUris,
                isTrashed,
            )
            Log.i(
                TAG,
                "Prepared createTrashRequest(mode=$mode, submitted=${submittedUris.size}/${uris.size}, isTrashed=$isTrashed)",
            )
            TrashRequestPrepResult.Ready(
                intentSender = pendingIntent.intentSender,
                mode = mode,
                probeItems = probeItems,
                submittedUris = submittedUris,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = "createTrashRequest failed ($mode): ${t::class.java.simpleName}: ${t.message}"
            Log.e(TAG, msg, t)
            TrashRequestPrepResult.Failed(
                reason = msg,
                mode = mode,
                probeItems = probeItems,
                throwable = t,
            )
        }
    }

    /**
     * Evaluates the ActivityResult from `StartIntentSenderForResult` by re-querying `IS_TRASHED`
     * on each submitted URI to distinguish full approval, partial approval, cancellation, or failure.
     */
    suspend fun evaluateTrashResult(
        resultCode: Int,
        submittedUris: List<Uri>,
    ): TrashOutcome = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@withContext TrashOutcome(
                resultCode = resultCode,
                outcomeType = TrashOutcomeType.FAILED_OR_UNVERIFIED,
                requestedCount = submittedUris.size,
                trashedCount = 0,
                notTrashedCount = 0,
                unknownStatusCount = submittedUris.size,
                details = listOf("IS_TRASHED verification requires API 30+"),
            )
        }

        var trashedCount = 0
        var notTrashedCount = 0
        var unknownStatusCount = 0
        val details = mutableListOf<String>()

        val queryArgs = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        val projection = arrayOf(
            MediaStore.MediaColumns.IS_TRASHED,
            MediaStore.MediaColumns.DISPLAY_NAME,
        )

        for (uri in submittedUris) {
            try {
                context.contentResolver.query(uri, projection, queryArgs, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val trashedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                        val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        val isTrashed = if (trashedIdx >= 0) cursor.getInt(trashedIdx) == 1 else false
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else uri.lastPathSegment
                        if (isTrashed) {
                            trashedCount++
                            details += "TRASHED: $name ($uri)"
                        } else {
                            notTrashedCount++
                            details += "NOT_TRASHED: $name ($uri)"
                        }
                    } else {
                        unknownStatusCount++
                        details += "EMPTY_CURSOR (deleted or inaccessible): $uri"
                    }
                } ?: run {
                    unknownStatusCount++
                    details += "NULL_CURSOR: $uri"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                unknownStatusCount++
                details += "QUERY_ERROR (${t::class.java.simpleName}: ${t.message}): $uri"
            }
        }

        val outcomeType = when {
            submittedUris.isNotEmpty() && trashedCount == submittedUris.size ->
                TrashOutcomeType.FULL_APPROVAL
            trashedCount in 1 until submittedUris.size ->
                TrashOutcomeType.PARTIAL_APPROVAL
            resultCode == Activity.RESULT_CANCELED && trashedCount == 0 ->
                TrashOutcomeType.CANCELLED
            else ->
                TrashOutcomeType.FAILED_OR_UNVERIFIED
        }

        Log.i(
            TAG,
            "Trash outcome=$outcomeType resultCode=$resultCode requested=${submittedUris.size} " +
                "trashed=$trashedCount notTrashed=$notTrashedCount unknown=$unknownStatusCount",
        )

        TrashOutcome(
            resultCode = resultCode,
            outcomeType = outcomeType,
            requestedCount = submittedUris.size,
            trashedCount = trashedCount,
            notTrashedCount = notTrashedCount,
            unknownStatusCount = unknownStatusCount,
            details = details,
        )
    }

    private fun resolveToMediaStoreUri(uri: Uri): UriProbeItem {
        if (isCanonicalMediaStoreUri(uri)) {
            return UriProbeItem(
                sourceUri = uri,
                targetUri = uri,
                status = UriResolutionStatus.ALREADY_MEDIASTORE,
                note = "Already canonical MediaStore URI",
            )
        }

        // Step 1: Official MediaStore.getMediaUri(context, uri) mapping (API 29+).
        val getMediaUriError = try {
            val resolved = MediaStore.getMediaUri(context, uri)
            if (resolved != null) {
                return UriProbeItem(
                    sourceUri = uri,
                    targetUri = resolved,
                    status = UriResolutionStatus.RESOLVED_VIA_GET_MEDIA_URI,
                    note = "Resolved via MediaStore.getMediaUri -> $resolved",
                )
            }
            "getMediaUri returned null"
        } catch (t: Throwable) {
            "getMediaUri threw ${t::class.java.simpleName}: ${t.message}"
        }

        // Step 2: Best-effort metadata query by DISPLAY_NAME + SIZE (requires media read permission).
        val metaResult = queryMediaStoreByOpenableMetadata(uri)
        if (metaResult.resolvedUri != null) {
            return UriProbeItem(
                sourceUri = uri,
                targetUri = metaResult.resolvedUri,
                status = UriResolutionStatus.RESOLVED_VIA_METADATA_QUERY,
                note = "Resolved via metadata query (${metaResult.detail}) -> ${metaResult.resolvedUri}",
            )
        }

        return UriProbeItem(
            sourceUri = uri,
            targetUri = null,
            status = UriResolutionStatus.UNRESOLVED,
            note = "Unresolved (${classifyUriKind(uri)}): $getMediaUriError; ${metaResult.detail}",
        )
    }

    private data class MetadataQueryResult(
        val resolvedUri: Uri?,
        val detail: String,
    )

    private fun queryMediaStoreByOpenableMetadata(sourceUri: Uri): MetadataQueryResult {
        var displayName: String? = null
        var sizeBytes: Long? = null

        try {
            context.contentResolver.query(
                sourceUri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        } catch (t: Throwable) {
            return MetadataQueryResult(null, "openable query error: ${t::class.java.simpleName}")
        }

        val name = displayName
            ?: return MetadataQueryResult(null, "no DISPLAY_NAME available")

        val selection: String
        val selectionArgs: Array<String>
        if (sizeBytes != null && sizeBytes!! > 0L) {
            selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.SIZE} = ?"
            selectionArgs = arrayOf(name, sizeBytes.toString())
        } else {
            selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
            selectionArgs = arrayOf(name)
        }

        return try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                selection,
                selectionArgs,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                    val matchCount = cursor.count
                    val resolved = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id,
                    )
                    MetadataQueryResult(resolved, "name=$name, size=$sizeBytes, matches=$matchCount")
                } else {
                    MetadataQueryResult(null, "0 MediaStore matches for name=$name, size=$sizeBytes")
                }
            } ?: MetadataQueryResult(null, "MediaStore query returned null cursor")
        } catch (se: SecurityException) {
            MetadataQueryResult(null, "MediaStore query blocked (SecurityException: missing media read permission)")
        } catch (t: Throwable) {
            MetadataQueryResult(null, "MediaStore query error: ${t::class.java.simpleName}: ${t.message}")
        }
    }

    private fun isCanonicalMediaStoreUri(uri: Uri): Boolean {
        if (uri.authority != MediaStore.AUTHORITY) return false
        val segments = uri.pathSegments
        // Photo Picker URIs share the "media" authority (e.g. /picker/... or /picker_get_content/...).
        if (segments.contains("picker") || segments.contains("picker_get_content")) {
            return false
        }
        return segments.contains("images") && segments.lastOrNull()?.toLongOrNull() != null
    }

    private fun classifyUriKind(uri: Uri): String {
        val authority = uri.authority ?: "no-authority"
        val segments = uri.pathSegments
        return when {
            authority == MediaStore.AUTHORITY &&
                (segments.contains("picker") || segments.contains("picker_get_content")) -> "photo-picker"
            isCanonicalMediaStoreUri(uri) -> "mediastore"
            else -> "provider:$authority"
        }
    }

    companion object {
        const val TAG: String = "TrashSpikeProbe"
        const val MAX_PICK_LIMIT: Int = 100

        /**
         * Extracts shared image URIs from an incoming [Intent.ACTION_SEND_MULTIPLE] intent,
         * falling back to `clipData` if `EXTRA_STREAM` is absent.
         */
        fun extractSharedImageUris(intent: Intent?): List<Uri> {
            if (intent?.action != Intent.ACTION_SEND_MULTIPLE) return emptyList()

            val streamUris: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            }

            if (streamUris.isNotEmpty()) {
                return streamUris.distinct()
            }

            val clipData = intent.clipData ?: return emptyList()
            return buildList {
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i).uri?.let { add(it) }
                }
            }.distinct()
        }
    }
}
