package com.localnote.app.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.localnote.app.data.AudioClipEntity
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun importAudio(context: Context, notebookId: String, uri: Uri): AudioClipEntity =
    withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val file = File(context.filesDir, "audio/$id.import")
        check(file.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
        try {
            val input = requireNotNull(context.contentResolver.openInputStream(uri))
            input.use { source -> file.outputStream().use { source.copyTo(it) } }
            val metadata = MediaMetadataRetriever()
            val duration = try {
                metadata.setDataSource(file.absolutePath)
                require(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
                requireNotNull(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
                    .also { require(it > 0L) }
            } finally { metadata.release() }
            AudioClipEntity(id, notebookId, file.absolutePath, System.currentTimeMillis(), duration)
        } catch (failure: Exception) {
            file.delete()
            throw failure
        }
    }
