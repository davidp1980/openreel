package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeNamesTest {

    @Test
    fun `matches ignores audio channel numbers like DDP5_1`() {
        assertFalse(EpisodeNames.matches("Movie.2024.1080p.DDP5.1.mkv", season = 5, episode = 1))
        assertFalse(EpisodeNames.matches("Show.S01E02.AAC.2.0.mkv", season = 2, episode = 0))
        assertFalse(EpisodeNames.matches("Show.S01E02.DTS.7.1.mkv", season = 7, episode = 1))
    }

    @Test
    fun `matches recognizes standard and Spanish episode patterns`() {
        assertTrue(EpisodeNames.matches("Show.S03E05.1080p.mkv", 3, 5))
        assertTrue(EpisodeNames.matches("Show.T02E04.Castellano.mkv", 2, 4))
        assertTrue(EpisodeNames.matches("Show.S01E05E06.mkv", 1, 5))
        assertTrue(EpisodeNames.matches("Show.S01E05E06.mkv", 1, 6))
        assertTrue(EpisodeNames.matches("Show.3x05.mkv", 3, 5))
        assertTrue(EpisodeNames.matches("Serie.Cap.305.mkv", 3, 5))
        assertTrue(EpisodeNames.matches("Serie.Capitulo.305.mkv", 3, 5))
        assertTrue(EpisodeNames.matches("Serie.Temporada.3.Capitulo.5.mkv", 3, 5))
        assertFalse(EpisodeNames.matches("Serie.Cap.306.mkv", 3, 5))
    }

    @Test
    fun `isAnother detects explicit different episode`() {
        assertTrue(EpisodeNames.isAnother("Show.S01E02.mkv", 1, 1))
        assertTrue(EpisodeNames.isAnother("Show.Cap.204.mkv", 2, 3))
        assertFalse(EpisodeNames.isAnother("Show.S01E01.mkv", 1, 1))
        assertFalse(EpisodeNames.isAnother("Movie.2024.DDP5.1.mkv", 5, 1))
    }

    @Test
    fun `pick respects folder season for loose episode numbers`() {
        val paths = listOf(
            "Show Season 1/05 - Pilot.mkv",
            "Show Season 2/05 - Return.mkv",
        )
        assertEquals(1, EpisodeNames.pick(paths, season = 2, episode = 5))
        assertNull(EpisodeNames.pick(paths, season = 3, episode = 5))
        assertEquals(0, EpisodeNames.pick(listOf("Show - 05.mkv"), season = 1, episode = 5))
    }
}
