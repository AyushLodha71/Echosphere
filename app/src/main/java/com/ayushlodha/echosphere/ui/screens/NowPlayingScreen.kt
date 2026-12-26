package com.ayushlodha.echosphere.ui.screens
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import coil.compose.AsyncImage
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.navigation.NavController
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ayushlodha.echosphere.ui.components.DownloadMenuItem
import com.ayushlodha.echosphere.viewmodel.DownloadViewModel
import com.ayushlodha.echosphere.viewmodel.LoopMode
import com.ayushlodha.echosphere.viewmodel.PlaylistViewModel
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.filled.Pause
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    navController: NavController,
    playerViewModel: PlayerViewModel,
    playlistViewModel: PlaylistViewModel,
    downloadViewModel: DownloadViewModel = viewModel()
) {
    val currentSong by playerViewModel.currentSong.collectAsState()
    val isPlaying by playerViewModel.isPlaying.collectAsState()
    if (currentSong == null) {
        Text("Nothing playing")
        return
    }
    val nowPlayingSong = currentSong!!
    val isLiked by playlistViewModel.isSongLiked(nowPlayingSong.id).collectAsState(initial = false)
    val downloads by downloadViewModel.downloads.collectAsState(initial = emptyList())
    val loopMode by playerViewModel.loopMode.collectAsState()
    val isShuffled by playerViewModel.isShuffled.collectAsState()
    val userPlaylists by playlistViewModel.playlists.collectAsState(initial = emptyList())
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val sourcePlaylistId by playerViewModel.sourcePlaylistId.collectAsState()
    val sourceId = sourcePlaylistId   // plain val, so Kotlin can smart cast it
    val canRemove by remember(sourceId, nowPlayingSong.id) {
        if (sourceId == null) flowOf(false)
        else playlistViewModel.isSongInPlaylist(sourceId, nowPlayingSong.id)
    }.collectAsState(initial = false)

    // -----------------------------------------
    // Bottom sheet state
    // showSheet   → controls whether sheet is visible
    // sheetState  → tracks expanded/collapsed state
    // selectedTab → which tab is active (0=Playlist, 1=Lyrics, 2=Related)
    // -----------------------------------------
    var showSheet by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState()
    var selectedTab by remember { mutableStateOf(0) }
    Column (
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ){
        // ┌-----------------------------┐
        // │  ↓ (back)          ⋮ (more) │
        // └-----------------------------┘
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
        ) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Back")
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Add to playlist") },
                        onClick = { showMenu = false; showAddToPlaylistDialog = true }
                    )
                    DownloadMenuItem(
                        song = nowPlayingSong,
                        status = downloads.find { it.songId == nowPlayingSong.id }?.status,
                        downloadViewModel = downloadViewModel,
                        onDone = { showMenu = false }
                    )
                    if (sourceId != null && canRemove) {
                        DropdownMenuItem(
                            text = { Text("Remove from this playlist") },
                            onClick = {
                                showMenu = false
                                val song = nowPlayingSong   // the next song may start before Undo is tapped
                                scope.launch {
                                    val position = playlistViewModel.removeSongFromPlaylist(sourceId, song.id)
                                        ?: return@launch

                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val result = withTimeoutOrNull(5_000) {
                                        snackbarHostState.showSnackbar(
                                            message = "Removed from playlist",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Indefinite
                                        )
                                    }
                                    if (result == SnackbarResult.ActionPerformed) {
                                        playlistViewModel.restoreSong(sourceId, song.id, position)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
        // ┌-----------------------------┐
        // │                             │
        // │        [Album Art]          │
        // │                             │
        // └-----------------------------┘
        AsyncImage(
            model = "https://i.ytimg.com/vi/${nowPlayingSong.thumbnailId}/hqdefault.jpg",
            contentDescription = nowPlayingSong.title,
            modifier = Modifier.size(400.dp)
        )
        // ┌-----------------------------┐
        // │  Song Title             ♡   │
        // │  Artist Name                │
        // └-----------------------------┘
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = nowPlayingSong.title,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = nowPlayingSong.artist,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            IconButton(onClick = { playlistViewModel.toggleLike(nowPlayingSong, isLiked) }) {
                Icon(
                    imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isLiked) "Unlike" else "Like"
                )
            }
        }
        // ┌-----------------------------┐
        // │  ----●------------------    │  ← progress slider
        // │  0:00                3:21   │  ← timestamps
        // └-----------------------------┘
        SongProgress(songId = nowPlayingSong.id, playerViewModel = playerViewModel)

        // ┌-----------------------------┐
        // │  🔀   ⏮   ▶   ⏭   ⏱     │  ← playback controls
        // └-----------------------------┘
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
        ) {
            IconButton(onClick = { playerViewModel.toggleShuffle() }) {
                Icon(
                    Icons.Default.Shuffle,
                    contentDescription = if (isShuffled) "Shuffle on" else "Shuffle off",
                    tint = if (isShuffled)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = { playerViewModel.playPrevious() }) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "PreviousSong")
            }
            IconButton(onClick = { playerViewModel.togglePlayPause() }) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play"
                )
            }
            IconButton(onClick = { playerViewModel.playNext() }) {
                Icon(Icons.Default.SkipNext, contentDescription = "NextSong")
            }
            IconButton(onClick = { playerViewModel.nextLoopMode() }) {
                Icon(
                    // The icon with a small 1 means only this song.
                    if (loopMode == LoopMode.SONG) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = when (loopMode) {
                        LoopMode.OFF -> "Loop off"
                        LoopMode.QUEUE -> "Looping the queue"
                        LoopMode.SONG -> "Looping this song"
                    },
                    tint = if (loopMode == LoopMode.OFF)
                        MaterialTheme.colorScheme.onSurface
                    else
                        MaterialTheme.colorScheme.primary
                )
            }
            SleepTimerButton(playerViewModel)
        }
        Spacer(modifier = Modifier.weight(1f))
        // ┌-----------------------------┐
        // │          ━━━━               │  ← drag handle (visual hint)
        // │  Playlist  Lyrics  Related  │  ← tab triggers
        // └-----------------------------┘
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount < -10) {
                            showSheet = true
                        }
                    }
                }
        ) {
            HorizontalDivider(
                modifier = Modifier
                    .width(40.dp)
                    .padding(vertical = 8.dp),
                thickness = 4.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                listOf("Up Next", "Lyrics").forEachIndexed { index, label ->
                    TextButton(
                        onClick = { selectedTab = index; showSheet = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selectedTab == index)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(hostState = snackbarHostState)
    }

    if (showAddToPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showAddToPlaylistDialog = false },
            title = { Text("Add to playlist") },
            text = {
                if (userPlaylists.isEmpty()) {
                    Text("No playlists yet. Create one in your library first.")
                } else {
                    Column {
                        userPlaylists.forEach { playlist ->
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        playlistViewModel.addSongToPlaylist(playlist.id, nowPlayingSong)
                                        Toast.makeText(
                                            context,
                                            "Added to ${playlist.name}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        showAddToPlaylistDialog = false
                                    }
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = { },
            dismissButton = {
                TextButton(onClick = { showAddToPlaylistDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // -----------------------------------------
    // Bottom Sheet
    // -----------------------------------------
    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState
        ) {
            HorizontalDivider(
                modifier = Modifier
                    .width(40.dp)
                    .padding(vertical = 8.dp),
                thickness = 4.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                listOf("Up Next", "Lyrics",).forEachIndexed { index, label ->
                    TextButton(
                        onClick = { selectedTab = index; showSheet = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selectedTab == index)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            when (selectedTab) {
                0 -> UpNextTab(playerViewModel)
                1 -> LyricsTab(playerViewModel)
            }
        }
    }
}
// -----------------------------------------
// Tab content composables
// -----------------------------------------
@Composable
fun LyricsTab() {
    Text("Lyrics coming soon", modifier = Modifier.padding(16.dp))
}

@Composable
private fun SongProgress(songId: String, playerViewModel: PlayerViewModel) {
    val progress by playerViewModel.progress.collectAsState()

    // Where the finger is, from 0 to 1, or null when not dragging.
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(songId) {
        dragFraction = null
        while (true) {
            playerViewModel.refreshProgress()
            delay(500)
        }
    }

    val lengthMs = progress.durationMs
    val playedFraction =
        if (lengthMs > 0) (progress.positionMs.toFloat() / lengthMs).coerceIn(0f, 1f) else 0f
    val shownMs = dragFraction?.let { (it * lengthMs).toLong() } ?: progress.positionMs

    SeekBar(
        playedFraction = playedFraction,
        dragFraction = { dragFraction },
        enabled = lengthMs > 0,
        onDrag = { dragFraction = it },
        onDragEnd = { finished ->
            val target = dragFraction
            if (finished && target != null) {
                playerViewModel.seekTo((target * lengthMs).toLong())
            }
            dragFraction = null
        }
    )
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(timeText(shownMs))
        Text(timeText(lengthMs))
    }
}

@Composable
private fun SeekBar(
    playedFraction: Float,
    dragFraction: () -> Float?,
    enabled: Boolean,
    onDrag: (Float) -> Unit,
    onDragEnd: (finished: Boolean) -> Unit
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    // The gesture code below keeps running, so it needs the newest callbacks.
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)   // taller than the line, so it is easy to grab
            .systemGestureExclusion()   // no back gesture when starting here
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    currentOnDrag((down.position.x / size.width).coerceIn(0f, 1f))

                    val finished = drag(down.id) { change ->
                        change.consume()
                        currentOnDrag((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                    currentOnDragEnd(finished)
                }
            }
    ) {
        // Reading the finger position here only redraws, without rebuilding anything.
        val dragging = dragFraction()
        val x = size.width * (dragging ?: playedFraction)
        val y = size.height / 2
        val lineWidth = 4.dp.toPx()

        drawLine(trackColor, Offset(0f, y), Offset(size.width, y), lineWidth, StrokeCap.Round)
        drawLine(activeColor, Offset(0f, y), Offset(x, y), lineWidth, StrokeCap.Round)
        drawCircle(
            color = activeColor,
            radius = if (dragging != null) 10.dp.toPx() else 7.dp.toPx(),
            center = Offset(x, y)
        )
    }
}

private fun timeText(ms: Long): String {
    val seconds = ms / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
