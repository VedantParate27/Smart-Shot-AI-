package com.smartshot.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Privacy-safe audit trail of trash/restore actions keyed by SHA-256 [contentHash] and byte
 * count, avoiding retention of raw images, URIs, or OCR text.
 */
@Entity(tableName = "cleanup_audit_log")
data class CleanupAuditLogEntity(
    @PrimaryKey(autoGenerate = true)
    val logId: Long = 0L,
    val contentHash: String,
    val action: CleanupAction,
    val freedBytes: Long,
    val timestampMillis: Long,
)
