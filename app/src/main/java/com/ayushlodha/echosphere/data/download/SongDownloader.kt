package com.ayushlodha.echosphere.data.download

import android.util.Log
import com.ayushlodha.echosphere.data.local.Download
import com.ayushlodha.echosphere.data.remote.RetrofitClient
import com.ayushlodha.echosphere.data.remote.YoutubeExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

private const val TAG = "SongDownloader"

// YouTube slows down requests for a whole file, so ask for one part at a time.
private const val PART_BYTES = 8L * 1024 * 1024

class SongDownloader {

    private val client = OkHttpClient()

    // Saves the song's audio to the file. Tries our own storage first, then YouTube.
    // Returns true if it came from YouTube. Throws if both fail.
    suspend fun download(song: Download, file: File, allowYoutube: Boolean): Boolean {
        val savedUrl = savedUrl(song)
        if (savedUrl != null) {
            try {
                saveTo(file, savedUrl)
                return false
            } catch (e: IOException) {
                Log.w(TAG, "Our copy of ${song.songId} failed, trying YouTube", e)
            }
        }

        if (!allowYoutube) throw IOException("YouTube is blocking this connection")
        val youtubeUrl = YoutubeExtractor.getAudioUrl(song.songId)
            ?: throw IOException("No audio found")
        saveTo(file, youtubeUrl)
        return true
    }

    private suspend fun savedUrl(song: Download): String? =
        try {
            val response = RetrofitClient.api.getStream(song.songId, song.title, song.artist)
            if (response.isSuccessful) response.body()?.streamUrl else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Backend lookup failed for ${song.songId}", e)
            null
        }

    // Downloads to a .part file and renames it at the end, so a download that
    // stops halfway is never mistaken for a finished one.
    private suspend fun saveTo(file: File, url: String) = withContext(Dispatchers.IO) {
        val part = File("${file.path}.part")
        try {
            part.outputStream().use { output ->
                var done = 0L
                var total = 0L
                do {
                    val request = Request.Builder()
                        .url(url)
                        .header("Range", "bytes=$done-${done + PART_BYTES - 1}")
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                        val input = response.body?.byteStream() ?: throw IOException("Empty answer")

                        val before = done
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()   // stop here if the download was cancelled
                            val count = input.read(buffer)
                            if (count == -1) break
                            output.write(buffer, 0, count)
                            done += count
                        }
                        if (done == before) throw IOException("Empty answer")

                        // 206 is one part, as in "bytes 0-999/5000". Otherwise it sent it all.
                        total = if (response.code == 206) {
                            response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                                ?: throw IOException("Unknown size")
                        } else {
                            done
                        }
                    }
                } while (done < total)
            }
            if (!part.renameTo(file)) throw IOException("Could not save the file")
        } finally {
            part.delete()   // does nothing once it has been renamed
        }
    }
}
