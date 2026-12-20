package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
    version = 1,
    exportSchema = false
)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun novaDao(): NovaDao

    companion object {
        const val DB_NAME = "nova_vault.db"

        @Volatile
        private var INSTANCE: NovaDatabase? = null

        fun getInstance(context: Context): NovaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NovaDatabase::class.java,
                    DB_NAME
                ).build().also { INSTANCE = it }
            }
        }
    }
}
