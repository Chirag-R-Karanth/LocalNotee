package com.localnote.app.data

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream

/** Lossless, versioned encoding for interleaved x, y, pressure, and elapsed milliseconds. */
object StrokeCodec {
    const val COMPONENTS = 4
    const val MAX_SAMPLES = 250_000
    const val MAX_BYTES = 12 + COMPONENTS * MAX_SAMPLES * 5
    private const val MAGIC = 0x4C4E5331

    fun encode(samples: FloatArray): ByteArray {
        require(samples.size % COMPONENTS == 0 && samples.size / COMPONENTS in 1..MAX_SAMPLES)
        require(samples.all(Float::isFinite))
        val bytes = ByteArrayOutputStream()
        val crc = CRC32()
        val output = DataOutputStream(CheckedOutputStream(bytes, crc))
        output.writeInt(MAGIC)
        output.writeInt(samples.size / COMPONENTS)
        val previous = IntArray(COMPONENTS)
        samples.forEachIndexed { index, value ->
            val component = index % COMPONENTS
            val bits = value.toRawBits()
            val delta = bits - previous[component]
            output.writeVarInt((delta shl 1) xor (delta shr 31))
            previous[component] = bits
        }
        DataOutputStream(bytes).writeInt(crc.value.toInt())
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): FloatArray {
        require(bytes.size in 16..MAX_BYTES) { "Invalid stroke file size" }
        val checksumOffset = bytes.size - Int.SIZE_BYTES
        val expected = ByteBuffer.wrap(bytes, checksumOffset, Int.SIZE_BYTES).int
        val actual = CRC32().apply { update(bytes, 0, checksumOffset) }.value.toInt()
        require(actual == expected) { "Stroke checksum differs" }
        val input = ByteBuffer.wrap(bytes, 0, checksumOffset)
        require(input.int == MAGIC) { "Unsupported stroke file version" }
        val sampleCount = input.int
        require(sampleCount in 1..MAX_SAMPLES && sampleCount * COMPONENTS <= input.remaining()) {
            "Invalid stroke sample count"
        }
        val previous = IntArray(COMPONENTS)
        val samples = FloatArray(sampleCount * COMPONENTS) { index ->
            val component = index % COMPONENTS
            val encoded = input.readVarInt()
            val delta = (encoded ushr 1) xor -(encoded and 1)
            val bits = previous[component] + delta
            previous[component] = bits
            Float.fromBits(bits).also { require(it.isFinite()) { "Invalid stroke sample" } }
        }
        require(!input.hasRemaining()) { "Unexpected data in stroke file" }
        return samples
    }

    private fun DataOutputStream.writeVarInt(value: Int) {
        var remaining = value
        while (remaining ushr 7 != 0) {
            writeByte((remaining and 0x7f) or 0x80)
            remaining = remaining ushr 7
        }
        writeByte(remaining)
    }

    private fun ByteBuffer.readVarInt(): Int {
        var result = 0
        for (shift in 0..28 step 7) {
            require(hasRemaining()) { "Truncated stroke sample" }
            val next = get().toInt() and 0xff
            require(shift != 28 || next <= 0x0f) { "Invalid stroke sample" }
            result = result or ((next and 0x7f) shl shift)
            if (next < 0x80) return result
        }
        error("Invalid stroke sample")
    }
}
