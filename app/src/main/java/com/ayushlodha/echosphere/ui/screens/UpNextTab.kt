package com.ayushlodha.echosphere.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ayushlodha.echosphere.ui.components.SongRow
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel

// The mix button, and below it the queue.
@Composable
fun UpNextTab(playerViewModel: PlayerViewModel) {
    Column(modifier = Modifier.fillMaxWidth()) {
        MixButton(playerViewModel)
        QueueList(playerViewModel)
    }
}

// Swaps the queue for songs similar to the current one.
@Composable
private fun MixButton(playerViewModel: PlayerViewModel) {
    val isLoading by playerViewModel.isMixLoading.collectAsState()
    val context = LocalContext.current

    FilledTonalButton(
        onClick = {
            playerViewModel.startMix(
                onNotFound = {
                    Toast.makeText(context, "No mix found for this song", Toast.LENGTH_SHORT).show()
                }
            )
        },
        enabled = !isLoading,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Icon(
            Icons.Default.AutoAwesome,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = if (isLoading) "Finding similar songs..." else "Play a mix of this song",
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

// Every song in the queue, with the current one highlighted. Songs already played
// stay in the list, and tapping any song jumps to it.
@Composable
private fun QueueList(playerViewModel: PlayerViewModel) {
    val songs by playerViewModel.queueSongs.collectAsState()
    val currentSong by playerViewModel.currentSong.collectAsState()

    if (songs.isEmpty()) {
        Text("Nothing in the queue", modifier = Modifier.padding(16.dp))
        return
    }

    // Open at the current song, with the one before it still in view.
    val currentIndex = songs.indexOfFirst { it.id == currentSong?.id }
    val scrollTarget = (currentIndex - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = scrollTarget)

    // Follow along when the current song moves off the screen.
    LaunchedEffect(currentIndex) {
        val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == currentIndex }
        if (!isVisible && !listState.isScrollInProgress) {
            listState.animateScrollToItem(scrollTarget)
        }
    }

    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
        itemsIndexed(songs) { index, song ->
            val isCurrent = index == currentIndex
            SongRow(
                songId = song.id,
                title = song.title,
                detail = song.artist,
                isCurrent = isCurrent,
                enabled = !isCurrent,
                durationSeconds = song.duration,
                onClick = { playerViewModel.jumpTo(song) }
            )
        }
    }
}