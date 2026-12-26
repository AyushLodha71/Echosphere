package com.ayushlodha.echosphere.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// One listen of one song. Title and artist are copied in, so the history
// survives even if the song is removed from every playlist.
@Entity(tableName = "play_events", indices = [Index("startedAt")])
data class PlayEvent(
    @PrimaryKey val id: String,
    val songId: String,
    val title: String,
    val artist: String,
    val startedAt: Long,    // clock time, in ms
    val listenedMs: Long,   // time actually heard, without pauses
    val durationMs: Long,   // length of the song, 0 if unknown
    val looped: Boolean,    // played again right after itself
    val playlistId: Long?   // the playlist it was played from, or null
)