package com.localnote.app.pdf

import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

internal data class PdfComment(val x: Int, val y: Int, val text: String, val color: Int)

/** Appends annotations to the conventional xref table produced by Android PdfDocument. */
internal object PdfTextAnnotations {
    private val trailerSize = Regex("""/Size\s+([0-9]+)""")
    private val rootRef = Regex("""/Root\s+([0-9]+\s+[0-9]+\s+R)""")
    private val infoRef = Regex("""/Info\s+([0-9]+\s+[0-9]+\s+R)""")
    private val pageType = Regex("""/Type\s*/Page\b""")
    private val childRefs = Regex("""([0-9]+)\s+0\s+R""")
    private val pagesRef = Regex("""/Pages\s+([0-9]+)\s+0\s+R""")
    private val kids = Regex("""/Kids\s*\[([^\]]*)\]""")

    fun append(file: File, comments: List<List<PdfComment>>) {
        if (comments.all { it.isEmpty() }) return
        RandomAccessFile(file, "rw").use { pdf ->
            val size = pdf.length()
            val tail = ByteArray(minOf(1024L, size).toInt())
            pdf.seek(size - tail.size)
            pdf.readFully(tail)
            val text = tail.toString(Charsets.ISO_8859_1)
            val originalXref = Regex("""startxref\s+([0-9]+)\s+%%EOF""").findAll(text).last().groupValues[1].toLong()
            check(originalXref in 0 until size)
            pdf.seek(originalXref)
            check(pdf.readLine().trim() == "xref")
            val header = pdf.readLine().trim().split(Regex("\\s+"))
            check(header.size == 2 && header[0] == "0")
            val count = header[1].toInt()
            check(count in 1..500_000)
            val offsets = LongArray(count)
            for (i in 0 until count) {
                val line = pdf.readLine().trim().split(Regex("\\s+"))
                if (line.size == 3 && line[2] == "n") offsets[i] = line[0].toLong()
            }
            check(pdf.readLine().trim() == "trailer")
            val trailer = buildString {
                while (true) {
                    val line = pdf.readLine() ?: break
                    if (line.trim() == "startxref") break
                    appendLine(line)
                }
            }
            val root = requireNotNull(rootRef.find(trailer)).groupValues[1]
            val sizeFromTrailer = requireNotNull(trailerSize.find(trailer)).groupValues[1].toInt()
            check(sizeFromTrailer == count)
            fun obj(id: Int): String {
                val offset = offsets[id]
                check(offset in 1 until size)
                pdf.seek(offset)
                check(pdf.readLine().trim() == "$id 0 obj")
                return buildString {
                    while (true) {
                        val line = requireNotNull(pdf.readLine())
                        if (line.trim() == "endobj") break
                        check(length + line.length < 4 * 1024 * 1024)
                        appendLine(line)
                    }
                }.trim()
            }
            val catalog = obj(root.substringBefore(' ').toInt())
            val top = requireNotNull(pagesRef.find(catalog)).groupValues[1].toInt()
            val ids = mutableListOf<Int>()
            val visited = hashSetOf<Int>()
            fun collect(id: Int, depth: Int) {
                check(depth < 40 && visited.add(id))
                val entry = obj(id)
                if (pageType.containsMatchIn(entry)) ids += id
                else {
                    val descendants = requireNotNull(kids.find(entry)).groupValues[1]
                    childRefs.findAll(descendants).forEach { collect(it.groupValues[1].toInt(), depth + 1) }
                }
            }
            collect(top, 0)
            check(ids.size == comments.size)
            val updated = sortedMapOf<Int, Long>()
            var next = count
            fun add(id: Int, dictionary: String) {
                updated[id] = pdf.length()
                pdf.seek(pdf.length())
                pdf.writeBytes("$id 0 obj\n$dictionary\nendobj\n")
            }
            for ((index, id) in ids.withIndex()) {
                val notes = comments[index]
                if (notes.isEmpty()) continue
                val page = obj(id)
                check(page.endsWith(">>") && "/Annots" !in page)
                val refs = notes.map { comment ->
                    val item = next++
                    val x = comment.x.coerceAtLeast(0)
                    val y = comment.y.coerceAtLeast(0)
                    val color = (16 downTo 0 step 8).joinToString(" ") { shift ->
                        String.format(Locale.ROOT, "%.3f", ((comment.color ushr shift) and 255) / 255.0)
                    }
                    val utf16 = comment.text.toByteArray(Charsets.UTF_16BE).joinToString("") { "%02X".format(it.toInt() and 255) }
                    add(item, "<</Type /Annot /Subtype /Text /Rect [$x $y ${x + 18} ${y + 18}] /Contents <FEFF$utf16> /Name /Comment /C [$color] /P $id 0 R>>")
                    "$item 0 R"
                }
                add(id, page.dropLast(2) + "\n/Annots [${refs.joinToString(" ")}]>>")
            }
            val xref = pdf.length()
            pdf.seek(xref)
            pdf.writeBytes("xref\n")
            updated.forEach { (id, offset) ->
                pdf.writeBytes("$id 1\n" + String.format(Locale.ROOT, "%010d 00000 n \n", offset))
            }
            val info = infoRef.find(trailer)?.groupValues?.get(1)?.let { " /Info $it" }.orEmpty()
            pdf.writeBytes("trailer\n<</Size $next /Root $root$info /Prev $originalXref>>\nstartxref\n$xref\n%%EOF\n")
        }
    }
}
