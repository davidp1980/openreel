package com.shieldstream.tv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DebridServiceTest {
    @Test
    fun `only services with an in-app magnet resolver enable independent scrapers`() {
        val supported = DebridService.entries.filter { it.supportsDirectMagnetResolution }.toSet()

        assertEquals(setOf(DebridService.REAL_DEBRID, DebridService.ALLDEBRID), supported)
    }

    @Test
    fun `services with direct magnet resolution do not route Torrentio through external servers`() {
        val direct = DebridService.entries.filter { !it.viaTorrentio }.toSet()

        assertEquals(setOf(DebridService.REAL_DEBRID, DebridService.ALLDEBRID), direct)
    }
}
