package com.ayushlodha.echosphere.data.download

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ayushlodha.echosphere.data.local.AppDatabase
import com.ayushlodha.echosphere.data.local.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException

private const val TAG = "DownloadWorker"
private const val PAUSE_AFTER_YOUTUBE_MS = 3_000L

// Downloads every waiting song, one at a time. Android runs it in the background,
// pauses it while there is no internet, and carries on later if it was interrupted.
class DownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.getInstance(applicationContext).downloadDao()
        val downloader = SongDownloader()
        var allowYoutube = true

        while (true) {
            val song = dao.getNextQueued() ?: return Result.success()
            val file = SongFiles.fileFor(applicationContext, song.songId)

            try {
                val fromYoutube = downloader.download(song, file, allowYoutube)

                val updated = dao.setResult(song.songId, DownloadStatus.DOWNLOADED, file.length())
                if (updated == 0) file.delete()   // removed while it was downloading

                if (fromYoutube) delay(PAUSE_AFTER_YOUTUBE_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Lost the internet: the song is fine, so keep it waiting.
                if (!isOnline()) return Result.retry()

                // Asking again would make the block last longer. The rest can
                // still come from our own storage.
                if (e is SignInConfirmNotBotException) allowYoutube = false

                Log.w(TAG, "Could not download ${song.title}", e)
                dao.setResult(song.songId, DownloadStatus.FAILED, 0)
            }
        }
    }

    private fun isOnline(): Boolean =
        applicationContext.getSystemService(ConnectivityManager::class.java).activeNetwork != null

    companion object {
        // Safe to call while it is running: the new request waits for its turn.
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork("downloads", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
