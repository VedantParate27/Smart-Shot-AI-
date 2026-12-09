package com.parthmore.smartshotai.data.local.db

/**
 * Local Room database holder for SmartShot AI's offline photo index and analysis cache.
 *
 * TODO(Phase 1): Extend `RoomDatabase()`, annotate with
 *  `@Database(entities = [PhotoEntity::class], version = 1, exportSchema = true)`,
 *  and provide via a Hilt `@Module` using `Room.databaseBuilder(...)`.
 * TODO(Phase 2): Add `SimilarityClusterEntity` / `ClusterDao` or relational views as needed.
 */
abstract class SmartShotDatabase {

    abstract fun photoDao(): PhotoDao

    companion object {
        const val DATABASE_NAME: String = "smartshot_ai.db"
    }
}
