package com.localnote.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeCodecTest {
    @Test
    fun roundTripPreservesExactFloatBits() {
        val samples = floatArrayOf(
            -0.0f, 35.2f, 0.25f, 0f,
            -1.25f, 36.72f, 1f, 5f,
            Float.MAX_VALUE, -Float.MAX_VALUE, 0.5f, 12.5f,
        )
        val decoded = StrokeCodec.decode(StrokeCodec.encode(samples))
        assertArrayEquals(samples.map(Float::toRawBits).toIntArray(), decoded.map(Float::toRawBits).toIntArray())
    }

    @Test
    fun repeatedSamplesUseFewerBytesThanRawFloats() {
        val samples = FloatArray(400) { (it % 4).toFloat() }
        val encoded = StrokeCodec.encode(samples)
        assertTrue(encoded.size < samples.size * Float.SIZE_BYTES / 2)
        assertArrayEquals(samples, StrokeCodec.decode(encoded), 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCorruptedFile() {
        val encoded = StrokeCodec.encode(floatArrayOf(1f, 2f, 0.5f, 0f))
        encoded[10] = (encoded[10].toInt() xor 1).toByte()
        StrokeCodec.decode(encoded)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingSampleComponents() {
        StrokeCodec.encode(floatArrayOf(1f, 2f, 0.5f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonFiniteSamples() {
        StrokeCodec.encode(floatArrayOf(Float.NaN, 2f, 0.5f, 0f))
    }
}
