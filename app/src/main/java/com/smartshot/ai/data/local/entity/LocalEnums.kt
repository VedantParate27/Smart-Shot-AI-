package com.smartshot.ai.data.local.entity

/**
 * Origin of the photos ingested into an [AnalysisSessionEntity].
 */
enum class SessionInputSource {
    PICKER,
    SHARE,
}

/**
 * Lifecycle state of an offline photo analysis session.
 */
enum class SessionStatus {
    CREATED,
    SCANNING,
    ANALYZING,
    GROUPING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

/**
 * Per-photo offline analysis state.
 */
enum class PhotoAnalysisStatus {
    PENDING,
    ANALYZING,
    DONE,
    FAILED,
    SKIPPED,
}

/**
 * Grouping classification assigned by the deduplication/clustering pipeline.
 */
enum class PhotoGroupKind {
    EXACT_DUPLICATE,
    NEAR_DUPLICATE,
    MISC,
}

/**
 * User review disposition for a [PhotoGroupEntity].
 */
enum class GroupReviewStatus {
    UNREVIEWED,
    KEPT,
    TRASHED,
}

/**
 * Audit action recorded in [CleanupAuditLogEntity].
 */
enum class CleanupAction {
    TRASHED,
    RESTORED,
}
