package com.ayushlodha.echosphere.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ayushlodha.echosphere.data.remote.toSong
import com.ayushlodha.echosphere.ui.components.SongRow
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel
import com.ayushlodha.echosphere.viewmodel.SearchViewModel

@Composable
fun SearchScreen(
    playerViewModel: PlayerViewModel,
    searchViewModel: SearchViewModel = viewModel()
) {
    // Saveable, so the text is still there after visiting Now Playing.
    var queryText by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val results by searchViewModel.results.collectAsState()
    val status by searchViewModel.status.collectAsState()
    val isSearching by searchViewModel.isSearching.collectAsState()
    val currentSong by playerViewModel.currentSong.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {

        SearchBox(
            text = queryText,
            onTextChange = { queryText = it },
            onSearch = {
                focusManager.clearFocus()   // hides the keyboard, so results are visible
                searchViewModel.search(queryText)
            }
        )

        when {
            isSearching -> Centered { CircularProgressIndicator() }

            results.isEmpty() -> SearchMessage(status.ifEmpty { "Search for a song or artist" })

            else -> LazyColumn(
                // New results start at the top.
                state = key(results) { rememberLazyListState() },
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(results) { result ->
                    SongRow(
                        songId = result.id,
                        title = result.title,
                        detail = result.artist,
                        durationSeconds = result.duration,
                        isCurrent = result.id == currentSong?.id,
                        onClick = {
                            playerViewModel.playWithRecommendations(
                                song = result.toSong(),
                                results = results.map { it.toSong() }
                            )
                        }
                    )
                }
            }
        }
    }
}

// The rounded box at the top, with a button to clear it.
@Composable
private fun SearchBox(text: String, onTextChange: (String) -> Unit, onSearch: () -> Unit) {
    val focusRequester = remember { FocusRequester() }

    TextField(
        value = text,
        onValueChange = onTextChange,
        placeholder = { Text("Songs, artists") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onTextChange("")
                        focusRequester.requestFocus()   // ready to type again
                    }
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onBackground,
            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            // No line under the text.
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .focusRequester(focusRequester)
    )
}

@Composable
private fun SearchMessage(text: String) {
    Centered {
        Icon(
            Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            content()
        }
    }
}