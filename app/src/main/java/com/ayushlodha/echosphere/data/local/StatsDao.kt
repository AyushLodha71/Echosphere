package com.ayushlodha.echosphere.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// A listen counts as a play after 30 seconds. Shorter ones are kept as skips.
const val MIN_PLAY_MS = 30_000L

@Dao
interface StatsDao {

    // Not suspend: PlaybackService calls it from its own background thread.
    @Upsert
    fun save(event: PlayEvent)

    // Ranges include :from and exclude :to.
    @Query(
        """
        SELECT
            COALESCE(SUM(listenedMs), 0) AS listenedMs,
            COALESCE(SUM(listenedMs >= $MIN_PLAY_MS), 0) AS plays,
            COUNT(DISTINCT CASE WHEN listenedMs >= $MIN_PLAY_MS THEN songId END) AS uniqueSongs
        FROM play_events
        WHERE startedAt >= :from AND startedAt < :to
        """
    )
    fun getSummary(from: Long, to: Long): Flow<ListeningSummary>

    @Query(
        """
        SELECT
            songId,
            MAX(title) AS title,
            MAX(artist) AS artist,
            COUNT(*) AS plays,
            SUM(looped) AS loops,
            SUM(listenedMs) AS listenedMs
        FROM play_events
        WHERE startedAt >= :from AND startedAt < :to AND listenedMs >= $MIN_PLAY_MS
        GROUP BY songId
        ORDER BY plays DESC, listenedMs DESC
        """
    )
    fun getTopSongs(from: Long, to: Long): Flow<List<SongStats>>

    // The playlist with the most listening time, or null. Deleted ones are left out.
    @Query(
        """
        SELECT playlists.name AS name, SUM(play_events.listenedMs) AS listenedMs
        FROM play_events
        INNER JOIN playlists ON playlists.id = play_events.playlistId
        WHERE play_events.startedAt >= :from AND play_events.startedAt < :to
        GROUP BY playlists.id
        ORDER BY listenedMs DESC
        LIMIT 1
        """
    )
    fun getTopPlaylist(from: Long, to: Long): Flow<PlaylistStats?>
}

// Results of the queries above. Not @Entity, so these are not tables.
data class ListeningSummary(
    val listenedMs: Long = 0,
    val plays: Int = 0,
    val uniqueSongs: Int = 0
)

data class PlaylistStats(
    val name: String,
    val listenedMs: Long
)

data class SongStats(
    val songId: String,
    val title: String,
    val artist: String,
    val plays: Int,
    val loops: Int,
    val listenedMs: Long
)