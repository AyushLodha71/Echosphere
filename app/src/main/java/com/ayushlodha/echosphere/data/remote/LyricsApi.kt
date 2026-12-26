package com.ayushlodha.echosphere.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query

// One match from lrclib.net, a free lyrics library.
data class LyricsResult(
    val trackName: String?,
    val artistName: String?,
    val duration: Double?,        // seconds
    val plainLyrics: String?,
    val syncedLyrics: String?     // lines like "[00:17.12] text"
)

interface LyricsApi {

    // Up to 20 songs whose title, artist and album contain every word in the query.
    @Headers("User-Agent: Echosphere (https://github.com/AyushLodha71/echosphere)")
    @GET("api/search")
    suspend fun search(@Query("q") query: String): List<LyricsResult>
}

object LyricsClient {
    val api: LyricsApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://lrclib.net/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(LyricsApi::class.java)
    }
}