package com.ayushlodha.echosphere.ui.screens

import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.widget.NumberPicker
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ayushlodha.echosphere.viewmodel.PlayerViewModel

// The timer icon and its dialog. In its own composable because the countdown
// changes every second, and only this part should redraw.
@Composable
fun SleepTimerButton(playerViewModel: PlayerViewModel) {
    val timeLeftMs by playerViewModel.sleepTimeLeftMs.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    var hours by remember { mutableStateOf(0) }
    var minutes by remember { mutableStateOf(30) }

    val timeLeft = timeLeftMs   // plain val, so Kotlin can smart cast it
    val isRunning = timeLeft != null

    IconButton(onClick = { showDialog = true }) {
        Icon(
            Icons.Default.Timer,
            contentDescription = if (isRunning) "Sleep timer on" else "Sleep timer",
            tint = if (isRunning)
                MaterialTheme.colorScheme.primary
            else
                MaterialTheme.colorScheme.onSurface
        )
    }

    if (!showDialog) return

    AlertDialog(
        onDismissRequest = { showDialog = false },
        title = { Text(if (isRunning) "Music stops in" else "Sleep timer") },
        text = {
            if (timeLeft != null) {
                Text(
                    text = countdownText(timeLeft),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    NumberWheel(start = hours, max = 12, onChange = { hours = it })
                    Text("hr")
                    NumberWheel(start = minutes, max = 59, onChange = { minutes = it })
                    Text("min")
                }
            }
        },
        confirmButton = {
            if (isRunning) {
                TextButton(onClick = { playerViewModel.cancelSleepTimer() }) {
                    Text("Turn off")
                }
            } else {
                TextButton(
                    enabled = hours + minutes > 0,
                    onClick = {
                        playerViewModel.setSleepTimer(hours * 60 + minutes)
                        showDialog = false
                    }
                ) {
                    Text("Start")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { showDialog = false }) {
                Text(if (isRunning) "Close" else "Cancel")
            }
        }
    )
}

// Android's own scrolling number wheel, from 0 to max.
@Composable
private fun NumberWheel(start: Int, max: Int, onChange: (Int) -> Unit) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    AndroidView(
        factory = { context ->
            // The wheel takes its text color from this theme, not from Compose.
            val theme = if (isDark)
                android.R.style.Theme_DeviceDefault
            else
                android.R.style.Theme_DeviceDefault_Light

            NumberPicker(ContextThemeWrapper(context, theme)).apply {
                minValue = 0
                maxValue = max
                value = start
                // Scroll only: tapping a number should not open the keyboard.
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setOnValueChangedListener { _, _, newValue -> onChange(newValue) }
            }
        }
    )
}

// 5025000 -> "1:23:45", 754000 -> "12:34"
private fun countdownText(ms: Long): String {
    val total = (ms + 999) / 1000   // round up, so it reaches 0:00 only at the end
    val hours = total / 3600
    val minutes = total / 60 % 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}