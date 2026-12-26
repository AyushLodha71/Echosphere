package com.ayushlodha.echosphere.viewmodel

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ayushlodha.echosphere.EXTRA_PLAYLIST_ID
import com.ayushlodha.echosphere.PlaybackService
import com.ayushlodha.echosphere.data.model.Song
import com.ayushlodha.echosphere.data.pickRecommendations
import com.ayushlodha.echosphere.data.remote.RetrofitClient
import com.ayushlodha.echosphere.data.remote.YoutubeExtractor
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "PlayerViewModel"

// How long to wait for the backend before extracting on the phone instead.
private const val BACKEND_TIMEOUT_MS = 5_000L

// With this many songs or fewer left, more recommendations are added.
private const val EXTEND_WHEN_LEFT = 3

// Where the current song is, for the progress bars. Length is 0 while unknown.
data class Progress(val positionMs: Long = 0, val durationMs: Long = 0)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private var controller: MediaController? = null
    private val controllerFuture: ListenableFuture<MediaController>

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _repeatOne = MutableStateFlow(false)
    val repeatOne: StateFlow<Boolean> = _repeatOne.asStateFlow()

    // Time until the sleep timer stops the music, or null when it is off.
    private val _sleepTimeLeftMs = MutableStateFlow<Long?>(null)
    val sleepTimeLeftMs: StateFlow<Long?> = _sleepTimeLeftMs.asStateFlow()

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    // The playlist the queue came from, or null (search, home).
    private val _sourcePlaylistId = MutableStateFlow<Long?>(null)
    val sourcePlaylistId: StateFlow<Long?> = _sourcePlaylistId.asStateFlow()

    private var sleepTimerJob: Job? = null
    private var playJob: Job? = null      // resolving the song to play now
    private var prepareJob: Job? = null   // resolving the song that comes after it

    private var extendJob: Job? = null    // finding more songs to recommend

    // Search results to fall back on when YouTube has no mix. Null means the
    // queue is a fixed list, such as a playlist, and should not grow.
    private var searchResults: List<Song>? = null

    // The song already retried with a phone link after a playback error.
    private var retriedOnPhone: String? = null

    // The whole queue, played songs included, for the Up next list.
    private val _queueSongs = MutableStateFlow<List<Song>>(emptyList())
    val queueSongs: StateFlow<List<Song>> = _queueSongs.asStateFlow()

    // True while startMix() is looking for songs.
    private val _isMixLoading = MutableStateFlow(false)
    val isMixLoading: StateFlow<Boolean> = _isMixLoading.asStateFlow()

    private var queue: List<Song> = emptyList()
        set(value) {
            field = value
            _queueSongs.value = value
        }
    private var currentIndex: Int = 0

    init {
        val sessionToken = SessionToken(
            application,
            ComponentName(application, PlaybackService::class.java)
        )
        controllerFuture = MediaController.Builder(application, sessionToken).buildAsync()
        controllerFuture.addListener(
            {
                val newController = controllerFuture.get()
                controller = newController

                newController.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _isPlaying.value = isPlaying
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        // Nothing left to play: either the end of the queue, or the next
                        // song was not ready in time. Continue, looping back to the start.
                        if (playbackState == Player.STATE_ENDED &&
                            !_repeatOne.value &&
                            queue.isNotEmpty() &&
                            playJob?.isActive != true
                        ) {
                            startAt((currentIndex + 1) % queue.size, skipFailures = true)
                        }
                    }

                    override fun onMediaItemTransition(
                        mediaItem: MediaItem?,
                        reason: Int
                    ) {
                        // While loading a new song, startAt() already set the state.
                        if (playJob?.isActive == true) return

                        // Derive the true index from what's actually playing, so it never drifts
                        // regardless of who triggered the move (auto, notification, in-app).
                        val index = queue.indexOfFirst { it.id == mediaItem?.mediaId }
                        if (index == -1) {
                            _currentSong.value = mediaItem?.let { songFromMediaItem(it) }
                            return
                        }
                        currentIndex = index
                        _currentSong.value = queue[index]

                        // Only a real move needs a new look-ahead, not a repeat of the same song.
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                            reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                        ) {
                            prepareNext()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        Log.e(TAG, "Playback error: ${error.message}", error)
                        retryOnPhone()
                    }
                })

                // Reconnecting to a live session: repopulate state from the controller.
                val existing = newController.currentMediaItem
                if (existing != null) {
                    _currentSong.value = songFromMediaItem(existing)
                    _isPlaying.value = newController.isPlaying
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    // Rebuild a Song from a MediaItem (duration/streamUrl are not recoverable).
    private fun songFromMediaItem(item: MediaItem): Song {
        val meta = item.mediaMetadata
        return Song(
            id = item.mediaId,
            title = meta.title?.toString() ?: "",
            artist = meta.artist?.toString() ?: "",
            thumbnailId = item.mediaId,
            duration = 0L,
            streamUrl = null
        )
    }

    // Play a single song as a one-item queue.
    fun play(song: Song) {
        play(listOf(song), 0)
    }

    // Set the queue and start playing from startIndex.
    fun play(songs: List<Song>, startIndex: Int, playlistId: Long? = null) {
        if (songs.isEmpty()) return

        _sourcePlaylistId.value = playlistId
        extendJob?.cancel()
        searchResults = null
        queue = songs

        // Tapping the paused song resumes it, but the queue behind it may have changed.
        if (isLoaded(songs[startIndex]) && controller?.isPlaying == false) {
            playJob?.cancel()
            currentIndex = startIndex
            _currentSong.value = songs[startIndex]
            _status.value = ""
            controller?.play()
            prepareNext()
            return
        }

        startAt(startIndex, skipFailures = false)
    }

    // Play a song picked from search, followed by songs similar to it.
    fun playWithRecommendations(song: Song, results: List<Song>) {
        play(song)
        searchResults = results
        extendQueue()
    }

    // Add similar songs when the queue is nearly over. They are based on the song
    // playing now, so the suggestions follow what is actually being listened to.
    private fun extendQueue() {
        val fallback = searchResults ?: return
        val songsLeft = queue.size - 1 - currentIndex
        if (songsLeft > EXTEND_WHEN_LEFT || extendJob?.isActive == true) return

        val song = queue[currentIndex]
        extendJob = viewModelScope.launch {
            val more = pickRecommendations(mixFor(song), queue)
                .ifEmpty { pickRecommendations(fallback, queue).take(5) }
            Log.i(TAG, "Added ${more.size} songs similar to ${song.title}")
            if (more.isEmpty()) return@launch

            queue = queue + more

            // The song playing may have had nothing after it until now.
            if (playJob?.isActive != true &&
                prepareJob?.isActive != true &&
                controller?.hasNextMediaItem() == false
            ) {
                prepareNext()
            }
        }
    }

    // Replace the queue with songs similar to the current one, which keeps playing.
    // If there are none, the queue stays as it was.
    fun startMix(onNotFound: () -> Unit) {
        val seed = _currentSong.value ?: return

        extendJob?.cancel()
        _isMixLoading.value = true
        extendJob = viewModelScope.launch {
            try {
                val mix = mixFor(seed)

                // If a song is still loading, let it finish with the old queue.
                while (playJob?.isActive == true) playJob?.join()

                // Usually still the seed, unless the song changed in the meantime.
                val current = _currentSong.value ?: return@launch
                val similar = pickRecommendations(mix, listOf(seed, current))
                Log.i(TAG, "Mix of ${seed.title} has ${similar.size} songs")
                if (similar.isEmpty()) {
                    onNotFound()
                    return@launch
                }

                _sourcePlaylistId.value = null     // no longer playing the playlist
                searchResults = emptyList()        // lets the queue keep growing
                queue = listOf(current) + similar
                currentIndex = 0
                prepareNext()                      // swaps out the old next song
            } finally {
                _isMixLoading.value = false
            }
        }
    }

    private suspend fun mixFor(song: Song): List<Song> =
        try {
            YoutubeExtractor.getMix(song.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No mix for ${song.id}", e)
            emptyList()
        }

    // True if the player is holding this song and can play it right now.
    // False after an error or at the end of the song.
    private fun isLoaded(song: Song): Boolean {
        val player = controller ?: return false
        return player.currentMediaItem?.mediaId == song.id &&
                (player.playbackState == Player.STATE_READY ||
                        player.playbackState == Player.STATE_BUFFERING)
    }

    // Load and play queue[index]. With skipFailures, a song that cannot be
    // resolved is skipped, trying each song in the queue at most once.
    // With onPhone, the backend is not asked. startMs is where in the song to begin.
    private fun startAt(
        index: Int,
        skipFailures: Boolean,
        onPhone: Boolean = false,
        startMs: Long = 0
    ) {
        // Drop older requests, so a slow one cannot replace this song later.
        playJob?.cancel()
        prepareJob?.cancel()
        controller?.pause()
        if (!onPhone) retriedOnPhone = null

        val songs = queue
        val attempts = if (skipFailures) songs.size else 1

        playJob = viewModelScope.launch {
            for (offset in 0 until attempts) {
                val songIndex = (index + offset) % songs.size
                val song = songs[songIndex]
                currentIndex = songIndex
                _currentSong.value = song
                _status.value = "Loading..."

                val url = (if (onPhone) extractedUrl(song) else resolveUrl(song)) ?: continue

                playUrl(url, song, startMs)
                _status.value = ""
                prepareNext()
                return@launch
            }
            _status.value = "Could not play song"
        }
    }

    // A saved link can stop working, for example when the storage reaches its
    // daily limit. Try the song once more, this time with a link from the phone.
    private fun retryOnPhone() {
        val song = _currentSong.value
        val isInQueue = song != null && queue.getOrNull(currentIndex)?.id == song.id

        if (song == null || !isInQueue || retriedOnPhone == song.id) {
            _status.value = "Playback error"
            return
        }
        retriedOnPhone = song.id
        startAt(
            index = currentIndex,
            skipFailures = false,
            onPhone = true,
            startMs = controller?.currentPosition?.coerceAtLeast(0) ?: 0
        )
    }

    // Backend cache first. On a miss, error or timeout, extract on the phone.
    private suspend fun resolveUrl(song: Song): String? =
        cachedUrl(song) ?: extractedUrl(song)

    private suspend fun cachedUrl(song: Song): String? =
        try {
            withTimeoutOrNull(BACKEND_TIMEOUT_MS) {
                val response = RetrofitClient.api.getStream(
                    youtubeId = song.id,
                    title = song.title,
                    artist = song.artist
                )
                if (response.isSuccessful) response.body()?.streamUrl else null
            }
        } catch (e: CancellationException) {
            throw e   // we cancelled it ourselves, so this is not a failure
        } catch (e: Exception) {
            Log.w(TAG, "Backend lookup failed for ${song.id}", e)
            null
        }

    private suspend fun extractedUrl(song: Song): String? =
        try {
            YoutubeExtractor.getAudioUrl(song.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Extraction failed for ${song.id}", e)
            null
        }

    // Start playback of a resolved URL as the sole current item.
    private fun playUrl(url: String, song: Song, startMs: Long) {
        val mediaItem = buildMediaItem(url, song)
        controller?.setMediaItem(mediaItem, startMs)
        controller?.prepare()
        controller?.play()
    }

    // Build a MediaItem (uri + mediaId + metadata) from a resolved URL and song.
    private fun buildMediaItem(url: String, song: Song): MediaItem {
        Log.i(TAG, "${song.title} from ${Uri.parse(url).host}")

        // Lets PlaybackService record which playlist the song was played from.
        val extras = Bundle()
        _sourcePlaylistId.value?.let { extras.putLong(EXTRA_PLAYLIST_ID, it) }

        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setArtworkUri(Uri.parse("https://i.ytimg.com/vi/${song.id}/hqdefault.jpg"))
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setUri(url)
            .setMediaId(song.id)
            .setMediaMetadata(metadata)
            .build()
    }

    // Queue the next playable song behind the current one, so auto-advance is
    // seamless. Safe to call twice: it replaces whatever was queued before.
    private fun prepareNext() {
        prepareJob?.cancel()

        val player = controller ?: return
        val following = player.currentMediaItemIndex + 1
        if (following < player.mediaItemCount) {
            player.removeMediaItems(following, player.mediaItemCount)
        }

        val upcoming = queue.drop(currentIndex + 1)
        prepareJob = viewModelScope.launch {
            for (song in upcoming) {
                val url = resolveUrl(song) ?: continue
                controller?.addMediaItem(buildMediaItem(url, song))
                return@launch
            }
        }
        extendQueue()
    }

    // Toggle between play and pause. After an error, play loads the song again.
    fun togglePlayPause() {
        val player = controller ?: return
        val song = _currentSong.value ?: return
        if (playJob?.isActive == true) return   // still loading

        if (player.isPlaying) {
            player.pause()
        } else if (isLoaded(song)) {
            player.play()
        } else {
            if (queue.isEmpty()) {
                queue = listOf(song)
                currentIndex = 0
            }
            startAt(currentIndex, skipFailures = false)
        }
    }

    // The player does not announce its position, so the screens showing a
    // progress bar call this twice a second.
    fun refreshProgress() {
        val player = controller
        val songId = _currentSong.value?.id
        val isLoading = playJob?.isActive == true

        _progress.value =
            if (player == null || isLoading || player.currentMediaItem?.mediaId != songId) {
                Progress()
            } else {
                Progress(
                    positionMs = player.currentPosition.coerceAtLeast(0),
                    durationMs = player.duration.coerceAtLeast(0)   // negative while unknown
                )
            }
    }

    fun seekTo(positionMs: Long) {
        val song = _currentSong.value ?: return
        if (isLoaded(song)) controller?.seekTo(positionMs)
        refreshProgress()
    }

    fun toggleRepeatOne() {
        val newValue = !_repeatOne.value
        _repeatOne.value = newValue
        controller?.repeatMode =
            if (newValue) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    // Skip to the next song in the queue (manual), looping at the end.
    fun playNext() {
        if (queue.isEmpty()) return
        val player = controller ?: return

        // Similar songs are still loading, so there is no next song yet.
        if (currentIndex == queue.lastIndex && extendJob?.isActive == true) return

        val nextIsReady = playJob?.isActive != true &&
                isLoaded(queue[currentIndex]) &&
                player.hasNextMediaItem()

        if (nextIsReady) {
            player.seekToNextMediaItem()
        } else {
            startAt((currentIndex + 1) % queue.size, skipFailures = true)
        }
    }

    // Play a song picked from the Up next list, before or after the current one.
    fun jumpTo(song: Song) {
        val index = queue.indexOfFirst { it.id == song.id }
        if (index == -1) return

        // The very next song is usually loaded already.
        if (index == currentIndex + 1) playNext()
        else startAt(index, skipFailures = false)
    }

    // Skip to the previous song in the queue (manual).
    fun playPrevious() {
        if (currentIndex - 1 < 0) return
        startAt(currentIndex - 1, skipFailures = false)
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        val endsAt = SystemClock.elapsedRealtime() + minutes * 60_000L

        sleepTimerJob = viewModelScope.launch {
            while (true) {
                // Compared with the clock each time, so small delays never add up.
                val left = endsAt - SystemClock.elapsedRealtime()
                if (left <= 0) break
                _sleepTimeLeftMs.value = left
                delay(minOf(left, 1_000L))
            }
            playJob?.cancel()
            controller?.pause()
            _sleepTimeLeftMs.value = null
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimeLeftMs.value = null
    }

    // Release the controller when the ViewModel is destroyed.
    override fun onCleared() {
        super.onCleared()
        sleepTimerJob?.cancel()
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }
}