package com.smartshot.ai.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.smartshot.ai.data.local.converter.RoomTypeConverters
import com.smartshot.ai.data.local.dao.AnalysisSessionDao
import com.smartshot.ai.data.local.dao.CleanupAuditLogDao
import com.smartshot.ai.data.local.dao.GroupMemberDao
import com.smartshot.ai.data.local.dao.PhotoDao
import com.smartshot.ai.data.local.dao.PhotoEmbeddingDao
import com.smartshot.ai.data.local.dao.PhotoGroupDao
import com.smartshot.ai.data.local.entity.AnalysisSessionEntity
import com.smartshot.ai.data.local.entity.CleanupAuditLogEntity
import com.smartshot.ai.data.local.entity.GroupMemberEntity
import com.smartshot.ai.data.local.entity.PhotoEmbeddingEntity
import com.smartshot.ai.data.local.entity.PhotoEntity
import com.smartshot.ai.data.local.entity.PhotoGroupEntity

/**
 * Offline Room database for SmartShot AI analysis sessions, photo metrics, grouping results,
 * cleanup audit logs, and optional ML embeddings.
 *
 * Configured with SQLite Write-Ahead Logging (WAL) and excluded from cloud/device backups via
 * `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml`.
 */
@Database(
    entities = [
        AnalysisSessionEntity::class,
        PhotoEntity::class,
        PhotoGroupEntity::class,
        GroupMemberEntity::class,
        CleanupAuditLogEntity::class,
        PhotoEmbeddingEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(RoomTypeConverters::class)
abstract class SmartShotDatabase : RoomDatabase() {

    abstract fun analysisSessionDao(): AnalysisSessionDao
    abstract fun photoDao(): PhotoDao
    abstract fun photoGroupDao(): PhotoGroupDao
    abstract fun groupMemberDao(): GroupMemberDao
    abstract fun cleanupAuditLogDao(): CleanupAuditLogDao
    abstract fun photoEmbeddingDao(): PhotoEmbeddingDao

    companion object {
        const val DATABASE_NAME: String = "smartshot_ai.db"

        @Volatile
        private var instance: SmartShotDatabase? = null

        fun getInstance(context: Context): SmartShotDatabase {
            return instance ?: synchronized(this) {
                instance ?: build(context).also { instance = it }
            }
        }

        fun build(context: Context): SmartShotDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                SmartShotDatabase::class.java,
                DATABASE_NAME,
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
        }
    }
}
