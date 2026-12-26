package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaItemEntity::class,
        ItemLinkEntity::class,
        TagEntity::class,
        ItemTagEntity::class,
        FranchiseEntity::class,
        NotePageEntity::class,
        ProgressLogEntity::class,
        MetaCacheEntity::class,
        GhostMemoryEntity::class,
        DraftEntity::class,
        SystemLogEntity::class,
        RadarStateEntity::class,
        SyncQueueEntity::class,
        SettingEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun novaDao(): NovaDao

    companion object {
        const val DB_NAME = "nova_vault.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_progress_log_item_id_at_utc` ON `progress_log` (`item_id`, `at_utc`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `is_auto_generated` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `covered_from_ep` INTEGER")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `covered_to_ep` INTEGER")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `language` TEXT")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `is_partial` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `highlights_json` TEXT")
            }
        }

        @Volatile
        private var INSTANCE: NovaDatabase? = null

        fun getInstance(context: Context): NovaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NovaDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
