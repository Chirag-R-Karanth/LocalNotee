package com.localnote.app.ink

import com.localnote.app.domain.ShapeType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeRecognizerTest {
    @Test fun recognizesNoisyLine() {
        val line = List(30) { InkPoint(it * 4f, it * 2f + if (it % 2 == 0) 1f else -1f) }
        assertEquals(ShapeType.Line, ShapeRecognizer.recognize(line)?.type)
    }

    @Test fun recognizesRectangleWithJitter() {
        val vertices = listOf(InkPoint(0f, 0f), InkPoint(90f, 0f), InkPoint(90f, 50f), InkPoint(0f, 50f), InkPoint(0f, 0f))
        val outline = vertices.zipWithNext().flatMap { (a, b) ->
            List(12) { i ->
                val t = i / 12f
                InkPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t + i % 2)
            }
        } + vertices.last()
        assertEquals(ShapeType.Rectangle, ShapeRecognizer.recognize(outline)?.type)
    }

    @Test fun recognizesNoisyOval() {
        val ellipse = List(65) { i ->
            val angle = i * PI / 32
            InkPoint(60 * cos(angle).toFloat() + i % 3, 35 * sin(angle).toFloat())
        }
        assertEquals(ShapeType.Ellipse, ShapeRecognizer.recognize(ellipse)?.type)
    }

    @Test fun recognizesAnArrowWithReturnToTip() {
        val points = listOf(
            InkPoint(0f, 0f), InkPoint(100f, 0f), InkPoint(82f, -19f),
            InkPoint(100f, 0f), InkPoint(82f, 19f),
        )
        assertEquals(ShapeType.Arrow, ShapeRecognizer.recognize(points)?.type)
    }

    @Test fun lassoSelectsCrossingSegmentsAndRejectsOutside() {
        val polygon = ShapeRecognizer.outline(ShapeType.Rectangle, InkPoint(10f, 10f), InkPoint(30f, 30f))
        val lasso = LassoGeometry(polygon)
        assertTrue(lasso.includes(listOf(InkPoint(0f, 20f), InkPoint(40f, 20f))))
        assertFalse(lasso.includes(listOf(InkPoint(0f, 40f), InkPoint(40f, 40f))))
        assertNotNull(polygon.envelope())
    }
}
