package com.ayushlodha.echosphere.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayushlodha.echosphere.data.LyricLine
import com.ayushlodha.echosphere.data.lyricsQueries
import com.ayushlodha.echosphere.data.model.Song
import com.ayushlodha.echosphere.data.pickLyrics
import com.ayushlodha.echosphere.data.remote.LyricsClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Either lines to show, or a message explaining why there are none.
data class LyricsState(val lines: List<LyricLine> = emptyList(), val message: String = "")

class LyricsViewModel : ViewModel() {

    private val _state = MutableStateFlow(LyricsState())
    val state: StateFlow<LyricsState> = _state.asStateFlow()

    private var loadJob: Job? = null

    // Lyrics already looked up, by song ID. Null means there are none.
    private val found = mutableMapOf<String, List<LyricLine>?>()

    fun showLoading() {
        loadJob?.cancel()
        _state.value = LyricsState(message = "Loading lyrics...")
    }

    fun load(song: Song, durationMs: Long) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                if (song.id !in found) found[song.id] = findLyrics(song, durationMs)
                val lines = found[song.id]
                _state.value =
                    if (lines == null) LyricsState(message = "No lyrics found")
                    else LyricsState(lines)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("LyricsViewModel", "Lyrics failed for ${song.id}", e)
                _state.value = LyricsState(message = "Could not load lyrics")
            }
        }
    }

    // Tries each search until one has the right song.
    private suspend fun findLyrics(song: Song, durationMs: Long): List<LyricLine>? {
        for (query in lyricsQueries(song)) {
            pickLyrics(LyricsClient.api.search(query), song, durationMs)?.let { return it }
        }
        return null
    }
}