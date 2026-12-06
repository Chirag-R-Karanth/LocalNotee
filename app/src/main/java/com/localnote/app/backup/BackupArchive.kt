package com.localnote.app.backup

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject

internal object BackupArchive {
    private const val MAX_BYTES = 512L * 1024 * 1024
    private const val MAX_MANIFEST = 32L * 1024 * 1024
    private const val MAX_ENTRIES = 15_000
    private const val MANIFEST = "notebook.json"

    fun write(target: OutputStream, manifest: JSONObject, assets: List<() -> InputStream>) {
        require(assets.size < MAX_ENTRIES) { "Notebook has too many assets for one backup." }
        val metadata = manifest.toString().toByteArray(Charsets.UTF_8)
        require(metadata.size <= MAX_MANIFEST) { "Backup metadata is too large." }
        ZipOutputStream(target.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(metadata)
            zip.closeEntry()
            var budget = MAX_BYTES - metadata.size
            assets.forEachIndexed { index, open ->
                zip.putNextEntry(ZipEntry("assets/$index"))
                open().use { budget -= it.copyBounded(zip, budget) }
                zip.closeEntry()
            }
        }
    }

    fun extract(source: InputStream, directory: File): JSONObject {
        check(directory.mkdirs())
        val seen = mutableSetOf<String>()
        var budget = MAX_BYTES
        ZipInputStream(source.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                require(!entry.isDirectory && seen.add(name) && seen.size <= MAX_ENTRIES) { "Invalid or duplicate backup entry." }
                val target = if (name == MANIFEST) File(directory, MANIFEST) else {
                    require(name.matches(Regex("""assets/[0-9]{1,5}"""))) { "Unknown backup entry." }
                    File(directory, name.substringAfter('/'))
                }
                FileOutputStream(target).use { output ->
                    budget -= zip.copyBounded(output, if (name == MANIFEST) minOf(budget, MAX_MANIFEST) else budget)
                    output.fd.sync()
                }
                zip.closeEntry()
            }
        }
        require(MANIFEST in seen) { "Backup is missing notebook.json." }
        return JSONObject(File(directory, MANIFEST).readText())
    }

    private fun InputStream.copyBounded(output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) return total
            total += count
            require(total <= limit) { "Backup exceeds the file size limit." }
            output.write(buffer, 0, count)
        }
    }
}
