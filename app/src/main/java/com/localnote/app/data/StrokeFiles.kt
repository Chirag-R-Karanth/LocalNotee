package com.localnote.app.data

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/** Immutable blobs. Call on the IO dispatcher under the repository's write lock. */
internal class StrokeFiles(private val directory: File) {
    fun write(samples: FloatArray): String {
        if (directory.mkdirs()) syncDirectory(checkNotNull(directory.parentFile))
        if (!directory.isDirectory) throw IOException("Couldn't open stroke files directory")
        val id = UUID.randomUUID().toString()
        val temporary = File(directory, "$id.part")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(StrokeCodec.encode(samples))
                output.fd.sync()
            }
            Os.rename(temporary.path, file(id).path)
            syncDirectory(directory)
            return id
        } finally {
            temporary.delete()
        }
    }

    fun read(reference: String): FloatArray {
        val blob = file(reference)
        require(blob.length() in 16L..StrokeCodec.MAX_BYTES.toLong()) { "Invalid stroke file size" }
        return StrokeCodec.decode(blob.readBytes())
    }

    fun remove(references: Collection<String>) {
        references.forEach { file(it).delete() }
    }

    fun collectOrphans(live: Set<String>) {
        directory.listFiles()?.forEach { blob ->
            if (blob.extension == "part" || (blob.extension == "ink" && blob.nameWithoutExtension !in live)) {
                blob.delete()
            }
        }
    }

    private fun file(reference: String): File {
        require(UUID.fromString(reference).toString() == reference) { "Invalid blob reference" }
        return File(directory, "$reference.ink")
    }

    private fun syncDirectory(directory: File) {
        val descriptor = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(descriptor)
        } finally {
            Os.close(descriptor)
        }
    }
}
