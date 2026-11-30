package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PlaybackTelemetryTest {

    @Test
    fun `meter returns null until minimum samples and span are met`() {
        val meter = VideoBitrateMeter()
        val frameDurationUs = 41_667L // ~24 fps

        // 9 samples is below MIN_SAMPLES (10), even if span is >= 0.8s
        for (i in 0 until 9) {
            meter.recordSample(i * 100_000L, 50_000)
        }
        assertNull(meter.currentBitrateBps())

        // 10+ samples but total span < 0.8s (10 * 41.667ms = 375ms)
        meter.reset()
        for (i in 0 until 15) {
            meter.recordSample(i * frameDurationUs, 50_000)
        }
        assertNull(meter.currentBitrateBps())
    }

    @Test
    fun `meter calculates accurate CBR bitrate at 24fps`() {
        val meter = VideoBitrateMeter()
        // 24 fps = 41,666.67 us per frame.
        // Target 24 Mbps = 3,000,000 bytes/sec = 125,000 bytes/frame.
        for (i in 0 until 48) {
            val ptsUs = (i * 1_000_000L) / 24L
            meter.recordSample(ptsUs, 125_000)
        }
        val bps = meter.currentBitrateBps()
        assertNotNull(bps)
        assertTrue("Expected ~24 Mbps, got $bps", abs(bps!! - 24_000_000L) < 200_000L)
    }

    @Test
    fun `meter handles out-of-order B-frames without resetting`() {
        val meter = VideoBitrateMeter()
        // Typical IBBP reordering within a 24fps stream (up to ~125ms reorder)
        val reorderedIndices = listOf(
            0, 3, 1, 2, 6, 4, 5, 9, 7, 8, 12, 10, 11,
            15, 13, 14, 18, 16, 17, 21, 19, 20, 24, 22, 23,
        )
        for (idx in reorderedIndices) {
            val ptsUs = (idx * 1_000_000L) / 24L
            meter.recordSample(ptsUs, 100_000)
        }
        val bps = meter.currentBitrateBps()
        assertNotNull(bps)
        // 100,000 bytes/frame * 24 fps * 8 = 19.2 Mbps
        assertTrue("Expected ~19.2 Mbps, got $bps", abs(bps!! - 19_200_000L) < 300_000L)
    }

    @Test
    fun `meter sliding window adapts when bitrate changes`() {
        val meter = VideoBitrateMeter()
        // First 4 seconds at 10 Mbps (25 fps, 50,000 bytes/frame)
        for (i in 0 until 100) {
            meter.recordSample(i * 40_000L, 50_000)
        }
        val initialBps = meter.currentBitrateBps()!!
        assertTrue("Expected ~10 Mbps, got $initialBps", abs(initialBps - 10_000_000L) < 200_000L)

        // Next 4 seconds at 40 Mbps (25 fps, 200,000 bytes/frame)
        for (i in 100 until 200) {
            meter.recordSample(i * 40_000L, 200_000)
        }
        val newBps = meter.currentBitrateBps()!!
        assertTrue("Expected ~40 Mbps, got $newBps", abs(newBps - 40_000_000L) < 500_000L)
    }

    @Test
    fun `meter resets on backward and forward seek discontinuities`() {
        val meter = VideoBitrateMeter()
        for (i in 0 until 30) {
            meter.recordSample(i * 40_000L + 10_000_000L, 50_000)
        }
        assertNotNull(meter.currentBitrateBps())

        // Backward jump > 2s resets
        meter.recordSample(5_000_000L, 50_000)
        assertNull(meter.currentBitrateBps())

        // Refill at new position
        for (i in 1 until 30) {
            meter.recordSample(5_000_000L + i * 40_000L, 50_000)
        }
        assertNotNull(meter.currentBitrateBps())

        // Forward jump > 5s resets
        meter.recordSample(20_000_000L, 50_000)
        assertNull(meter.currentBitrateBps())
    }

    @Test
    fun `meter handles large MPEG-TS initial PTS and retains value when paused`() {
        val meter = VideoBitrateMeter()
        val basePtsUs = 50_000_000_000L // ~13.8 hours
        for (i in 0 until 30) {
            meter.recordSample(basePtsUs + i * 40_000L, 75_000)
        }
        val bps = meter.currentBitrateBps()
        assertNotNull(bps)
        // Retains last value when no new samples arrive (e.g. paused)
        assertEquals(bps, meter.currentBitrateBps())
    }

    @Test
    fun `meter ignores invalid samples and reset clears state`() {
        val meter = VideoBitrateMeter()
        for (i in 0 until 30) {
            meter.recordSample(i * 40_000L, 50_000)
        }
        val before = meter.currentBitrateBps()
        assertNotNull(before)

        meter.recordSample(-1L, 50_000)
        meter.recordSample(2_000_000L, 0)
        meter.recordSample(2_000_000L, -100)
        assertEquals(before, meter.currentBitrateBps())

        meter.reset()
        assertNull(meter.currentBitrateBps())
    }

    @Test
    fun `PlaybackBitrate formats values and applies resolution priority`() {
        assertNull(PlaybackBitrate.format(0L))
        assertNull(PlaybackBitrate.format(-500L))
        assertEquals("850 kbps", PlaybackBitrate.format(850_000L))
        assertEquals("1.0 Mbps", PlaybackBitrate.format(1_000_000L))
        assertEquals("24.8 Mbps", PlaybackBitrate.format(24_800_000L))
        assertEquals("105 Mbps", PlaybackBitrate.format(105_400_000L))

        assertEquals(15_000_000L, PlaybackBitrate.resolve(15_000_000L, 12_000_000, 10_000_000))
        assertEquals(12_000_000L, PlaybackBitrate.resolve(null, 12_000_000, 10_000_000))
        assertEquals(12_000_000L, PlaybackBitrate.resolve(0L, 12_000_000, 10_000_000))
        assertEquals(10_000_000L, PlaybackBitrate.resolve(null, -1, 10_000_000))
        assertNull(PlaybackBitrate.resolve(null, -1, -1))
    }

    @Test
    fun `PlaybackFileName resolves cleanly across sources and skips live`() {
        assertNull(
            PlaybackFileName.resolve(
                sourceFileName = "Movie.mkv",
                resolvedUrl = "https://cdn.example/Movie.mkv",
                sourceTitle = "Movie Source",
                displayTitle = "Movie",
                isLive = true,
            ),
        )

        // Prefers sourceFileName and strips folder path
        assertEquals(
            "Show.S01E02.1080p.mkv",
            PlaybackFileName.resolve(
                sourceFileName = "Season 1/Show.S01E02.1080p.mkv",
                resolvedUrl = "https://cdn.example/other.mp4",
                sourceTitle = "Other",
                displayTitle = "Show",
                isLive = false,
            ),
        )

        // Extracts from resolvedUrl and preserves '+' characters
        assertEquals(
            "Movie.2025.2160p.HDR10+.DD+.mkv",
            PlaybackFileName.resolve(
                sourceFileName = null,
                resolvedUrl = "https://cdn.example/d/ABC/Movie.2025.2160p.HDR10+.DD%2B.mkv?token=123#frag",
                sourceTitle = "Movie",
                displayTitle = "Movie",
                isLive = false,
            ),
        )

        // Tolerates malformed percent-encoding
        assertEquals(
            "Movie%ZZ.mkv",
            PlaybackFileName.resolve(
                sourceFileName = null,
                resolvedUrl = "https://cdn.example/Movie%ZZ.mkv",
                sourceTitle = "Movie",
                displayTitle = "Movie",
                isLive = false,
            ),
        )

        // Rejects manifest/extensionless URLs and falls back to sourceTitle if distinct from displayTitle
        assertEquals(
            "Torrentio Release Title",
            PlaybackFileName.resolve(
                sourceFileName = null,
                resolvedUrl = "https://cdn.example/stream/playlist.m3u8",
                sourceTitle = "Torrentio Release Title\n💾 10 GB",
                displayTitle = "Movie",
                isLive = false,
            ),
        )

        // Ignores sourceTitle when identical to displayTitle
        assertNull(
            PlaybackFileName.resolve(
                sourceFileName = null,
                resolvedUrl = "https://cdn.example/video",
                sourceTitle = "Movie",
                displayTitle = "movie",
                isLive = false,
            ),
        )
    }
}
