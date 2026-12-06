package com.localnote.app.study

import android.util.JsonReader
import android.util.JsonToken
import java.io.StringReader
import org.json.JSONArray
import org.json.JSONObject

internal fun readStrictJson(source: String): JSONObject = JsonReader(StringReader(source)).use { reader ->
    val value = reader.readValue(0)
    require(value is JSONObject && reader.peek() == JsonToken.END_DOCUMENT) { "Expected one JSON object." }
    value
}

private fun JsonReader.readValue(depth: Int): Any {
    require(depth <= 50) { "JSON is nested too deeply." }
    return when (peek()) {
        JsonToken.BEGIN_OBJECT -> {
            val objectValue = JSONObject()
            beginObject()
            while (hasNext()) {
                val name = nextName()
                require(!objectValue.has(name)) { "Duplicate field: $name." }
                objectValue.put(name, readValue(depth + 1))
            }
            endObject()
            objectValue
        }
        JsonToken.BEGIN_ARRAY -> {
            val array = JSONArray()
            beginArray()
            while (hasNext()) array.put(readValue(depth + 1))
            endArray()
            array
        }
        JsonToken.STRING -> nextString()
        JsonToken.NUMBER -> {
            val number = nextString()
            number.toIntOrNull() ?: number.toLongOrNull() ?: number.toDouble().also {
                require(it.isFinite()) { "JSON number is out of range." }
            }
        }
        JsonToken.BOOLEAN -> nextBoolean()
        JsonToken.NULL -> {
            nextNull()
            JSONObject.NULL
        }
        else -> error("Expected a JSON value.")
    }
}
