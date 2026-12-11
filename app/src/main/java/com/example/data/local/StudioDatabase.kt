package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        StudioProjectEntity::class,
        ChatMessageEntity::class,
        VideoProjectEntity::class,
        VideoSceneEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun projectDao(): StudioProjectDao
    abstract fun chatDao(): ChatMessageDao
    abstract fun videoDao(): VideoProjectDao

    companion object {
        @Volatile
        private var INSTANCE: StudioDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS video_projects (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        topicPrompt TEXT NOT NULL,
                        styleId TEXT NOT NULL,
                        aspectRatioId TEXT NOT NULL,
                        backendModelId TEXT NOT NULL,
                        backendServerMode TEXT NOT NULL,
                        backendUrl TEXT NOT NULL,
                        targetDurationSec INTEGER NOT NULL,
                        sceneDurationSec INTEGER NOT NULL,
                        fullScript TEXT NOT NULL,
                        voiceoverUri TEXT NOT NULL,
                        musicUri TEXT NOT NULL,
                        musicVolume REAL NOT NULL,
                        subtitlesEnabled INTEGER NOT NULL,
                        finalMp4Path TEXT NOT NULL,
                        jobStatus TEXT NOT NULL,
                        lastError TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS video_scenes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        projectId INTEGER NOT NULL,
                        sceneIndex INTEGER NOT NULL,
                        startSec INTEGER NOT NULL,
                        endSec INTEGER NOT NULL,
                        narrationText TEXT NOT NULL,
                        subtitleText TEXT NOT NULL,
                        videoPrompt TEXT NOT NULL,
                        visualMood TEXT NOT NULL,
                        clipLocalPath TEXT NOT NULL,
                        clipSource TEXT NOT NULL,
                        status TEXT NOT NULL,
                        errorMessage TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_video_scenes_projectId ON video_scenes (projectId)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE video_projects ADD COLUMN generationMode TEXT NOT NULL DEFAULT 't2v'"
                )
                db.execSQL(
                    "ALTER TABLE video_scenes ADD COLUMN generationMode TEXT NOT NULL DEFAULT 't2v'"
                )
                db.execSQL(
                    "ALTER TABLE video_scenes ADD COLUMN clipDurationSec INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE video_scenes ADD COLUMN referenceImagePath TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        fun getInstance(context: Context): StudioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudioDatabase::class.java,
                    "ai_studio_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
