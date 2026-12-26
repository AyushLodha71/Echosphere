package com.ayushlodha.echosphere.data.remote

import com.ayushlodha.echosphere.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

object YoutubeExtractor {

    // Make sure NewPipe is initialized exactly once with our Downloader.
    private var initialized = false

    @Synchronized   // a song and its mix can be requested at the same time
    private fun ensureInit() {
        if (!initialized) {
            NewPipe.init(NewPipeDownloader())
            initialized = true
        }
    }

    // Given a YouTube video ID, extract the best audio stream URL.
    // Runs on the IO dispatcher because it's blocking network work.
    suspend fun getAudioUrl(youtubeId: String): String? = withContext(Dispatchers.IO) {
        ensureInit()

        val videoUrl = "https://www.youtube.com/watch?v=$youtubeId"

        // Fetch full stream info for the video
        val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, videoUrl)

        // Pick the best audio-only stream (highest bitrate)
        val audioStreams = streamInfo.audioStreams
        if (audioStreams.isNullOrEmpty()) {
            return@withContext null
        }

        val best = audioStreams.maxByOrNull { it.averageBitrate }
        return@withContext best?.content   // the actual audio URL
    }

    // Searches YouTube from the phone, videos only. Uses no API quota.
    suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        ensureInit()

        val search = ServiceList.YouTube.getSearchExtractor(
            query,
            listOf(YoutubeSearchQueryHandlerFactory.VIDEOS),
            ""   // YouTube's normal order
        )
        search.fetchPage()

        search.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .map { item ->
                val id = item.url.substringAfter("v=")
                SearchResult(
                    id = id,
                    title = item.name,
                    artist = item.uploaderName ?: "",
                    thumbnailId = id,
                    duration = item.duration   // in seconds, -1 for a livestream
                )
            }
    }

    // YouTube's own "Mix" for a video: about 25 similar songs, starting with itself.
    // Uses no API quota.
    suspend fun getMix(youtubeId: String): List<Song> = withContext(Dispatchers.IO) {
        ensureInit()

        val mix = ServiceList.YouTube.getPlaylistExtractor(
            "https://www.youtube.com/watch?v=$youtubeId&list=RD$youtubeId"
        )
        mix.fetchPage()

        mix.initialPage.items.map { item ->
            val id = item.url.substringAfter("v=")
            Song(
                id = id,
                title = item.name,
                artist = item.uploaderName ?: "",
                thumbnailId = id,
                duration = item.duration,   // in seconds, -1 for a livestream
                streamUrl = null
            )
        }
    }
}