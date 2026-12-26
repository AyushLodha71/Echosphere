package com.ayushlodha.echosphere.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ayushlodha.echosphere.data.local.DownloadStatus

// How a song looks in every list: search, playlists, top songs and Up next.
// Change it here and it changes everywhere.
@Composable
fun SongRow(
    songId: String,
    title: String,
    detail: String,                // the line under the title, usually the artist
    isCurrent: Boolean,            // the song loaded in the player
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null,             // number on the left, for top songs
    durationSeconds: Long = 0L,    // 0 when not known, which shows nothing
    enabled: Boolean = true,
    download: DownloadStatus? = null,   // shows an icon before the detail line
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(contentPadding)
    ) {
        if (rank != null) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 24.dp)
            )
        }

        Thumbnail(songId, isCurrent)

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = readable(title),
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent)
                    MaterialTheme.colorScheme.primary
                else
                    MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (download != null) DownloadIcon(download)
                Text(
                    text = readable(detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (durationSeconds != 0L) {
            Text(
                text = lengthText(durationSeconds),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DownloadIcon(status: DownloadStatus) {
    val modifier = Modifier.size(16.dp)
    when (status) {
        DownloadStatus.DOWNLOADED -> Icon(
            Icons.Default.DownloadDone,
            contentDescription = "Downloaded",
            tint = MaterialTheme.colorScheme.primary,
            modifier = modifier
        )
        DownloadStatus.QUEUED -> Icon(
            Icons.Default.Downloading,
            contentDescription = "Waiting to download",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = modifier
        )
        DownloadStatus.FAILED -> Icon(
            Icons.Default.ErrorOutline,
            contentDescription = "Download failed",
            tint = MaterialTheme.colorScheme.error,
            modifier = modifier
        )
    }
}

// The rounded picture, with sound bars over it for the current song.
@Composable
private fun Thumbnail(songId: String, isCurrent: Boolean) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)   // until it loads
    ) {
        AsyncImage(
            // mqdefault has no black bars, unlike hqdefault.
            model = "https://i.ytimg.com/vi/$songId/mqdefault.jpg",
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (isCurrent) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
            ) {
                Icon(
                    Icons.Default.GraphicEq,
                    contentDescription = "Current song",
                    tint = Color.White
                )
            }
        }
    }
}

// Songs saved from the old search still have codes like &#39; in their titles.
private fun readable(text: String): String =
    text.replace("&#39;", "'").replace("&quot;", "\"").replace("&amp;", "&")

// 225 -> "3:45", 3725 -> "1:02:05". YouTube gives -1 for a livestream.
private fun lengthText(seconds: Long): String {
    if (seconds < 0) return "LIVE"
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds % 60)
    else "%d:%02d".format(minutes, seconds % 60)
}
