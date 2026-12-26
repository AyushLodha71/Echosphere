package com.ayushlodha.echosphere

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ayushlodha.echosphere.data.local.AppDatabase
import java.util.concurrent.Executors

private const val SAVE_EVERY_MS = 5_000L

class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var playRecorder: PlayRecorder? = null

    // One thread, so saves happen in order and never block playback.
    private val databaseWriter = Executors.newSingleThreadExecutor()

    // Saves the current song every few seconds. Does nothing while paused.
    private val handler = Handler(Looper.getMainLooper())
    private val saveProgress = object : Runnable {
        override fun run() {
            playRecorder?.checkpoint()
            handler.postDelayed(this, SAVE_EVERY_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build()

        val statsDao = AppDatabase.getInstance(this).statsDao()
        val recorder = PlayRecorder(player) { event ->
            databaseWriter.execute { statsDao.save(event) }
        }
        player.addListener(recorder)
        playRecorder = recorder
        handler.postDelayed(saveProgress, SAVE_EVERY_MS)

        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        handler.removeCallbacks(saveProgress)

        // Save the song in progress before the player goes away.
        playRecorder?.finish()
        playRecorder = null

        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null

        databaseWriter.shutdown()   // still finishes the saves already queued
        super.onDestroy()
    }
}