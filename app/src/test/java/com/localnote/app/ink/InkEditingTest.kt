package com.localnote.app.ink

import com.localnote.app.domain.InkTool
import com.localnote.app.domain.SampledStroke
import com.localnote.app.domain.Stroke
import com.localnote.app.domain.StrokeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InkEditingTest {
    private fun stroke(vararg points: Pair<Float, Float>): SampledStroke {
        val samples = points.flatMapIndexed { i, p -> listOf(p.first, p.second, .5f, i * 10f) }.toFloatArray()
        return SampledStroke(Stroke("s", "p", InkTool.Ballpoint, StrokeStyle(0, 2f, 1f), samples.bounds(1f), 0), samples)
    }

    @Test fun crossingErasesWholeStroke() {
        val line = stroke(0f to 0f, 100f to 0f)
        assertTrue(eraseStroke(line, listOf(InkPoint(50f, -20f), InkPoint(50f, 20f)), EraserMode.Stroke).isEmpty())
    }

    @Test fun pointEraserSplitsSparseLine() {
        val line = stroke(0f to 0f, 100f to 0f)
        val pieces = eraseStroke(line, listOf(InkPoint(50f, 0f)), EraserMode.Partial)
        assertEquals(2, pieces.size)
        assertTrue(pieces[0].samples.points().all { it.x < 40f })
        assertTrue(pieces[1].samples.points().all { it.x > 60f })
        assertEquals(2, pieces.map { it.stroke.id }.toSet().size)
    }

    @Test fun erasingOutsideLeavesStrokeIntact() {
        val line = stroke(0f to 0f, 100f to 0f)
        assertSame(line, eraseStroke(line, listOf(InkPoint(50f, 40f)), EraserMode.Partial).single())
    }

    @Test fun scratchRequiresReversalsProximityAndSpeed() {
        val existing = stroke(8f to 8f, 28f to 8f)
        val scribble = stroke(0f to 0f, 36f to 3f, 0f to 6f, 36f to 9f, 0f to 12f, 36f to 15f)
        val detector = ScratchDetector()
        assertEquals(setOf("s"), detector.targets(scribble.samples, listOf(existing)))
        assertTrue(detector.targets(existing.samples, listOf(existing)).isEmpty())
        scribble.samples[scribble.samples.lastIndex] = 1000f
        assertTrue(detector.targets(scribble.samples, listOf(existing)).isEmpty())
    }
}
