package com.smartshot.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.smartshot.ai.data.local.entity.GroupMemberEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for managing [GroupMemberEntity] memberships and user keeper overrides.
 */
@Dao
interface GroupMemberDao {

    @Upsert
    suspend fun upsertAll(members: List<GroupMemberEntity>)

    @Query("SELECT * FROM group_member WHERE groupId = :groupId ORDER BY keeperScore DESC, photoId ASC")
    suspend fun getMembersForGroup(groupId: Long): List<GroupMemberEntity>

    @Query("SELECT * FROM group_member WHERE groupId = :groupId ORDER BY keeperScore DESC, photoId ASC")
    fun observeMembersForGroup(groupId: Long): Flow<List<GroupMemberEntity>>

    @Query(
        """
        UPDATE group_member
        SET isKeeper = CASE WHEN photoId = :keeperPhotoId THEN 1 ELSE 0 END,
            userOverride = 1
        WHERE groupId = :groupId
        """,
    )
    suspend fun setUserKeeperOverride(groupId: Long, keeperPhotoId: Long): Int

    @Query("DELETE FROM group_member WHERE groupId = :groupId")
    suspend fun deleteByGroup(groupId: Long): Int
}
