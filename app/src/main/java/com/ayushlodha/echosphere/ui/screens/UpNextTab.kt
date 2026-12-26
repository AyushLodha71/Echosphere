package com.ayushlodha.echosphere.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel

// Every song in the queue, with the current one highlighted. Songs already played
// stay in the list, and tapping any song jumps to it.
@Composable
fun UpNextTab(playerViewModel: PlayerViewModel) {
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isCurrent) { playerViewModel.jumpTo(song) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                AsyncImage(
                    model = "https://i.ytimg.com/vi/${song.id}/hqdefault.jpg",
                    contentDescription = null,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = song.title,
                        color = if (isCurrent)
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}