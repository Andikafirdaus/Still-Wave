package com.example.still_wave_music_player.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [PlayHistory::class, FavoriteSong::class, Playlist::class, PlaylistSong::class, LyricsCache::class],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun playHistoryDao(): PlayHistoryDao
    abstract fun favoriteSongDao(): FavoriteSongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playlistSongDao(): PlaylistSongDao
    abstract fun lyricsCacheDao(): LyricsCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lyrics_cache` (
                        `songKey` TEXT NOT NULL PRIMARY KEY,
                        `type` TEXT NOT NULL,
                        `plainLyrics` TEXT,
                        `syncedLyrics` TEXT,
                        `source` TEXT,
                        `cachedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Migrasi 2 → 3: menambahkan kolom `coverUri` pada tabel `playlists`
         * untuk menyimpan path file sampul custom (lokal, di penyimpanan
         * internal aplikasi). Data lama tidak dihapus; nilai default NULL.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `coverUri` TEXT")
            }
        }

        /**
         * Migrasi 3 → 4: menambahkan kolom `cacheVersion` pada tabel `lyrics_cache`.
         * Versi 2: plain lyrics 6 jam, synced lyrics tanpa expire.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `lyrics_cache` ADD COLUMN `cacheVersion` INTEGER NOT NULL DEFAULT 2")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "still_wave_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}