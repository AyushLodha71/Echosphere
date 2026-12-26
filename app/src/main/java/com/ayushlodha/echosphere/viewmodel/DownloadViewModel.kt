package com.ayushlodha.echosphere.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ayushlodha.echosphere.data.download.DownloadWorker
import com.ayushlodha.echosphere.data.download.SongFiles
import com.ayushlodha.echosphere.data.local.AppDatabase
import com.ayushlodha.echosphere.data.local.Download
import com.ayushlodha.echosphere.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = AppDatabase.getInstance(application).downloadDao()

    val downloads: Flow<List<Download>> = dao.getAll()

    init {
        // After moving to a new phone, the list can come back without its files.
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteAll(dao.getDownloadedIds().filter { SongFiles.find(application, it) == null })
        }
    }

    fun download(songs: List<Song>) {
        viewModelScope.launch {
            dao.request(songs)
            DownloadWorker.start(getApplication())
        }
    }

    // Deletes the files too. Also takes waiting songs out of the queue.
    fun remove(songIds: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteAll(songIds)
            songIds.forEach { SongFiles.fileFor(getApplication(), it).delete() }
        }
    }
}
