package com.smartshot.ai.data.local.converter

import androidx.room.TypeConverter
import com.smartshot.ai.data.local.entity.CleanupAction
import com.smartshot.ai.data.local.entity.GroupReviewStatus
import com.smartshot.ai.data.local.entity.PhotoAnalysisStatus
import com.smartshot.ai.data.local.entity.PhotoGroupKind
import com.smartshot.ai.data.local.entity.SessionInputSource
import com.smartshot.ai.data.local.entity.SessionStatus
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Room type converters for session/photo enums and little-endian float32 embedding BLOBs.
 */
class RoomTypeConverters {

    @TypeConverter
    fun fromSessionInputSource(value: SessionInputSource): String = value.name

    @TypeConverter
    fun toSessionInputSource(raw: String): SessionInputSource = SessionInputSource.valueOf(raw)

    @TypeConverter
    fun fromSessionStatus(value: SessionStatus): String = value.name

    @TypeConverter
    fun toSessionStatus(raw: String): SessionStatus = SessionStatus.valueOf(raw)

    @TypeConverter
    fun fromPhotoAnalysisStatus(value: PhotoAnalysisStatus): String = value.name

    @TypeConverter
    fun toPhotoAnalysisStatus(raw: String): PhotoAnalysisStatus = PhotoAnalysisStatus.valueOf(raw)

    @TypeConverter
    fun fromPhotoGroupKind(value: PhotoGroupKind): String = value.name

    @TypeConverter
    fun toPhotoGroupKind(raw: String): PhotoGroupKind = PhotoGroupKind.valueOf(raw)

    @TypeConverter
    fun fromGroupReviewStatus(value: GroupReviewStatus): String = value.name

    @TypeConverter
    fun toGroupReviewStatus(raw: String): GroupReviewStatus = GroupReviewStatus.valueOf(raw)

    @TypeConverter
    fun fromCleanupAction(value: CleanupAction): String = value.name

    @TypeConverter
    fun toCleanupAction(raw: String): CleanupAction = CleanupAction.valueOf(raw)

    @TypeConverter
    fun fromFloatArray(vector: FloatArray?): ByteArray? {
        if (vector == null) return null
        val buffer = ByteBuffer.allocate(vector.size * Float.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
        for (value in vector) {
            buffer.putFloat(value)
        }
        return buffer.array()
    }

    @TypeConverter
    fun toFloatArray(blob: ByteArray?): FloatArray? {
        if (blob == null) return null
        require(blob.size % Float.SIZE_BYTES == 0) {
            "Invalid float32 embedding BLOB byte length: ${blob.size}"
        }
        val floatBuffer = ByteBuffer.wrap(blob)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asFloatBuffer()
        return FloatArray(floatBuffer.remaining()).also { output ->
            floatBuffer.get(output)
        }
    }
}
