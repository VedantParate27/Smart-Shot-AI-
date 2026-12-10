package com.smartshot.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smartshot.ai.data.local.entity.CleanupAuditLogEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for recording and querying privacy-safe [CleanupAuditLogEntity] entries.
 */
@Dao
interface CleanupAuditLogDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: CleanupAuditLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<CleanupAuditLogEntity>): List<Long>

    @Query("SELECT * FROM cleanup_audit_log ORDER BY timestampMillis DESC, logId DESC")
    fun observeAll(): Flow<List<CleanupAuditLogEntity>>

    @Query(
        """
        SELECT COALESCE(
            SUM(
                CASE
                    WHEN action = 'TRASHED' THEN freedBytes
                    WHEN action = 'RESTORED' THEN -freedBytes
                    ELSE 0
                END
            ),
            0
        )
        FROM cleanup_audit_log
        """,
    )
    suspend fun getNetFreedBytes(): Long

    @Query(
        """
        SELECT COALESCE(
            SUM(
                CASE
                    WHEN action = 'TRASHED' THEN freedBytes
                    WHEN action = 'RESTORED' THEN -freedBytes
                    ELSE 0
                END
            ),
            0
        )
        FROM cleanup_audit_log
        """,
    )
    fun observeNetFreedBytes(): Flow<Long>
}
