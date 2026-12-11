package com.smartshot.ai.data.repository

import androidx.room.withTransaction
import com.smartshot.ai.data.local.db.SmartShotDatabase
import com.smartshot.ai.data.local.entity.AnalysisSessionEntity
import com.smartshot.ai.data.local.entity.GroupMemberEntity
import com.smartshot.ai.data.local.entity.GroupReviewStatus
import com.smartshot.ai.data.local.entity.PhotoAnalysisStatus
import com.smartshot.ai.data.local.entity.PhotoEntity
import com.smartshot.ai.data.local.entity.PhotoGroupEntity
import com.smartshot.ai.data.local.entity.PhotoGroupKind
import com.smartshot.ai.data.local.entity.SessionInputSource
import com.smartshot.ai.data.local.entity.SessionStatus
import com.smartshot.ai.domain.GroupMemberDetail
import com.smartshot.ai.domain.PhotoGroupDetail
import com.smartshot.ai.domain.SessionRepository
import com.smartshot.ai.domain.SessionReviewData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Room-backed [SessionRepository] coordinating WAL-mode transactions across session, photo,
 * group, and group-member tables.
 */
class RoomSessionRepository(
    private val database: SmartShotDatabase,
) : SessionRepository {

    private val sessionDao = database.analysisSessionDao()
    private val photoDao = database.photoDao()
    private val groupDao = database.photoGroupDao()
    private val memberDao = database.groupMemberDao()

    override fun observeLatestSession(): Flow<AnalysisSessionEntity?> =
        sessionDao.observeAll().map { sessions -> sessions.firstOrNull() }

    override suspend fun getSession(sessionId: Long): AnalysisSessionEntity? =
        withContext(Dispatchers.IO) {
            sessionDao.getById(sessionId)
        }

    override suspend fun createSession(
        inputSource: SessionInputSource,
        initialPhotos: List<PhotoEntity>,
    ): Long = withContext(Dispatchers.IO) {
        database.withTransaction {
            val sessionId = sessionDao.insert(
                AnalysisSessionEntity(
                    createdAtMillis = System.currentTimeMillis(),
                    inputSource = inputSource,
                    imageCount = initialPhotos.size,
                    status = SessionStatus.SCANNING,
                ),
            )
            if (initialPhotos.isNotEmpty()) {
                photoDao.insertAll(initialPhotos.map { it.copy(sessionId = sessionId) })
            }
            sessionId
        }
    }

    override suspend fun updateSessionStatus(sessionId: Long, status: SessionStatus) {
        withContext(Dispatchers.IO) {
            sessionDao.updateStatus(sessionId, status)
        }
    }

    override suspend fun getPhotosForSession(sessionId: Long): List<PhotoEntity> =
        withContext(Dispatchers.IO) {
            photoDao.getBySession(sessionId)
        }

    override suspend fun updatePhotoHashAndSize(
        photoId: Long,
        contentHash: String?,
        sizeBytes: Long,
    ) {
        withContext(Dispatchers.IO) {
            photoDao.updateContentHashAndSize(photoId, contentHash, sizeBytes)
        }
    }

    override suspend fun updatePhotoAnalysis(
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
    ) {
        withContext(Dispatchers.IO) {
            photoDao.updateAnalysisResult(
                photoId = photoId,
                contentHash = contentHash,
                dHash = dHash,
                sharpness = sharpness,
                exposure = exposure,
                noise = noise,
                faceCount = null,
                eyeScore = null,
                smileScore = null,
                gateFlags = gateFlags,
                width = width,
                height = height,
                status = status,
                failReason = failReason,
                analysisVersion = PhotoEntity.CURRENT_ANALYSIS_VERSION,
            )
        }
    }

    override suspend fun updatePhotoGateFlags(photoId: Long, gateFlags: Int) {
        withContext(Dispatchers.IO) {
            photoDao.updateGateFlags(photoId, gateFlags)
        }
    }

    override suspend fun saveGroupingResults(
        sessionId: Long,
        groups: List<Pair<PhotoGroupEntity, List<GroupMemberEntity>>>,
    ) {
        withContext(Dispatchers.IO) {
            database.withTransaction {
                groupDao.deleteBySession(sessionId)
                for ((group, members) in groups) {
                    val insertedGroupId = groupDao.insert(group.copy(sessionId = sessionId))
                    if (members.isNotEmpty()) {
                        memberDao.upsertAll(members.map { it.copy(groupId = insertedGroupId) })
                    }
                }
            }
        }
    }

    override fun observeSessionReview(sessionId: Long): Flow<SessionReviewData?> {
        return combine(
            sessionDao.observeById(sessionId),
            photoDao.observeBySession(sessionId),
            groupDao.observeGroupsWithMembers(sessionId),
        ) { session, photos, groupsWithMembers ->
            if (session == null) return@combine null

            val photosById = photos.associateBy { it.photoId }
            val mappedGroups = groupsWithMembers.map { entry ->
                val group = entry.group
                val members = entry.members.mapNotNull { member ->
                    val photo = photosById[member.photoId] ?: return@mapNotNull null
                    GroupMemberDetail(
                        photoId = photo.photoId,
                        uriString = photo.uriString,
                        sizeBytes = photo.sizeBytes,
                        width = photo.width,
                        height = photo.height,
                        sharpness = photo.sharpness,
                        exposure = photo.exposure,
                        noise = photo.noise,
                        gateFlags = photo.gateFlags,
                        isKeeper = member.isKeeper,
                        keeperScore = member.keeperScore,
                        userOverride = member.userOverride,
                    )
                }.sortedWith(
                    compareByDescending<GroupMemberDetail> { it.isKeeper }
                        .thenByDescending { it.keeperScore }
                        .thenBy { it.photoId },
                )

                PhotoGroupDetail(
                    groupId = group.groupId,
                    sessionId = group.sessionId,
                    kind = group.kind,
                    recommendedKeepPhotoId = group.recommendedKeepPhotoId,
                    selectionReason = group.selectionReason,
                    isCloseCall = group.isCloseCall,
                    reclaimableBytes = group.reclaimableBytes,
                    status = group.status,
                    members = members,
                )
            }

            val duplicateGroups = mappedGroups.filter {
                it.kind == PhotoGroupKind.EXACT_DUPLICATE || it.kind == PhotoGroupKind.NEAR_DUPLICATE
            }
            val miscGroup = mappedGroups.firstOrNull { it.kind == PhotoGroupKind.MISC }
            val totalReclaimable = duplicateGroups.sumOf { it.reclaimableBytes }

            SessionReviewData(
                session = session,
                duplicateGroups = duplicateGroups,
                miscGroup = miscGroup,
                totalReclaimableBytes = totalReclaimable,
            )
        }
    }

    override suspend fun swapGroupKeeper(groupId: Long, newKeeperPhotoId: Long) {
        withContext(Dispatchers.IO) {
            database.withTransaction {
                val groupWithMembers = groupDao.getGroupWithMembers(groupId) ?: return@withTransaction
                val group = groupWithMembers.group
                if (groupWithMembers.members.none { it.photoId == newKeeperPhotoId }) {
                    return@withTransaction
                }

                val photosById = photoDao.getBySession(group.sessionId).associateBy { it.photoId }
                memberDao.setUserKeeperOverride(groupId, newKeeperPhotoId)

                val updatedReclaimable = if (group.kind == PhotoGroupKind.MISC) {
                    0L
                } else {
                    groupWithMembers.members
                        .filterNot { it.photoId == newKeeperPhotoId }
                        .sumOf { member -> photosById[member.photoId]?.sizeBytes ?: 0L }
                }

                groupDao.updateRecommendation(
                    groupId = groupId,
                    keepPhotoId = newKeeperPhotoId,
                    selectionReason = "Selected by you",
                    isCloseCall = group.isCloseCall,
                    reclaimableBytes = updatedReclaimable,
                )
            }
        }
    }

    override suspend fun markGroupReviewed(groupId: Long, status: GroupReviewStatus) {
        withContext(Dispatchers.IO) {
            groupDao.updateReviewStatus(groupId, status)
        }
    }

    override suspend fun clearAllAnalysisData() {
        withContext(Dispatchers.IO) {
            database.withTransaction {
                // Cascades to photo, photo_group, group_member, and photo_embedding.
                sessionDao.deleteAll()
            }
        }
    }
}
