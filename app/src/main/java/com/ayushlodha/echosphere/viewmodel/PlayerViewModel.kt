package com.ayushlodha.echosphere.viewmodel

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ayushlodha.echosphere.PlaybackService
import com.ayushlodha.echosphere.data.model.Song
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

    private val _sleepTimerMinutes = MutableStateFlow<Int?>(null)
    val sleepTimerMinutes: StateFlow<Int?> = _sleepTimerMinutes.asStateFlow()

    // The playlist the queue came from, or null (search, home).
    private val _sourcePlaylistId = MutableStateFlow<Long?>(null)
    val sourcePlaylistId: StateFlow<Long?> = _sourcePlaylistId.asStateFlow()

    private var sleepTimerJob: Job? = null
    private var playJob: Job? = null      // resolving the song to play now
    private var prepareJob: Job? = null   // resolving the song that comes after it

    private var queue: List<Song> = emptyList()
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
                        _status.value = "Playback error"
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
    private fun startAt(index: Int, skipFailures: Boolean) {
        // Drop older requests, so a slow one cannot replace this song later.
        playJob?.cancel()
        prepareJob?.cancel()
        controller?.pause()

        val songs = queue
        val attempts = if (skipFailures) songs.size else 1

        playJob = viewModelScope.launch {
            for (offset in 0 until attempts) {
                val songIndex = (index + offset) % songs.size
                val song = songs[songIndex]
                currentIndex = songIndex
                _currentSong.value = song
                _status.value = "Loading..."

                val url = resolveUrl(song) ?: continue

                playUrl(url, song)
                _status.value = ""
                prepareNext()
                return@launch
            }
            _status.value = "Could not play song"
        }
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
    private fun playUrl(url: String, song: Song) {
        val mediaItem = buildMediaItem(url, song)
        controller?.setMediaItem(mediaItem)
        controller?.prepare()
        controller?.play()
    }

    // Build a MediaItem (uri + mediaId + metadata) from a resolved URL and song.
    private fun buildMediaItem(url: String, song: Song): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setArtworkUri(Uri.parse("https://i.ytimg.com/vi/${song.id}/hqdefault.jpg"))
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

        val nextIsReady = playJob?.isActive != true &&
                isLoaded(queue[currentIndex]) &&
                player.hasNextMediaItem()

        if (nextIsReady) {
            player.seekToNextMediaItem()
        } else {
            startAt((currentIndex + 1) % queue.size, skipFailures = true)
        }
    }

    // Skip to the previous song in the queue (manual).
    fun playPrevious() {
        if (currentIndex - 1 < 0) return
        startAt(currentIndex - 1, skipFailures = false)
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        _sleepTimerMinutes.value = minutes
        sleepTimerJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            playJob?.cancel()
            controller?.pause()
            _sleepTimerMinutes.value = null
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerMinutes.value = null
    }

    // Release the controller when the ViewModel is destroyed.
    override fun onCleared() {
        super.onCleared()
        sleepTimerJob?.cancel()
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }
}