package com.smartshot.ai.domain

import com.smartshot.ai.data.local.entity.AnalysisSessionEntity
import com.smartshot.ai.data.local.entity.GroupMemberEntity
import com.smartshot.ai.data.local.entity.GroupReviewStatus
import com.smartshot.ai.data.local.entity.PhotoAnalysisStatus
import com.smartshot.ai.data.local.entity.PhotoEntity
import com.smartshot.ai.data.local.entity.PhotoGroupEntity
import com.smartshot.ai.data.local.entity.PhotoGroupKind
import com.smartshot.ai.data.local.entity.SessionInputSource
import com.smartshot.ai.data.local.entity.SessionStatus
import kotlinx.coroutines.flow.Flow

/**
 * Coarse pipeline stage exposed to the progress UI.
 */
enum class AnalysisStage(val label: String) {
    READING_METADATA_AND_HASHING("Reading metadata & hashing"),
    DECODING_AND_SCORING("Decoding & scoring quality"),
    GROUPING_AND_RANKING("Grouping & picking best shots"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    FAILED("Failed"),
}

/**
 * Live session execution progress emitted by [AnalyzeSessionUseCase].
 */
data class AnalysisProgress(
    val sessionId: Long? = null,
    val stage: AnalysisStage = AnalysisStage.READING_METADATA_AND_HASHING,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val errorMessage: String? = null,
)

/**
 * Joined photo + group membership detail displayed on the Review & Keep-List screen.
 */
data class GroupMemberDetail(
    val photoId: Long,
    val uriString: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val sharpness: Float,
    val exposure: Float,
    val noise: Float,
    val gateFlags: Int,
    val isKeeper: Boolean,
    val keeperScore: Float,
    val userOverride: Boolean,
)

/**
 * Duplicate, near-duplicate, or miscellaneous group with its member photos.
 */
data class PhotoGroupDetail(
    val groupId: Long,
    val sessionId: Long,
    val kind: PhotoGroupKind,
    val recommendedKeepPhotoId: Long?,
    val selectionReason: String,
    val isCloseCall: Boolean,
    val reclaimableBytes: Long,
    val status: GroupReviewStatus,
    val members: List<GroupMemberDetail>,
)

/**
 * Complete reactive review snapshot for a single [AnalysisSessionEntity].
 */
data class SessionReviewData(
    val session: AnalysisSessionEntity,
    val duplicateGroups: List<PhotoGroupDetail>,
    val miscGroup: PhotoGroupDetail?,
    val totalReclaimableBytes: Long,
)

/**
 * Repository contract managing offline analysis sessions, per-photo progress persistence,
 * grouping results, keeper overrides, and cleanup of Room analysis data.
 */
interface SessionRepository {

    fun observeLatestSession(): Flow<AnalysisSessionEntity?>

    suspend fun getSession(sessionId: Long): AnalysisSessionEntity?

    suspend fun createSession(
        inputSource: SessionInputSource,
        initialPhotos: List<PhotoEntity>,
    ): Long

    suspend fun updateSessionStatus(sessionId: Long, status: SessionStatus)

    suspend fun getPhotosForSession(sessionId: Long): List<PhotoEntity>

    suspend fun updatePhotoHashAndSize(
        photoId: Long,
        contentHash: String?,
        sizeBytes: Long,
    )

    suspend fun updatePhotoAnalysis(
        photoId: Long,
        contentHash: String?,
        dHash: Long?,
        sharpness: Float,
        exposure: Float,
        noise: Float,
        gateFlags: Int,
        width: Int,
        height: Int,
        status: PhotoAnalysisStatus,
        failReason: String?,
    )

    suspend fun updatePhotoGateFlags(photoId: Long, gateFlags: Int)

    suspend fun saveGroupingResults(
        sessionId: Long,
        groups: List<Pair<PhotoGroupEntity, List<GroupMemberEntity>>>,
    )

    fun observeSessionReview(sessionId: Long): Flow<SessionReviewData?>

    suspend fun swapGroupKeeper(groupId: Long, newKeeperPhotoId: Long)

    suspend fun markGroupReviewed(groupId: Long, status: GroupReviewStatus)

    suspend fun clearAllAnalysisData()
}
