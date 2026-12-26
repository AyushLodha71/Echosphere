package com.ayushlodha.echosphere.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.ayushlodha.echosphere.data.local.ListeningSummary
import com.ayushlodha.echosphere.data.local.SongStats
import com.ayushlodha.echosphere.data.model.Song
import com.ayushlodha.echosphere.ui.navigation.Screen
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel
import com.ayushlodha.echosphere.viewmodel.StatsPeriod
import com.ayushlodha.echosphere.viewmodel.StatsViewModel

private const val TOP_SONGS_SHOWN = 5

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    navController: NavController,
    playerViewModel: PlayerViewModel,
    statsViewModel: StatsViewModel = viewModel()
) {
    val range by statsViewModel.range.collectAsState()
    val summary by statsViewModel.summary.collectAsState(initial = ListeningSummary())
    val topSongs by statsViewModel.topSongs.collectAsState(initial = emptyList())
    val topPlaylist by statsViewModel.topPlaylist.collectAsState(initial = null)

    var showAll by remember { mutableStateOf(false) }
    val shownSongs = if (showAll) topSongs else topSongs.take(TOP_SONGS_SHOWN)

    LaunchedEffect(Unit) { statsViewModel.refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Your listening", style = MaterialTheme.typography.headlineMedium)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatsPeriod.values().forEach { period ->
                    FilterChip(
                        selected = range.period == period,
                        onClick = { statsViewModel.selectPeriod(period) },
                        label = { Text(period.label) }
                    )
                }
            }
        }

        // Arrows to look at earlier weeks, months or years.
        if (range.period != StatsPeriod.ALL_TIME) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(onClick = { statsViewModel.showPrevious() }) {
                        Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "Previous")
                    }
                    Text(
                        text = range.label,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { statsViewModel.showNext() },
                        enabled = !range.isLatest
                    ) {
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Next")
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Time listened", listenedText(summary.listenedMs), Modifier.weight(1f))
                StatCard("Plays", "${summary.plays}", Modifier.weight(1f))
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Different songs", "${summary.uniqueSongs}", Modifier.weight(1f))
                StatCard("Top playlist", topPlaylist?.name ?: "None yet", Modifier.weight(1f))
            }
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Top songs",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                if (topSongs.size > TOP_SONGS_SHOWN) {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(if (showAll) "Show less" else "See all ${topSongs.size}")
                    }
                }
            }
        }

        if (topSongs.isEmpty()) {
            item {
                Text(
                    text = "Nothing here yet. Songs count after you listen for 30 seconds.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        itemsIndexed(shownSongs, key = { _, stats -> stats.songId }) { index, stats ->
            TopSongRow(
                rank = index + 1,
                stats = stats,
                onClick = {
                    playerViewModel.play(topSongs.map { it.toSong() }, index)
                    navController.navigate(Screen.NowPlaying.route)
                }
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TopSongRow(rank: Int, stats: SongStats, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.width(32.dp)
        )
        AsyncImage(
            model = "https://i.ytimg.com/vi/${stats.songId}/hqdefault.jpg",
            contentDescription = null,
            modifier = Modifier.size(56.dp)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                text = stats.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = playsText(stats),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun SongStats.toSong() = Song(
    id = songId,
    title = title,
    artist = artist,
    thumbnailId = songId,
    duration = 0L,
    streamUrl = null
)

private fun playsText(stats: SongStats): String {
    val plays = if (stats.plays == 1) "1 play" else "${stats.plays} plays"
    val loops = when (stats.loops) {
        0 -> ""
        1 -> ", looped once"
        else -> ", looped ${stats.loops} times"
    }
    return plays + loops
}

private fun listenedText(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
}