package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        FavoriteEntity::class,
        CustomEqPresetEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class BenMusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao

    companion object {
        @Volatile
        private var INSTANCE: BenMusicDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN folderPath TEXT NOT NULL DEFAULT 'Musique'")
                db.execSQL("ALTER TABLE tracks ADD COLUMN folderName TEXT NOT NULL DEFAULT 'Musique'")
                db.execSQL("ALTER TABLE tracks ADD COLUMN filePath TEXT")
            }
        }

        fun getInstance(context: Context): BenMusicDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BenMusicDatabase::class.java,
                    "ben_music.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
