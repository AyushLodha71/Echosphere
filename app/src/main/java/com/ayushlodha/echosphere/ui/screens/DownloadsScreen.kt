package com.ayushlodha.echosphere.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.ayushlodha.echosphere.data.local.DownloadStatus
import com.ayushlodha.echosphere.data.local.toSong
import com.ayushlodha.echosphere.ui.components.ConfirmDialog
import com.ayushlodha.echosphere.ui.components.SwipeableSongRow
import com.ayushlodha.echosphere.ui.components.downloadSummary
import com.ayushlodha.echosphere.ui.components.sizeText
import com.ayushlodha.echosphere.ui.components.statusById
import com.ayushlodha.echosphere.viewmodel.DownloadViewModel
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel

// Every downloaded song. Works without internet. Swipe right to left to remove one.
@Composable
fun DownloadsScreen(
    playerViewModel: PlayerViewModel,
    navController: NavController,
    downloadViewModel: DownloadViewModel = viewModel()
) {
    val downloads by downloadViewModel.downloads.collectAsState(initial = emptyList())
    val currentSong by playerViewModel.currentSong.collectAsState()
    var showRemoveAll by remember { mutableStateOf(false) }

    val playable = downloads.filter { it.status == DownloadStatus.DOWNLOADED }

    Column(modifier = Modifier.fillMaxSize()) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Downloads", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${songCountText(playable.size)}, ${sizeText(playable.sumOf { it.sizeBytes })}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Only while some are waiting or have failed.
                if (playable.size < downloads.size) {
                    Text(
                        text = downloadSummary(downloads.map { it.toSong() }, downloads.statusById())
                            .removePrefix(", ")
                            .replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (downloads.isNotEmpty()) {
                IconButton(onClick = { showRemoveAll = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove all downloads")
                }
            }
        }

        if (downloads.isEmpty()) {
            Text(
                text = "Nothing downloaded yet. Use the download button on a playlist, " +
                        "or the three dots in Now Playing.",
                modifier = Modifier.padding(16.dp)
            )
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(downloads, key = { it.songId }) { download ->
                SwipeableSongRow(
                    song = download.toSong(),
                    isCurrent = download.songId == currentSong?.id,
                    download = download.status,
                    onClick = {
                        when (download.status) {
                            DownloadStatus.DOWNLOADED ->
                                playerViewModel.play(
                                    playable.map { it.toSong() },
                                    playable.indexOf(download)
                                )
                            DownloadStatus.FAILED ->
                                downloadViewModel.download(listOf(download.toSong()))
                            DownloadStatus.QUEUED -> {}   // nothing to play yet
                        }
                    },
                    onRemove = { downloadViewModel.remove(listOf(download.songId)) }
                )
            }
        }
    }

    if (showRemoveAll) {
        ConfirmDialog(
            title = "Remove all downloads?",
            text = "This frees ${sizeText(playable.sumOf { it.sizeBytes })}. Your playlists are not changed.",
            confirm = "Remove",
            onConfirm = { downloadViewModel.remove(downloads.map { it.songId }) },
            onDismiss = { showRemoveAll = false }
        )
    }
}
