package com.ayushlodha.echosphere.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ayushlodha.echosphere.viewmodel.LyricsViewModel
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay

// The lyrics of the current song. With timed lyrics, the line being sung is
// highlighted and kept in view, and tapping a line jumps to it.
@Composable
fun LyricsTab(
    playerViewModel: PlayerViewModel,
    lyricsViewModel: LyricsViewModel = viewModel()
) {
    val song by playerViewModel.currentSong.collectAsState()
    val progress by playerViewModel.progress.collectAsState()
    val state by lyricsViewModel.state.collectAsState()

    // The length picks the right version of a song, so wait until it is known.
    // After that, keep the position fresh so the highlight is on time.
    LaunchedEffect(song?.id) {
        val current = song ?: return@LaunchedEffect
        lyricsViewModel.showLoading()

        var isLoaded = false
        while (true) {
            playerViewModel.refreshProgress()
            val durationMs = playerViewModel.progress.value.durationMs
            if (!isLoaded && durationMs > 0) {
                lyricsViewModel.load(current, durationMs)
                isLoaded = true
            }
            delay(200)
        }
    }

    if (state.lines.isEmpty()) {
        Text(state.message, modifier = Modifier.padding(16.dp))
        return
    }

    // A new song starts at the top again.
    val listState = key(state.lines) { rememberLazyListState() }

    // -1 before the first line, or when the lyrics have no timing.
    val currentLine = state.lines.indexOfLast { line ->
        line.timeMs != null && line.timeMs <= progress.positionMs
    }

    LaunchedEffect(listState, currentLine) {
        // Leave the list alone while a finger is scrolling it.
        if (currentLine >= 0 && !listState.isScrollInProgress) {
            listState.animateScrollToItem((currentLine - 3).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(state.lines) { index, line ->
            val timeMs = line.timeMs
            Text(
                text = if (timeMs != null && line.text.isEmpty()) "♪" else line.text,
                style = MaterialTheme.typography.titleMedium,
                color = when {
                    timeMs == null -> MaterialTheme.colorScheme.onSurface
                    index == currentLine -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = timeMs != null) {
                        timeMs?.let { playerViewModel.seekTo(it) }
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}