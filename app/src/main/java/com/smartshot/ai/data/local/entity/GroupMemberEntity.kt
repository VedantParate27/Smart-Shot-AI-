package com.smartshot.ai.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Join table linking a [PhotoEntity] to a [PhotoGroupEntity] with ranking score and override state.
 */
@Entity(
    tableName = "group_member",
    primaryKeys = ["groupId", "photoId"],
    foreignKeys = [
        ForeignKey(
            entity = PhotoGroupEntity::class,
            parentColumns = ["groupId"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PhotoEntity::class,
            parentColumns = ["photoId"],
            childColumns = ["photoId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["photoId"]),
    ],
)
data class GroupMemberEntity(
    val groupId: Long,
    val photoId: Long,
    val isKeeper: Boolean = false,
    val keeperScore: Float = 0f,
    val userOverride: Boolean = false,
)
