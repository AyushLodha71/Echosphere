package com.ayushlodha.echosphere.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayushlodha.echosphere.data.remote.RetrofitClient
import com.ayushlodha.echosphere.data.remote.SearchResult
import com.ayushlodha.echosphere.data.remote.YoutubeExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "SearchViewModel"

class SearchViewModel : ViewModel() {

    private val _results = MutableStateFlow<List<SearchResult>>(emptyList())
    val results: StateFlow<List<SearchResult>> = _results.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private var searchJob: Job? = null

    fun search(query: String) {
        if (query.isBlank()) return

        searchJob?.cancel()   // only the latest search matters
        _isSearching.value = true
        _status.value = ""

        searchJob = viewModelScope.launch {
            // The backend only gets 100 searches a day, so it is the backup.
            val found = searchOnPhone(query) ?: searchOnBackend(query)

            _results.value = found.orEmpty()
            _status.value = when {
                found == null -> "Search failed. Check your connection and try again."
                found.isEmpty() -> "No results"
                else -> ""
            }
            _isSearching.value = false
        }
    }

    // Null means it failed or found nothing, so the backend should try.
    private suspend fun searchOnPhone(query: String): List<SearchResult>? =
        try {
            val found = YoutubeExtractor.search(query)
            Log.i(TAG, "Phone search found ${found.size}")
            found.ifEmpty { null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Phone search failed, using the backend", e)
            null
        }

    private suspend fun searchOnBackend(query: String): List<SearchResult>? =
        try {
            val response = RetrofitClient.api.search(query)
            if (!response.isSuccessful) Log.w(TAG, "Backend search failed: ${response.code()}")
            response.body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Backend search failed", e)
            null
        }
}