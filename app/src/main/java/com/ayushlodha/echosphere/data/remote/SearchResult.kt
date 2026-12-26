package com.ayushlodha.echosphere.data.remote

import com.ayushlodha.echosphere.data.model.Song

data class SearchResult(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailId: String?,
    val duration: Long = 0L   // seconds, 0 when the backend did the search
)

fun SearchResult.toSong(): Song {
    return Song(
        id = this.id,
        title = this.title,
        artist = this.artist,
        thumbnailId = this.thumbnailId,
        duration = this.duration,
        streamUrl = null
    )
}