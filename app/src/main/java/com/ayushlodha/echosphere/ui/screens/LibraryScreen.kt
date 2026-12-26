package com.ayushlodha.echosphere.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.ayushlodha.echosphere.data.local.DownloadStatus
import com.ayushlodha.echosphere.ui.navigation.Screen
import com.ayushlodha.echosphere.viewmodel.DownloadViewModel
import com.ayushlodha.echosphere.viewmodel.PlaylistViewModel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.IconButton
import com.ayushlodha.echosphere.data.local.Playlist

// Deterministic color from a string, so each playlist card looks distinct
// even without cover art. Same name -> same color every launch.
private fun colorFromName(name: String): Color {
    val hue = (name.hashCode() % 360 + 360) % 360
    return Color.hsv(hue.toFloat(), 0.45f, 0.55f)
}

@Composable
fun LibraryScreen(
    playlistViewModel: PlaylistViewModel,
    navController: NavController,
    modifier: Modifier = Modifier,
    downloadViewModel: DownloadViewModel = viewModel()
) {
    var showDialog by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }

    var playlistToDelete by remember { mutableStateOf<Playlist?>(null) }

    val playlists by playlistViewModel.playlists.collectAsState(initial = emptyList())

    val downloads by downloadViewModel.downloads.collectAsState(initial = emptyList())
    val downloadedCount = downloads.count { it.status == DownloadStatus.DOWNLOADED }

    val songCounts by playlistViewModel.songCounts.collectAsState(initial = emptyMap())

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {

        Text(
            text = "Your Library",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(vertical = 16.dp)
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {

            // Liked — the pinned, distinct first cell.
            item {
                LibraryCard(
                    label = "Liked Songs",
                    onClick = { navController.navigate(Screen.Playlist.createRoute(1L)) },
                    subtitle = songCountText(songCounts[PlaylistViewModel.LIKED_PLAYLIST_ID] ?: 0),

                    ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF6C63FF), Color(0xFFB388FF))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }
            }

            // Downloads — everything that plays without internet.
            item {
                LibraryCard(
                    label = "Downloads",
                    onClick = { navController.navigate(Screen.Downloads.route) },
                    subtitle = songCountText(downloadedCount)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF00897B), Color(0xFF4DB6AC))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }
            }

            // New playlist — an action cell that opens the dialog.
            item {
                LibraryCard(
                    label = "New playlist",
                    onClick = { showDialog = true },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // User playlists.
            items(playlists) { playlist ->
                LibraryCard(
                    label = playlist.name,
                    onClick = { navController.navigate(Screen.Playlist.createRoute(playlist.id)) },
                    subtitle = songCountText(songCounts[playlist.id] ?: 0),
                    onDelete = { playlistToDelete = playlist },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colorFromName(playlist.name)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("New playlist") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (text.isNotBlank()) {
                            playlistViewModel.createPlaylist(text.trim())
                            text = ""
                            showDialog = false
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    text = ""
                    showDialog = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    playlistToDelete?.let { playlist ->
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            title = { Text("Delete playlist?") },
            text = {
                Text("\"${playlist.name}\" (${songCountText(songCounts[playlist.id] ?: 0)}) will be deleted. This can't be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    playlistViewModel.deletePlaylist(playlist.id)
                    playlistToDelete = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

}

// One grid cell: square art area (the content lambda) + a name label below.
@Composable
private fun LibraryCard(
    label: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    onDelete: (() -> Unit)? = null,
    art: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
        ) {
            art()
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete $label", tint = Color.White)
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
        )

        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
