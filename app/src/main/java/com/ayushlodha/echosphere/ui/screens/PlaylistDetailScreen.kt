package com.ayushlodha.echosphere.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.ayushlodha.echosphere.data.model.Song
import com.ayushlodha.echosphere.ui.components.PlaylistDownloadButton
import com.ayushlodha.echosphere.ui.components.SwipeableSongRow
import com.ayushlodha.echosphere.ui.components.downloadSummary
import com.ayushlodha.echosphere.ui.components.statusById
import com.ayushlodha.echosphere.viewmodel.DownloadViewModel
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel
import com.ayushlodha.echosphere.viewmodel.PlaylistViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val UNDO_MILLIS = 5_000L

fun songCountText(count: Int): String =
    if (count == 1) "1 song" else "$count songs"

@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistViewModel: PlaylistViewModel,
    playerViewModel: PlayerViewModel,
    navController: NavController,
    downloadViewModel: DownloadViewModel = viewModel()
) {
    val songs by playlistViewModel.getSongsInPlaylist(playlistId)
        .collectAsState(initial = emptyList())

    val playlist by playlistViewModel.getPlaylist(playlistId)
        .collectAsState(initial = null)

    val currentSong by playerViewModel.currentSong.collectAsState()

    val downloads by downloadViewModel.downloads.collectAsState(initial = emptyList())
    val downloadStatuses = downloads.statusById()

    var showDeleteDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Removes the song right away, then offers Undo for 5 seconds.
    fun removeWithUndo(song: Song) {
        scope.launch {
            val position = playlistViewModel.removeSongFromPlaylist(playlistId, song.id)
                ?: return@launch

            // Replace the previous bar instead of queueing behind it.
            snackbarHostState.currentSnackbarData?.dismiss()

            val result = withTimeoutOrNull(UNDO_MILLIS) {
                snackbarHostState.showSnackbar(
                    message = "Removed from playlist",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Indefinite
                )
            }
            if (result == SnackbarResult.ActionPerformed) {
                playlistViewModel.restoreSong(playlistId, song.id, position)
            }
        }
    }

    // The Box lets the undo bar float over the bottom of the list.
    Box(modifier = Modifier.fillMaxSize()) {

        Column(modifier = Modifier.fillMaxSize()) {

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
            ) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist?.name ?: "",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = songCountText(songs.size) + downloadSummary(songs, downloadStatuses),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (songs.isNotEmpty()) {
                    IconButton(onClick = { playerViewModel.playShuffled(songs, playlistId) }) {
                        Icon(Icons.Default.Shuffle, contentDescription = "Shuffle play")
                    }
                }
                PlaylistDownloadButton(songs, downloadStatuses, downloadViewModel)

                // Liked Songs is built in, so it cannot be deleted.
                if (playlistId != PlaylistViewModel.LIKED_PLAYLIST_ID) {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete playlist")
                    }
                }
            }

            if (songs.isEmpty()) {
                Text("No songs yet", modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                        SwipeableSongRow(
                            song = song,
                            isCurrent = song.id == currentSong?.id,
                            onClick = { playerViewModel.play(songs, index, playlistId) },
                            onRemove = { removeWithUndo(song) },
                            download = downloadStatuses[song.id]
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete playlist?") },
            text = {
                Text("\"${playlist?.name ?: ""}\" (${songCountText(songs.size)}) will be deleted. This can't be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    playlistViewModel.deletePlaylist(playlistId)
                    navController.popBackStack()
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
