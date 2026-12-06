package com.localnote.app.pdf

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.InflaterInputStream

internal data class OutlineEntry(val title: String, val pageIndex: Int, val depth: Int)

internal object PdfOutline {
    private val objectHeader = Regex("""(?m)(?<!\S)(\d+)\s+(\d+)\s+obj\b""")

    fun read(bytes: ByteArray): List<OutlineEntry> {
        val source = bytes.toString(Charsets.ISO_8859_1)
        val objects = mutableMapOf<Ref, Any>()
        var cursor = 0
        var count = 0
        while (cursor < source.length && count++ < 100_000) {
            val header = objectHeader.find(source, cursor) ?: break
            val ref = Ref(header.groupValues[1].toInt(), header.groupValues[2].toInt())
            val lexer = Tokens(source, header.range.last + 1)
            val value = lexer.value()
            if (value != null) objects[ref] = value
            cursor = lexer.position
            val dict = value.dict()
            if (lexer.word() == "stream") {
                var start = lexer.position
                if (source.getOrNull(start) == '\r') start++
                if (source.getOrNull(start) == '\n') start++
                val end = (dict["Length"] as? Int)?.let { length ->
                    val candidate = start.toLong() + length
                    if (length >= 0 && candidate <= source.length) candidate.toInt() else null
                } ?: source.indexOf("endstream", start).takeIf { it >= start } ?: break
                if (dict["Type"] == Name("ObjStm")) unpack(dict, bytes, start, end, objects)
                cursor = source.indexOf("endobj", end).takeIf { it >= end }?.plus(6) ?: end
            }
            if (cursor <= header.range.last) cursor = header.range.last + 1
        }

        fun resolve(value: Any?): Any? = if (value is Ref) objects[value] else value
        val catalog = objects.values.firstOrNull { it.dict()["Type"] == Name("Catalog") }.dict()
        val pageIndices = mutableMapOf<Ref, Int>()
        val visited = mutableSetOf<Ref>()
        fun pages(value: Any?, depth: Int) {
            if (depth > 64 || value !is Ref || !visited.add(value)) return
            val node = resolve(value).dict()
            if (node["Type"] == Name("Page")) pageIndices[value] = pageIndices.size
            else (resolve(node["Kids"]) as? List<*>)?.forEach { pages(it, depth + 1) }
        }
        pages(catalog["Pages"], 0)

        val named = catalog["Dests"].let(::resolve).dict().toMutableMap()
        val seenNames = mutableSetOf<Ref>()
        fun names(node: Any?, depth: Int) {
            if (depth > 32 || node is Ref && !seenNames.add(node)) return
            val dict = resolve(node).dict()
            val pairs = resolve(dict["Names"]) as? List<*> ?: emptyList<Any>()
            for (i in 0 until (pairs.size - 1) step 2) {
                (pairs[i] as? Text)?.let { value -> pairs[i + 1]?.let { named[value.value] = it } }
            }
            (resolve(dict["Kids"]) as? List<*>)?.forEach { names(it, depth + 1) }
        }
        names(resolve(catalog["Names"]).dict()["Dests"], 0)

        fun destination(value: Any?, depth: Int): Int? {
            if (depth > 8) return null
            return when (val target = resolve(value)) {
                is List<*> -> (target.firstOrNull() as? Ref)?.let(pageIndices::get)
                is Map<*, *> -> destination(target["D"], depth + 1)
                is Text -> destination(named[target.value], depth + 1)
                is Name -> destination(named[target.value], depth + 1)
                else -> null
            }
        }

        val result = mutableListOf<OutlineEntry>()
        val seen = mutableSetOf<Ref>()
        fun walk(start: Any?, depth: Int) {
            if (depth > 32) return
            var node = start as? Ref
            while (node != null && seen.size < 4000 && seen.add(node)) {
                val entry = objects[node].dict()
                val title = (entry["Title"] as? Text)?.value
                val action = resolve(entry["A"]).dict()
                val dest = entry["Dest"] ?: action["D"].takeIf { action["S"] == Name("GoTo") }
                val page = destination(dest, 0)
                if (!title.isNullOrBlank() && page != null) result += OutlineEntry(title, page, depth)
                walk(entry["First"], depth + 1)
                node = entry["Next"] as? Ref
            }
        }
        walk(resolve(catalog["Outlines"]).dict()["First"], 0)
        return result
    }

    private fun unpack(dict: Map<String, Any>, raw: ByteArray, start: Int, end: Int, objects: MutableMap<Ref, Any>) {
        val count = (dict["N"] as? Int)?.takeIf { it in 1..10_000 } ?: return
        val first = (dict["First"] as? Int)?.takeIf { it >= 0 } ?: return
        val filter = dict["Filter"]
        val decoded = when {
            filter == null -> raw.copyOfRange(start, end)
            filter == Name("FlateDecode") || filter == listOf(Name("FlateDecode")) ->
                InflaterInputStream(ByteArrayInputStream(raw, start, end - start)).use { it.boundedBytes(8 * 1024 * 1024) }
            else -> return
        }.toString(Charsets.ISO_8859_1)
        if (first >= decoded.length || objects.size > 100_000) return
        val stream = Tokens(decoded, 0)
        val index = List(count) {
            val id = stream.word()?.toIntOrNull() ?: return
            val offset = stream.word()?.toIntOrNull() ?: return
            id to offset
        }
        for ((id, offset) in index) {
            val position = first.toLong() + offset
            if (position in first.toLong() until decoded.length.toLong()) {
                Tokens(decoded, position.toInt()).value()?.let { objects[Ref(id, 0)] = it }
            }
        }
    }

    private data class Ref(val id: Int, val generation: Int)
    private data class Name(val value: String)
    private data class Text(val value: String)

    @Suppress("UNCHECKED_CAST")
    private fun Any?.dict(): Map<String, Any> = this as? Map<String, Any> ?: emptyMap()

    private class Tokens(private val source: String, var position: Int) {
        private fun skip() {
            while (position < source.length) {
                val char = source[position]
                if (char == '%') while (position < source.length && source[position] !in "\r\n") position++
                else if (char <= ' ') position++ else return
            }
        }

        fun word(): String? {
            skip()
            val start = position
            while (position < source.length && source[position] > ' ' && source[position] !in "()<>[]{}/%") position++
            return source.substring(start, position).takeIf(String::isNotEmpty)
        }

        fun value(depth: Int = 0): Any? {
            if (depth > 48) return null
            skip()
            val char = source.getOrNull(position) ?: return null
            return when (char) {
                '/' -> { position++; Name(word().orEmpty()) }
                '(' -> literal()
                '[' -> {
                    position++
                    val list = mutableListOf<Any>()
                    while (list.size < 100_000) {
                        skip()
                        if (source.getOrNull(position) == ']') { position++; break }
                        list += value(depth + 1) ?: break
                    }
                    list
                }
                '<' -> {
                    if (source.getOrNull(position + 1) == '<') {
                        position += 2
                        val dict = mutableMapOf<String, Any>()
                        while (dict.size < 10_000) {
                            skip()
                            if (source.startsWith(">>", position)) { position += 2; break }
                            val key = value(depth + 1) as? Name ?: break
                            dict[key.value] = value(depth + 1) ?: break
                        }
                        dict
                    } else hex()
                }
                else -> {
                    val token = word() ?: return null
                    val number = token.toIntOrNull() ?: return token
                    val after = position
                    val generation = word()?.toIntOrNull()
                    if (generation != null && word() == "R") Ref(number, generation)
                    else { position = after; number }
                }
            }
        }

        private fun literal(): Text {
            position++
            val bytes = ByteArrayOutputStream()
            var depth = 1
            while (position < source.length && depth > 0 && bytes.size() < 65536) {
                val char = source[position++]
                when {
                    char == '\\' && position < source.length -> {
                        val next = source[position++]
                        when (next) {
                            'n' -> bytes.write(10)
                            'r' -> bytes.write(13)
                            't' -> bytes.write(9)
                            'b' -> bytes.write(8)
                            'f' -> bytes.write(12)
                            '\r' -> if (source.getOrNull(position) == '\n') position++
                            '\n' -> Unit
                            in '0'..'7' -> {
                                var octal = next.digitToInt()
                                repeat(2) {
                                    val digit = source.getOrNull(position)
                                    if (digit != null && digit in '0'..'7') {
                                        octal = octal * 8 + digit.digitToInt()
                                        position++
                                    }
                                }
                                bytes.write(octal)
                            }
                            else -> bytes.write(next.code)
                        }
                    }
                    char == '(' -> { depth++; bytes.write(char.code) }
                    char == ')' -> { depth--; if (depth > 0) bytes.write(char.code) }
                    else -> bytes.write(char.code)
                }
            }
            return Text(decode(bytes.toByteArray()))
        }

        private fun hex(): Text {
            position++
            val end = source.indexOf('>', position).takeIf { it >= position } ?: source.length
            val digits = source.substring(position, minOf(end, position + 131072)).filterNot(Char::isWhitespace)
            position = (end + 1).coerceAtMost(source.length)
            val bytes = if (digits.length % 2 == 0) digits else digits + "0"
            return Text(decode(bytes.chunked(2).mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()))
        }

        private fun decode(bytes: ByteArray): String {
            val a = bytes.getOrNull(0)?.toInt()?.and(255)
            val b = bytes.getOrNull(1)?.toInt()?.and(255)
            return when {
                a == 254 && b == 255 -> bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16BE)
                a == 255 && b == 254 -> bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16LE)
                else -> bytes.toString(Charsets.ISO_8859_1)
            }.trim()
        }
    }
}

internal fun java.io.InputStream.boundedBytes(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        require(output.size() + count <= limit) { "PDF exceeds the outline parser budget" }
        output.write(buffer, 0, count)
    }
}
