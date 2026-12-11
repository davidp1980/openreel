package com.shieldstream.tv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeopardPatternTest {

    @Test
    fun `background tile generates expected opaque pixels with multiple palette colors`() {
        val size = LeopardTiles.BACKGROUND_SIZE
        val pixels = generateLeopardTilePixels(size, LeopardPalettes.Background)
        assertEquals(size * size, pixels.size)
        assertTrue(pixels.all { it ushr 24 == 0xFF })
        val distinctColors = pixels.toSet()
        assertTrue("Expected distinct colors for base, inner rose, and dark rings", distinctColors.size > 10)
        assertTrue(LeopardPalettes.Background.base in distinctColors)
    }

    @Test
    fun `accent tile generates expected opaque hot-pink leopard pixels`() {
        val size = LeopardTiles.ACCENT_SIZE
        val pixels = generateLeopardTilePixels(size, LeopardPalettes.Accent)
        assertEquals(size * size, pixels.size)
        assertTrue(pixels.all { it ushr 24 == 0xFF })
        val distinctColors = pixels.toSet()
        assertTrue("Expected distinct colors for hot-pink base, inner, and dark rings", distinctColors.size > 10)
        assertTrue(LeopardPalettes.Accent.base in distinctColors)
    }
}
