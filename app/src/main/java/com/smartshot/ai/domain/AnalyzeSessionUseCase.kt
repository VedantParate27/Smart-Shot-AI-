package com.smartshot.ai.domain

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.smartshot.ai.analysis.decode.SafeBitmapDecoder
import com.smartshot.ai.analysis.grouping.GroupKind
import com.smartshot.ai.analysis.grouping.NoOpEmbeddingVetoProvider
import com.smartshot.ai.analysis.grouping.PhotoCandidate
import com.smartshot.ai.analysis.grouping.PhotoGrouper
import com.smartshot.ai.analysis.hash.DHashCalculator
import com.smartshot.ai.analysis.hash.Sha256Hasher
import com.smartshot.ai.analysis.model.LumaImage
import com.smartshot.ai.analysis.quality.PhotoQualityAnalyzer
import com.smartshot.ai.analysis.ranking.BestShotRanker
import com.smartshot.ai.analysis.ranking.RankablePhoto
import com.smartshot.ai.data.local.entity.GroupMemberEntity
import com.smartshot.ai.data.local.entity.GroupReviewStatus
import com.smartshot.ai.data.local.entity.PhotoAnalysisStatus
import com.smartshot.ai.data.local.entity.PhotoEntity
import com.smartshot.ai.data.local.entity.PhotoGroupEntity
import com.smartshot.ai.data.local.entity.PhotoGroupKind
import com.smartshot.ai.data.local.entity.SessionInputSource
import com.smartshot.ai.data.local.entity.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Orchestrates the offline Phase 2 Pick & Compare pipeline:
 * 1. Ingests up to 100 URIs from Photo Picker or `ACTION_SEND_MULTIPLE` and creates a Room session.
 * 2. Pre-filters by file size and streams SHA-256 hashes only for matching-size candidates.
 * 3. Decodes EXIF-safe bounded (~1024 px) bitmaps with max 2 concurrent decodes, converts to
 *    [LumaImage], recycles bitmaps immediately, and persists `dHash` + quality metrics per photo.
 * 4. Runs [PhotoGrouper] + [BestShotRanker] and persists groups/members for Review & Keep-List mode.
 */
class AnalyzeSessionUseCase(
    private val contentResolver: ContentResolver,
    private val repository: SessionRepository,
    private val decoder: SafeBitmapDecoder = SafeBitmapDecoder(contentResolver),
    private val photoGrouper: PhotoGrouper = PhotoGrouper(
        embeddingVetoProvider = NoOpEmbeddingVetoProvider,
    ),
    private val bestShotRanker: BestShotRanker = BestShotRanker(),
) {

    private val _progress = MutableStateFlow(AnalysisProgress())
    val progress: StateFlow<AnalysisProgress> = _progress.asStateFlow()

    /**
     * Starts a fresh analysis session for up to [MAX_SESSION_IMAGES] URIs.
     */
    suspend fun analyzeNewSession(
        uris: List<Uri>,
        inputSource: SessionInputSource,
    ): Long = withContext(Dispatchers.IO) {
        val cappedUris = uris.distinct().take(MAX_SESSION_IMAGES)
        require(cappedUris.isNotEmpty()) { "At least one image URI is required." }

        _progress.value = AnalysisProgress(
            sessionId = null,
            stage = AnalysisStage.READING_METADATA_AND_HASHING,
            processedCount = 0,
            totalCount = cappedUris.size,
        )

        val initialPhotos = cappedUris.map { uri ->
            currentCoroutineContext().ensureActive()
            val meta = queryUriMetadata(uri)
            PhotoEntity(
                sessionId = 0L,
                uriString = uri.toString(),
                sizeBytes = meta.sizeBytes,
                width = 0,
                height = 0,
                dateTakenMillis = meta.dateTakenMillis,
                mimeType = meta.mimeType,
                status = PhotoAnalysisStatus.PENDING,
            )
        }

        val sessionId = repository.createSession(
            inputSource = inputSource,
            initialPhotos = initialPhotos,
        )
        runSessionPipeline(sessionId)
    }

    /**
     * Resumes an interrupted or partial session from Room, skipping already-`DONE` photos.
     */
    suspend fun resumeSession(sessionId: Long): Long = withContext(Dispatchers.IO) {
        val session = repository.getSession(sessionId)
            ?: throw IllegalStateException("Session $sessionId no longer exists.")

        _progress.value = AnalysisProgress(
            sessionId = sessionId,
            stage = AnalysisStage.READING_METADATA_AND_HASHING,
            processedCount = 0,
            totalCount = session.imageCount,
        )
        repository.updateSessionStatus(sessionId, SessionStatus.SCANNING)
        runSessionPipeline(sessionId)
    }

    suspend fun swapGroupKeeper(groupId: Long, newKeeperPhotoId: Long) {
        repository.swapGroupKeeper(groupId, newKeeperPhotoId)
    }

    suspend fun markGroupReviewed(groupId: Long, status: GroupReviewStatus) {
        repository.markGroupReviewed(groupId, status)
    }

    suspend fun clearAllAnalysisData() {
        repository.clearAllAnalysisData()
    }

    private suspend fun runSessionPipeline(sessionId: Long): Long {
        try {
            val allPhotos = repository.getPhotosForSession(sessionId)
            val totalCount = allPhotos.size
            _progress.value = AnalysisProgress(
                sessionId = sessionId,
                stage = AnalysisStage.READING_METADATA_AND_HASHING,
                processedCount = 0,
                totalCount = totalCount,
            )

            // Stage 1: Size-bucket pre-filter + streaming SHA-256 only for matching sizes.
            val mutableContentHashes = ConcurrentHashMap<Long, String>()
            for (photo in allPhotos) {
                photo.contentHash?.let { mutableContentHashes[photo.photoId] = it }
            }

            val sizeBuckets = Sha256Hasher.groupByMatchingSize(allPhotos) { it.sizeBytes }
            val photosNeedingHash = sizeBuckets.values.flatten()
                .filter { it.contentHash.isNullOrBlank() }

            val hashedCounter = AtomicInteger(0)
            for (photo in photosNeedingHash) {
                currentCoroutineContext().ensureActive()
                val digest = streamSha256OrNull(Uri.parse(photo.uriString))
                if (digest != null) {
                    mutableContentHashes[photo.photoId] = digest
                    repository.updatePhotoHashAndSize(photo.photoId, digest, photo.sizeBytes)
                }
                val done = hashedCounter.incrementAndGet()
                _progress.update {
                    it.copy(
                        processedCount = done,
                        totalCount = photosNeedingHash.size.coerceAtLeast(1),
                    )
                }
            }

            // Stage 2: Bounded concurrent decode (~1024 px EXIF-safe) + dHash + quality metrics.
            repository.updateSessionStatus(sessionId, SessionStatus.ANALYZING)
            val alreadyDoneCount = allPhotos.count { it.status == PhotoAnalysisStatus.DONE }
            val processedCounter = AtomicInteger(alreadyDoneCount)
            _progress.value = AnalysisProgress(
                sessionId = sessionId,
                stage = AnalysisStage.DECODING_AND_SCORING,
                processedCount = alreadyDoneCount,
                totalCount = totalCount,
            )

            val thumbnailsByPhotoId = ConcurrentHashMap<Long, LumaImage>()
            val pendingPhotos = allPhotos.filterNot { it.status == PhotoAnalysisStatus.DONE }
            val decodeSemaphore = Semaphore(MAX_CONCURRENT_DECODES)

            coroutineScope {
                pendingPhotos.map { photo ->
                    async(Dispatchers.IO) {
                        decodeSemaphore.withPermit {
                            currentCoroutineContext().ensureActive()
                            processSinglePhoto(
                                photo = photo,
                                contentHash = mutableContentHashes[photo.photoId],
                                thumbnailsByPhotoId = thumbnailsByPhotoId,
                            )
                            val count = processedCounter.incrementAndGet()
                            _progress.update {
                                it.copy(
                                    processedCount = count.coerceAtMost(totalCount),
                                    totalCount = totalCount,
                                )
                            }
                        }
                    }
                }.awaitAll()
            }

            // Stage 3: Grouping & Best-Shot ranking across DONE photos.
            currentCoroutineContext().ensureActive()
            repository.updateSessionStatus(sessionId, SessionStatus.GROUPING)
            _progress.value = AnalysisProgress(
                sessionId = sessionId,
                stage = AnalysisStage.GROUPING_AND_RANKING,
                processedCount = totalCount,
                totalCount = totalCount,
            )

            val completedPhotos = repository.getPhotosForSession(sessionId)
                .filter { it.status == PhotoAnalysisStatus.DONE }
            val photosById = completedPhotos.associateBy { it.photoId }

            val candidates = completedPhotos.map { photo ->
                PhotoCandidate(
                    photoId = photo.photoId,
                    contentHash = photo.contentHash,
                    sizeBytes = photo.sizeBytes,
                    dHash = photo.dHash,
                    dateTakenMillis = photo.dateTakenMillis,
                    width = photo.width,
                    height = photo.height,
                    lumaThumbnail = thumbnailsByPhotoId[photo.photoId],
                )
            }

            val groupingOutcome = photoGrouper.group(candidates)
            val persistedGroups = mutableListOf<Pair<PhotoGroupEntity, List<GroupMemberEntity>>>()

            for (group in groupingOutcome.allGroups) {
                val memberPhotos = group.photoIds.mapNotNull { photosById[it] }
                if (memberPhotos.isEmpty()) continue

                when (group.kind) {
                    GroupKind.EXACT_DUPLICATE -> {
                        val keepId = group.representativePhotoId ?: memberPhotos.first().photoId
                        val reclaimable = memberPhotos
                            .filterNot { it.photoId == keepId }
                            .sumOf { it.sizeBytes }
                        val entity = PhotoGroupEntity(
                            sessionId = sessionId,
                            kind = PhotoGroupKind.EXACT_DUPLICATE,
                            recommendedKeepPhotoId = keepId,
                            selectionReason = "Identical file (exact SHA-256 match)",
                            isCloseCall = false,
                            reclaimableBytes = reclaimable,
                            status = GroupReviewStatus.UNREVIEWED,
                        )
                        val members = memberPhotos.map { member ->
                            GroupMemberEntity(
                                groupId = 0L,
                                photoId = member.photoId,
                                isKeeper = member.photoId == keepId,
                                keeperScore = if (member.photoId == keepId) 1.0f else 0.0f,
                                userOverride = false,
                            )
                        }
                        persistedGroups += entity to members
                    }

                    GroupKind.NEAR_DUPLICATE -> {
                        val rankable = memberPhotos.map { photo ->
                            RankablePhoto(
                                photoId = photo.photoId,
                                sharpness = photo.sharpness,
                                exposure = photo.exposure,
                                noise = photo.noise,
                                faceCount = photo.faceCount,
                                eyeScore = photo.eyeScore,
                                smileScore = photo.smileScore,
                                sizeBytes = photo.sizeBytes,
                                dateTakenMillis = photo.dateTakenMillis,
                            )
                        }
                        val decision = bestShotRanker.rank(rankable)
                        val rankedById = decision.rankedCandidates.associateBy { it.photoId }
                        for (ranked in decision.rankedCandidates) {
                            repository.updatePhotoGateFlags(ranked.photoId, ranked.gateFlags)
                        }

                        val keepId = decision.recommendedKeepPhotoId ?: memberPhotos.first().photoId
                        val reclaimable = memberPhotos
                            .filterNot { it.photoId == keepId }
                            .sumOf { it.sizeBytes }
                        val entity = PhotoGroupEntity(
                            sessionId = sessionId,
                            kind = PhotoGroupKind.NEAR_DUPLICATE,
                            recommendedKeepPhotoId = keepId,
                            selectionReason = decision.selectionReason,
                            isCloseCall = decision.isCloseCall,
                            reclaimableBytes = reclaimable,
                            status = GroupReviewStatus.UNREVIEWED,
                        )
                        val members = memberPhotos.map { member ->
                            val ranked = rankedById[member.photoId]
                            GroupMemberEntity(
                                groupId = 0L,
                                photoId = member.photoId,
                                isKeeper = ranked?.isKeeper ?: (member.photoId == keepId),
                                keeperScore = ranked?.keeperScore ?: 0f,
                                userOverride = false,
                            )
                        }
                        persistedGroups += entity to members
                    }

                    GroupKind.MISC -> {
                        val entity = PhotoGroupEntity(
                            sessionId = sessionId,
                            kind = PhotoGroupKind.MISC,
                            recommendedKeepPhotoId = null,
                            selectionReason = "Unique photos with no duplicates detected",
                            isCloseCall = false,
                            reclaimableBytes = 0L,
                            status = GroupReviewStatus.UNREVIEWED,
                        )
                        val members = memberPhotos.map { member ->
                            GroupMemberEntity(
                                groupId = 0L,
                                photoId = member.photoId,
                                isKeeper = false,
                                keeperScore = 0f,
                                userOverride = false,
                            )
                        }
                        persistedGroups += entity to members
                    }
                }
            }

            repository.saveGroupingResults(sessionId, persistedGroups)
            repository.updateSessionStatus(sessionId, SessionStatus.COMPLETED)
            _progress.value = AnalysisProgress(
                sessionId = sessionId,
                stage = AnalysisStage.COMPLETED,
                processedCount = totalCount,
                totalCount = totalCount,
            )
            return sessionId
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                repository.updateSessionStatus(sessionId, SessionStatus.CANCELLED)
                _progress.update { it.copy(stage = AnalysisStage.CANCELLED) }
            }
            throw ce
        } catch (t: Throwable) {
            withContext(NonCancellable) {
                repository.updateSessionStatus(sessionId, SessionStatus.FAILED)
                _progress.update {
                    it.copy(
                        stage = AnalysisStage.FAILED,
                        errorMessage = t.message ?: t::class.java.simpleName,
                    )
                }
            }
            throw t
        }
    }

    private suspend fun processSinglePhoto(
        photo: PhotoEntity,
        contentHash: String?,
        thumbnailsByPhotoId: ConcurrentHashMap<Long, LumaImage>,
    ) {
        val uri = Uri.parse(photo.uriString)
        when (val decodeResult = decoder.decode(uri)) {
            is SafeBitmapDecoder.DecodeResult.Success -> {
                val bitmap = decodeResult.bitmap
                val lumaImage = try {
                    bitmapToLumaImage(bitmap)
                } finally {
                    bitmap.recycle()
                }

                val dHash = DHashCalculator.compute(lumaImage)
                val metrics = PhotoQualityAnalyzer.analyze(lumaImage)
                thumbnailsByPhotoId[photo.photoId] = lumaImage.resample(THUMBNAIL_SAMPLE_SIZE, THUMBNAIL_SAMPLE_SIZE)

                repository.updatePhotoAnalysis(
                    photoId = photo.photoId,
                    contentHash = contentHash,
                    dHash = dHash,
                    sharpness = metrics.sharpness,
                    exposure = metrics.exposure,
                    noise = metrics.noise,
                    gateFlags = 0,
                    width = decodeResult.originalWidth,
                    height = decodeResult.originalHeight,
                    status = PhotoAnalysisStatus.DONE,
                    failReason = null,
                )
            }

            is SafeBitmapDecoder.DecodeResult.Failure -> {
                val reason = listOfNotNull(
                    decodeResult.reason.name,
                    decodeResult.detail?.take(180),
                ).joinToString(": ")
                repository.updatePhotoAnalysis(
                    photoId = photo.photoId,
                    contentHash = contentHash,
                    dHash = null,
                    sharpness = 0f,
                    exposure = 0f,
                    noise = 0f,
                    gateFlags = 0,
                    width = photo.width,
                    height = photo.height,
                    status = PhotoAnalysisStatus.FAILED,
                    failReason = reason,
                )
            }
        }
    }

    private fun bitmapToLumaImage(bitmap: Bitmap): LumaImage {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return LumaImage.fromArgbPixels(width, height, pixels)
    }

    private fun streamSha256OrNull(uri: Uri): String? {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                Sha256Hasher.hash(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class UriMetadata(
        val sizeBytes: Long,
        val mimeType: String,
        val dateTakenMillis: Long?,
    )

    private fun queryUriMetadata(uri: Uri): UriMetadata {
        var sizeBytes = 0L
        try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore provider metadata restriction and try AFD fallback below.
        }

        if (sizeBytes <= 0L) {
            sizeBytes = try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length.takeIf { it > 0L } ?: 0L
                } ?: 0L
            } catch (_: Exception) {
                0L
            }
        }

        val dateTakenMillis = try {
            contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.DATE_TAKEN),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }

        val mimeType = contentResolver.getType(uri) ?: "image/jpeg"
        return UriMetadata(
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            dateTakenMillis = dateTakenMillis,
        )
    }

    companion object {
        const val MAX_SESSION_IMAGES: Int = 100
        private const val MAX_CONCURRENT_DECODES: Int = 2
        private const val THUMBNAIL_SAMPLE_SIZE: Int = 16
    }
}
