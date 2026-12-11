package com.smartshot.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import com.smartshot.ai.data.local.entity.GroupMemberEntity
import com.smartshot.ai.data.local.entity.GroupReviewStatus
import com.smartshot.ai.data.local.entity.PhotoGroupEntity
import kotlinx.coroutines.flow.Flow

/**
 * Relational projection bundling a [PhotoGroupEntity] with its [GroupMemberEntity] rows.
 */
data class PhotoGroupWithMembers(
    @Embedded val group: PhotoGroupEntity,
    @Relation(
        parentColumn = "groupId",
        entityColumn = "groupId",
    )
    val members: List<GroupMemberEntity>,
)

/**
 * DAO for managing [PhotoGroupEntity] clusters and review states.
 */
@Dao
interface PhotoGroupDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(group: PhotoGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(groups: List<PhotoGroupEntity>): List<Long>

    @Query("SELECT * FROM photo_group WHERE sessionId = :sessionId ORDER BY reclaimableBytes DESC, groupId ASC")
    suspend fun getBySession(sessionId: Long): List<PhotoGroupEntity>

    @Query("SELECT * FROM photo_group WHERE sessionId = :sessionId ORDER BY reclaimableBytes DESC, groupId ASC")
    fun observeBySession(sessionId: Long): Flow<List<PhotoGroupEntity>>

    @Transaction
    @Query("SELECT * FROM photo_group WHERE groupId = :groupId LIMIT 1")
    suspend fun getGroupWithMembers(groupId: Long): PhotoGroupWithMembers?

    @Transaction
    @Query("SELECT * FROM photo_group WHERE sessionId = :sessionId ORDER BY reclaimableBytes DESC, groupId ASC")
    fun observeGroupsWithMembers(sessionId: Long): Flow<List<PhotoGroupWithMembers>>

    @Query("UPDATE photo_group SET status = :status WHERE groupId = :groupId")
    suspend fun updateReviewStatus(groupId: Long, status: GroupReviewStatus): Int

    @Query(
        """
        UPDATE photo_group
        SET recommendedKeepPhotoId = :keepPhotoId,
            selectionReason = :selectionReason,
            isCloseCall = :isCloseCall,
            reclaimableBytes = :reclaimableBytes
        WHERE groupId = :groupId
        """,
    )
    suspend fun updateRecommendation(
        groupId: Long,
        keepPhotoId: Long?,
        selectionReason: String,
        isCloseCall: Boolean,
        reclaimableBytes: Long,
    ): Int

    @Query("DELETE FROM photo_group WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: Long): Int
}
