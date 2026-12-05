package com.localnote.app.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportTest {
    @Test
    fun fitsAndCentersThePage() {
        val viewport = Viewport(100f, 200f)
        viewport.resize(100, 100)
        assertEquals(0.5f, viewport.scale)
        assertEquals(25f, viewport.x)
        assertTrue(viewport.contains(50f, 50f))
        assertFalse(viewport.contains(24f, 50f))
    }

    @Test
    fun keepsThePinchAnchorWhenThereIsRoomToPan() {
        val viewport = Viewport(100f, 100f)
        viewport.resize(100, 100)
        viewport.move(55f, 45f, 60f, 40f, 2f)
        assertEquals(2f, viewport.zoom)
        assertEquals(55f, (60f - viewport.x) / viewport.scale)
        assertEquals(45f, (40f - viewport.y) / viewport.scale)
    }

    @Test
    fun clampsZoomAndKeepsThePageInView() {
        val viewport = Viewport(100f, 100f)
        viewport.resize(100, 100)
        viewport.move(50f, 50f, 500f, 500f, 30f)
        assertEquals(8f, viewport.zoom)
        assertEquals(0f, viewport.x)
        viewport.move(50f, 50f, 50f, 50f, 0.001f)
        assertEquals(0.5f, viewport.zoom)
        assertEquals(25f, viewport.x)
    }

    @Test
    fun extendablePageFitsWidthAndCanGrowWithoutRepositioningInk() {
        val viewport = Viewport(100f, 300f, extendable = true)
        viewport.resize(100, 200)
        assertEquals(1f, viewport.scale)
        assertEquals(0f, viewport.y)
        viewport.move(50f, 100f, 50f, 0f, 1f)
        assertTrue(viewport.nearBottom())
        viewport.grow(600f)
        assertEquals(-100f, viewport.y)
        assertFalse(viewport.nearBottom())
    }
}
