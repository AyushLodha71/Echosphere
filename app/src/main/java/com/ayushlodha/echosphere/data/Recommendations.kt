package com.ayushlodha.echosphere.data

import com.ayushlodha.echosphere.data.model.Song

// Leaves out Shorts and clips, and hour-long mixes and full albums.
private val SONG_SECONDS = 61L..600L

// Chooses which suggested songs to add behind the queue. Drops anything already
// in it, other uploads of the same song, and videos that are not song length.
fun pickRecommendations(suggestions: List<Song>, queue: List<Song>): List<Song> {
    val ids = queue.map { it.id }.toMutableSet()
    val names = queue.map { nameParts(it.title) }.toMutableList()
    val picked = mutableListOf<Song>()

    for (song in suggestions) {
        // Search results do not say how long they are, so 0 means unknown.
        if (song.duration != 0L && song.duration !in SONG_SECONDS) continue
        if (song.id in ids) continue

        val name = nameParts(song.title)
        if (names.any { isSameSong(it, name) }) continue

        ids += song.id
        names += name
        picked += song
    }
    return picked
}

// "Artist - Song" and "Song" are the same song, "Artist - Other song" is not.
private fun isSameSong(a: Set<String>, b: Set<String>): Boolean = when {
    a.isEmpty() || b.isEmpty() -> false
    a.size == 1 -> a.first() in b
    b.size == 1 -> b.first() in a
    else -> a == b
}

private val BRACKETS = Regex("""\([^)]*\)|\[[^]]*]|【[^】]*】""")
private val FEATURING = Regex("""\s(ft|feat|featuring)\b.*""")
private val SEPARATOR = Regex("""\s[-–—]\s|:\s""")
private val NOT_LETTERS = Regex("""[^\p{L}\p{M}\p{N}]+""")

// Words that describe the upload, not the song.
private val EXTRA_WORDS = setOf(
    "official", "video", "audio", "music", "lyrics", "lyric", "lyrical", "song", "full",
    "hd", "4k", "8k", "version", "slowed", "reverb", "lofi", "live", "cover", "remix", "with",
    "remastered", "visualizer", "visualiser", "title", "track"
)

// The names in a title, without the extras:
// "Arijit Singh - Tum Hi Ho (Official Video) | Aashiqui 2" -> [arijit singh, tum hi ho]
// Also used to look up lyrics.
fun nameParts(title: String): Set<String> {
    val name = title.lowercase()
        .replace("&#39;", "'").replace("&quot;", " ").replace("&amp;", " ")
        .replace(BRACKETS, " ")
        .split("|").firstOrNull { it.isNotBlank() } ?: return emptySet()

    return name.split(SEPARATOR)
        .map { part ->
            part.replace(FEATURING, "")
                .replace("'", "").replace("’", "")
                .split(NOT_LETTERS)
                .filter { it.isNotEmpty() && it !in EXTRA_WORDS }
                .joinToString(" ")
        }
        .filter { it.isNotEmpty() }
        .toSet()
}