package com.ayushlodha.echosphere.data

import com.ayushlodha.echosphere.data.model.Song
import com.ayushlodha.echosphere.data.remote.LyricsResult
import kotlin.math.abs

// timeMs is when the line is sung, or null when the lyrics have no timing.
data class LyricLine(val timeMs: Long?, val text: String)

// Within this many seconds, it is taken to be the same recording.
private const val SAME_LENGTH_SECONDS = 3.0

// What to search for, best first. A search only finds songs containing every word
// in it, so extra words that are not on lrclib.net mean no results.
fun lyricsQueries(song: Song): List<String> {
    val names = nameParts(song.title)
    if (names.isEmpty()) return emptyList()

    // "Artist - Song" says it all. If the artist is written differently there,
    // try each part alone.
    if (names.size > 1) return listOf(names.joinToString(" ")) + names

    // "Kesariya | Brahmastra | Arijit Singh": the artist is the channel or one of
    // the details. The name alone comes last, since many songs can share it.
    val name = names.first()
    val channel = words(song.artist.removeSuffix(" - Topic"))
    val details = song.title.split("|").drop(1).map { nameParts(it).joinToString(" ") }

    return (listOf(channel) + details.take(3))
        .filter { it.isNotEmpty() }
        .map { "$name $it" }
        .plus(name)
        .distinct()
}

// Picks the right song from the search results and returns its lyrics, or null.
// Showing nothing is better than showing another song's lyrics.
fun pickLyrics(results: List<LyricsResult>, song: Song, durationMs: Long): List<LyricLine>? {
    val names = nameParts(song.title)
    val about = " ${words("${song.title} ${song.artist}")} "

    class Match(val result: LyricsResult, val sameArtist: Boolean, val lengthDiff: Double) {
        val sameLength = lengthDiff <= SAME_LENGTH_SECONDS
        val isTimed = sameLength && !result.syncedLyrics.isNullOrBlank()
    }

    val best = results
        .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
        .filter { isNamed(it.trackName.orEmpty(), names) }
        .map { result ->
            Match(
                result = result,
                sameArtist = artistsIn(result.artistName.orEmpty()).any { " $it " in about },
                lengthDiff = abs((result.duration ?: 0.0) - durationMs / 1000.0)
            )
        }
        .filter { it.sameArtist || it.sameLength }
        .sortedWith(
            compareByDescending<Match> { it.sameArtist }
                .thenByDescending { it.isTimed }
                .thenBy { it.lengthDiff }
        )
        .firstOrNull() ?: return null

    // Another edit of the song has the same words, but not at the same times.
    val timed = parseTimed(best.result.syncedLyrics.orEmpty())
    if (best.isTimed && timed.isNotEmpty()) return timed

    val plain = best.result.plainLyrics?.takeIf { it.isNotBlank() }
        ?: timed.joinToString("\n") { it.text }
    return plain.trim().lines().map { LyricLine(null, it.trim()) }
}

// True if the track is the song named in the title. The title can hold more than
// the name, like "Jaan Ban Gaye Ho" for "Jaan Ban Gaye".
private fun isNamed(trackName: String, names: Set<String>): Boolean {
    val track = nameParts(trackName).firstOrNull() ?: return false
    return names.any { name ->
        name == track ||
                (track.contains(" ") && " $track " in " $name ") ||
                (name.contains(" ") && " $name " in " $track ")
    }
}

private fun artistsIn(artistName: String): List<String> =
    artistName.split(",", "&", ";", "/", " feat. ", " ft. ", " and ", " x ")
        .map { words(it) }
        .filter { it.length > 2 }

private fun words(text: String): String =
    text.lowercase()
        .replace("&#39;", "").replace("&quot;", " ").replace("&amp;", " ")
        .replace("'", "").replace("’", "")
        .replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ")
        .trim()

private val TIME = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")

// "[01:02.50] text" -> LyricLine(62500, "text")
private fun parseTimed(synced: String): List<LyricLine> =
    synced.lines()
        .flatMap { line ->
            val text = line.replace(TIME, "").trim()
            TIME.findAll(line).map { time ->
                val (minutes, seconds, fraction) = time.destructured
                val ms = fraction.padEnd(3, '0').take(3).toLong()
                LyricLine(minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + ms, text)
            }
        }
        .sortedBy { it.timeMs }