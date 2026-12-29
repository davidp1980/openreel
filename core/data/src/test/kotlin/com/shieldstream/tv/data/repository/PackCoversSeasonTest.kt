package com.shieldstream.tv.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackCoversSeasonTest {

    @Test
    fun `matches exact season and multi-season ranges`() {
        assertTrue(packCoversSeason("Show.S02.1080p.WEB-DL", 2))
        assertFalse(packCoversSeason("Show.S02.1080p.WEB-DL", 1))
        assertTrue(packCoversSeason("Show.S01-S05.Complete.1080p", 3))
        assertFalse(packCoversSeason("Show.S01-S05.Complete.1080p", 6))
        assertTrue(packCoversSeason("Show.Season 1 to 3.1080p", 2))
        assertTrue(packCoversSeason("Serie.Temporadas 1 a 4.Castellano", 4))
    }

    @Test
    fun `rejects S02 Complete when requesting season 1`() {
        assertFalse(packCoversSeason("Show.S02.Complete.1080p", 1))
        assertTrue(packCoversSeason("Show.S02.Complete.1080p", 2))
        assertTrue(packCoversSeason("Show.Complete.Series.1080p", 1))
    }
}
