package com.smartshot.ai.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Separate table for optional ML feature embeddings (e.g., DINOv2-Small or MobileNetV3)
 * stored as a compact float32 BLOB so `photo` rows remain lean during standard scans.
 */
@Entity(
    tableName = "photo_embedding",
    primaryKeys = ["photoId", "modelVersion"],
    foreignKeys = [
        ForeignKey(
            entity = PhotoEntity::class,
            parentColumns = ["photoId"],
            childColumns = ["photoId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["photoId"]),
    ],
)
data class PhotoEmbeddingEntity(
    val photoId: Long,
    val modelVersion: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val vector: FloatArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PhotoEmbeddingEntity) return false
        return photoId == other.photoId &&
            modelVersion == other.modelVersion &&
            vector.contentEquals(other.vector)
    }

    override fun hashCode(): Int {
        var result = photoId.hashCode()
        result = 31 * result + modelVersion.hashCode()
        result = 31 * result + vector.contentHashCode()
        return result
    }
}
