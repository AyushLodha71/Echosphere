package com.ayushlodha.echosphere.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ayushlodha.echosphere.data.model.Song

@Database(
    entities = [
        Playlist::class,
        Song::class,
        PlaylistSongCrossRef::class,
        PlayEvent::class,
        Download::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun playlistDao(): PlaylistDao

    abstract fun statsDao(): StatsDao

    abstract fun downloadDao(): DownloadDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        // Adds the listening history. Playlists and songs are not touched.
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `play_events` (" +
                            "`id` TEXT NOT NULL, " +
                            "`songId` TEXT NOT NULL, " +
                            "`title` TEXT NOT NULL, " +
                            "`artist` TEXT NOT NULL, " +
                            "`startedAt` INTEGER NOT NULL, " +
                            "`listenedMs` INTEGER NOT NULL, " +
                            "`durationMs` INTEGER NOT NULL, " +
                            "`looped` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_play_events_startedAt` " +
                            "ON `play_events` (`startedAt`)"
                )
            }
        }

        // Remembers which playlist a song was played from.
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `play_events` ADD COLUMN `playlistId` INTEGER"
                )
            }
        }

        // Adds the list of downloaded songs. Nothing else is touched.
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `downloads` (" +
                            "`songId` TEXT NOT NULL, " +
                            "`title` TEXT NOT NULL, " +
                            "`artist` TEXT NOT NULL, " +
                            "`duration` INTEGER NOT NULL, " +
                            "`status` TEXT NOT NULL, " +
                            "`sizeBytes` INTEGER NOT NULL, " +
                            "`requestedAt` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`songId`))"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "echosphere.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
