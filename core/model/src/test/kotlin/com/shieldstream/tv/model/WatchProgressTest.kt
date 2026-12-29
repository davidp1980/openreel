package com.shieldstream.tv.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchProgressTest {

    @Test
    fun `countsForRecommendations requires watched or meaningful playback`() {
        // Watched (including synthetic marked-watched entries) always count.
        assertTrue(WatchProgress(1L, 1L, updatedAt = 1L).countsForRecommendations)
        assertTrue(WatchProgress(positionMs = 6_800_000L, durationMs = 7_200_000L, updatedAt = 1L).countsForRecommendations)

        // Zero duration or short checks do not count.
        assertFalse(WatchProgress(positionMs = 60_000L, durationMs = 0L, updatedAt = 1L).countsForRecommendations)
        assertFalse(WatchProgress(positionMs = 30_000L, durationMs = 1_320_000L, updatedAt = 1L).countsForRecommendations)
        assertFalse(WatchProgress(positionMs = 2 * 60_000L, durationMs = 22 * 60_000L, updatedAt = 1L).countsForRecommendations)
        assertFalse(WatchProgress(positionMs = 4 * 60_000L, durationMs = 12 * 60_000L, updatedAt = 1L).countsForRecommendations)
        assertFalse(WatchProgress(positionMs = 10 * 60_000L, durationMs = 120 * 60_000L, updatedAt = 1L).countsForRecommendations)
        assertFalse(WatchProgress(positionMs = 20 * 60_000L, durationMs = 120 * 60_000L, updatedAt = 1L).countsForRecommendations)

        // Meaningful playback (>= 25% and >= 5 min) counts.
        assertTrue(WatchProgress(positionMs = 6 * 60_000L, durationMs = 22 * 60_000L, updatedAt = 1L).countsForRecommendations)
        assertTrue(WatchProgress(positionMs = 15 * 60_000L, durationMs = 50 * 60_000L, updatedAt = 1L).countsForRecommendations)
        assertTrue(WatchProgress(positionMs = 30 * 60_000L, durationMs = 120 * 60_000L, updatedAt = 1L).countsForRecommendations)
    }

    @Test
    fun `finishedBefore keeps watched status while allowing rewatch resume`() {
        val midRewatch = WatchProgress(
            positionMs = 120_000L,
            durationMs = 3_600_000L,
            updatedAt = 2L,
            finishedBefore = true,
        )
        assertTrue(midRewatch.isWatched)
        assertTrue(midRewatch.isResumable)
        assertTrue(midRewatch.countsForRecommendations)

        val finishedAgain = midRewatch.copy(positionMs = 3_500_000L)
        assertTrue(finishedAgain.isWatched)
        assertFalse(finishedAgain.isResumable)
    }
}
