package com.ayushlodha.echosphere.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ayushlodha.echosphere.data.local.Download
import com.ayushlodha.echosphere.data.local.DownloadStatus
import com.ayushlodha.echosphere.data.model.Song
import com.ayushlodha.echosphere.viewmodel.DownloadViewModel

// The average size of a song in our storage.
private const val AVERAGE_SONG_MB = 4.5

fun List<Download>.statusById(): Map<String, DownloadStatus> =
    associate { it.songId to it.status }

fun sizeText(bytes: Long): String {
    val mb = bytes / 1_000_000
    return if (mb < 1_000) "$mb MB" else "%.1f GB".format(mb / 1_000.0)
}

// What to add after "12 songs" on a playlist, such as ", 3 downloaded".
fun downloadSummary(songs: List<Song>, statuses: Map<String, DownloadStatus>): String {
    val saved = songs.count { statuses[it.id] == DownloadStatus.DOWNLOADED }
    val waiting = songs.count { statuses[it.id] == DownloadStatus.QUEUED }
    val failed = songs.count { statuses[it.id] == DownloadStatus.FAILED }
    return when {
        waiting > 0 -> ", downloading ($waiting left)"
        failed > 0 -> ", $failed failed to download"
        saved == 0 -> ""
        saved == songs.size -> ", all downloaded"
        else -> ", $saved downloaded"
    }
}

// Downloads a playlist, stops it, or removes it, depending on where things stand.
@Composable
fun PlaylistDownloadButton(
    songs: List<Song>,
    statuses: Map<String, DownloadStatus>,
    downloadViewModel: DownloadViewModel
) {
    if (songs.isEmpty()) return

    var showDialog by remember { mutableStateOf(false) }

    val waiting = songs.filter { statuses[it.id] == DownloadStatus.QUEUED }
    // Never downloaded, or failed last time.
    val missing = songs.filter { statuses[it.id].let { s -> s == null || s == DownloadStatus.FAILED } }

    IconButton(onClick = { showDialog = true }) {
        when {
            waiting.isNotEmpty() ->
                Icon(Icons.Default.Downloading, contentDescription = "Downloading")
            missing.isNotEmpty() ->
                Icon(Icons.Default.Download, contentDescription = "Download playlist")
            else -> Icon(
                Icons.Default.DownloadDone,
                contentDescription = "Downloaded",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (!showDialog) return

    when {
        waiting.isNotEmpty() -> ConfirmDialog(
            title = "Stop downloading?",
            text = "${countText(waiting)} still to go. Songs already downloaded stay.",
            confirm = "Stop",
            onConfirm = { downloadViewModel.remove(waiting.map { it.id }) },
            onDismiss = { showDialog = false }
        )
        missing.isNotEmpty() -> ConfirmDialog(
            title = "Download ${countText(missing)}?",
            text = "About ${maxOf(1, (missing.size * AVERAGE_SONG_MB).toInt())} MB. " +
                    "This uses mobile data when you are not on Wi-Fi.",
            confirm = "Download",
            onConfirm = { downloadViewModel.download(missing) },
            onDismiss = { showDialog = false }
        )
        else -> ConfirmDialog(
            title = "Remove downloads?",
            text = "The songs stay in the playlist, but need internet to play.",
            confirm = "Remove",
            onConfirm = { downloadViewModel.remove(songs.map { it.id }) },
            onDismiss = { showDialog = false }
        )
    }
}

// The download line in Now Playing's three dot menu.
@Composable
fun DownloadMenuItem(
    song: Song,
    status: DownloadStatus?,
    downloadViewModel: DownloadViewModel,
    onDone: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                when (status) {
                    null -> "Download"
                    DownloadStatus.QUEUED -> "Cancel download"
                    DownloadStatus.DOWNLOADED -> "Remove download"
                    DownloadStatus.FAILED -> "Download failed. Try again"
                }
            )
        },
        onClick = {
            if (status == null || status == DownloadStatus.FAILED) {
                downloadViewModel.download(listOf(song))
            } else {
                downloadViewModel.remove(listOf(song.id))
            }
            onDone()
        }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun countText(songs: List<Song>) =
    if (songs.size == 1) "1 song" else "${songs.size} songs"
