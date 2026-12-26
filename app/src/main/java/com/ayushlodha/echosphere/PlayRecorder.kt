package com.ayushlodha.echosphere

import android.os.SystemClock
import androidx.core.text.HtmlCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.ayushlodha.echosphere.data.local.MIN_PLAY_MS
import com.ayushlodha.echosphere.data.local.PlayEvent
import java.util.UUID

// Key for the playlist id that PlayerViewModel attaches to each MediaItem.
const val EXTRA_PLAYLIST_ID = "playlistId"

// Listens to the player and measures how long each song is really heard.
// Lives in PlaybackService, so it keeps working after the app is swiped away.
class PlayRecorder(
    private val player: Player,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val save: (PlayEvent) -> Unit
) : Player.Listener {

    private var current: PlayEvent? = null
    private var playingSince: Long? = null       // null while paused or loading
    private var lastPlayedSongId: String? = null // to notice loops

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            // Playing again after the song had ended.
            if (current == null) begin(player.currentMediaItem)
            updateDuration()
            playingSince = clock()
        } else {
            // Save on every pause, so little is lost if the app is killed.
            addListenedTime()
            store()
        }
    }

    // Also called when one song repeats.
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        finish()
        begin(mediaItem)
        if (player.isPlaying) playingSince = clock()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) finish()
    }

    // The length is only known once the song has loaded.
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        updateDuration()
    }

    // Save the time so far while the song keeps playing, so Home updates live.
    fun checkpoint() {
        if (playingSince == null) return
        addListenedTime()
        playingSince = clock()
        store()
    }

    // Close the current listen. Also called when the service stops.
    fun finish() {
        addListenedTime()
        store()
        current?.let { event ->
            lastPlayedSongId = if (event.listenedMs >= MIN_PLAY_MS) event.songId else null
        }
        current = null
    }

    private fun begin(item: MediaItem?) {
        if (item == null) return
        current = PlayEvent(
            id = UUID.randomUUID().toString(),
            songId = item.mediaId,
            title = plainText(item.mediaMetadata.title),
            artist = plainText(item.mediaMetadata.artist),
            startedAt = System.currentTimeMillis(),
            listenedMs = 0,
            durationMs = 0,
            looped = item.mediaId == lastPlayedSongId,
            playlistId = playlistIdOf(item)
        )
        updateDuration()
    }

    private fun playlistIdOf(item: MediaItem): Long? {
        val extras = item.mediaMetadata.extras ?: return null
        return if (extras.containsKey(EXTRA_PLAYLIST_ID)) extras.getLong(EXTRA_PLAYLIST_ID) else null
    }

    private fun addListenedTime() {
        val since = playingSince ?: return
        playingSince = null
        current = current?.let { it.copy(listenedMs = it.listenedMs + clock() - since) }
    }

    private fun updateDuration() {
        val event = current ?: return
        val length = player.duration   // negative while unknown
        if (length > 0 && player.currentMediaItem?.mediaId == event.songId) {
            current = event.copy(durationMs = length)
        }
    }

    // Saving again with the same id updates the row.
    private fun store() {
        current?.let { if (it.listenedMs >= 1_000) save(it) }
    }

    // YouTube titles can contain HTML codes, such as &#39; for '
    private fun plainText(text: CharSequence?): String =
        HtmlCompat.fromHtml(text?.toString() ?: "", HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
}