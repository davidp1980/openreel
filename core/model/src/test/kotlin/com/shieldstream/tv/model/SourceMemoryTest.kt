package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceMemoryTest {
    private fun source(
        id: String,
        title: String,
        infoHash: String = "hash-$id",
        quality: Quality = Quality.FHD_1080,
        provider: String = "Torrentio",
        isCached: Boolean = true,
        directUrl: String? = null,
    ) = StreamSource(
        id = id,
        title = title,
        infoHash = infoHash,
        fileIdx = null,
        magnet = "",
        quality = quality,
        hdrType = HdrType.SDR,
        sizeBytes = 1_000L,
        seeders = 10,
        isCached = isCached,
        directUrl = directUrl,
        provider = provider,
    )

    @Test
    fun `releaseGroup extracts group and ignores codec or language suffixes`() {
        assertEquals("ntb", SourceMemory.releaseGroup("Show.S01E01.1080p.WEB-DL.DDP5.1-NTb.mkv"))
        assertEquals("flux", SourceMemory.releaseGroup("Movie.2026.2160p.DV.HDR-FLUX"))
        assertNull(SourceMemory.releaseGroup("Movie.2026.1080p.WEB-DL.x265-HEVC.mkv"))
        assertNull(SourceMemory.releaseGroup("Movie.2026.1080p-CAST.mkv"))
    }

    @Test
    fun `prefer promotes usable source sharing release group`() {
        val other = source("1", "Show.S01E02.1080p-OTHER.mkv")
        val matching = source("2", "Show.S01E02.1080p-NTb.mkv")
        val sig = SourceMemory.signature(source("prev", "Show.S01E01.1080p-NTb.mkv"))

        val ordered = SourceMemory.prefer(listOf(other, matching), sig) { it.isCached }

        assertEquals(listOf("2", "1"), ordered.map { it.id })
    }

    @Test
    fun `prefer ignores uncached match`() {
        val other = source("1", "Show.S01E02.1080p-OTHER.mkv", isCached = true)
        val uncachedMatch = source("2", "Show.S01E02.1080p-NTb.mkv", isCached = false)
        val sig = SourceMemory.signature(source("prev", "Show.S01E01.1080p-NTb.mkv"))

        val ordered = SourceMemory.prefer(listOf(other, uncachedMatch), sig) { it.isCached }

        assertEquals(listOf("1", "2"), ordered.map { it.id })
    }

    @Test
    fun `ExternalSubtitleMemory scores release group higher than provider`() {
        val remembered = ExternalSubtitle(
            provider = "SubDL",
            id = "1",
            release = "Show.S01E01.1080p-NTb",
            language = "es",
            hearingImpaired = false,
            downloadUrl = "https://example.test/1",
        )
        val sig = ExternalSubtitleMemory.signature(remembered)
        val sameGroup = remembered.copy(provider = "OpenSubtitles.com", id = "2", release = "Show.S01E02.1080p-NTb")
        val sameProvider = remembered.copy(id = "3", release = "Show.S01E02.1080p-OTHER")

        assertEquals("es", ExternalSubtitleMemory.language(sig))
        assertTrue(ExternalSubtitleMemory.score(sameGroup, sig) > ExternalSubtitleMemory.score(sameProvider, sig))
    }

    @Test
    fun `brokenKey normalizes infoHash and falls back to id`() {
        val withHash = source("1", "A", infoHash = "  ABC123  ")
        val withoutHash = source("fallback-id", "B", infoHash = "   ")

        assertEquals("abc123", withHash.brokenKey())
        assertTrue(withHash.isMarkedBroken(setOf("abc123")))
        assertFalse(withHash.isMarkedBroken(setOf("other")))
        assertEquals("fallback-id", withoutHash.brokenKey())
    }
}
