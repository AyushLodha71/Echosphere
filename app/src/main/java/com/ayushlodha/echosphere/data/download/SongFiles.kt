package com.ayushlodha.echosphere.data.download

import android.content.Context
import java.io.File

// Where downloaded audio is kept: inside the app, out of reach of other apps and
// left out of phone backups. Uninstalling the app deletes it.
object SongFiles {

    private fun folder(context: Context) =
        File(context.noBackupFilesDir, "songs").apply { mkdirs() }

    fun fileFor(context: Context, songId: String) = File(folder(context), songId)

    // The song's file, or null when it is not downloaded. Files only get their
    // final name once complete, so one that exists is whole.
    fun find(context: Context, songId: String): File? =
        fileFor(context, songId).takeIf { it.exists() }
}
