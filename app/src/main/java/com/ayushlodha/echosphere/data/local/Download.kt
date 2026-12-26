package com.ayushlodha.echosphere.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import com.ayushlodha.echosphere.data.model.Song
import kotlinx.coroutines.flow.Flow

enum class DownloadStatus { QUEUED, DOWNLOADED, FAILED }

// A song saved on the phone, or waiting to be. The audio itself is a file, see SongFiles.
@Entity(tableName = "downloads")
data class Download(
    @PrimaryKey val songId: String,
    val title: String,
    val artist: String,
    val duration: Long,
    val status: DownloadStatus,
    val sizeBytes: Long,
    val requestedAt: Long
)

fun Download.toSong() = Song(
    id = songId,
    title = title,
    artist = artist,
    thumbnailId = songId,
    duration = duration,
    streamUrl = null
)

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY title COLLATE NOCASE ASC")
    fun getAll(): Flow<List<Download>>

    // Songs already downloaded or waiting are left alone. Failed ones are tried again.
    @Transaction
    suspend fun request(songs: List<Song>) {
        val now = System.currentTimeMillis()
        songs.forEach { song ->
            insert(
                Download(
                    songId = song.id,
                    title = song.title,
                    artist = song.artist,
                    duration = song.duration,
                    status = DownloadStatus.QUEUED,
                    sizeBytes = 0,
                    requestedAt = now
                )
            )
            retryIfFailed(song.id)
        }
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(download: Download)

    @Query("UPDATE downloads SET status = 'QUEUED' WHERE songId = :songId AND status = 'FAILED'")
    suspend fun retryIfFailed(songId: String)

    @Query("SELECT * FROM downloads WHERE status = 'QUEUED' ORDER BY requestedAt, title LIMIT 1")
    suspend fun getNextQueued(): Download?

    // Returns 0 if the download was removed in the meantime.
    @Query("UPDATE downloads SET status = :status, sizeBytes = :sizeBytes WHERE songId = :songId")
    suspend fun setResult(songId: String, status: DownloadStatus, sizeBytes: Long): Int

    @Query("SELECT songId FROM downloads WHERE status = 'DOWNLOADED'")
    suspend fun getDownloadedIds(): List<String>

    @Query("DELETE FROM downloads WHERE songId = :songId")
    suspend fun delete(songId: String)

    @Transaction
    suspend fun deleteAll(songIds: List<String>) {
        songIds.forEach { delete(it) }
    }
}
