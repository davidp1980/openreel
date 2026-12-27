package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceExclusionsTest {

    @Test
    fun `empty exclusions keep every source`() {
        val sources = listOf(
            source(Quality.UHD_2160, HdrType.DOLBY_VISION),
            source(Quality.SD, HdrType.SDR),
            source(Quality.FHD_1080, HdrType.SDR).copy(id = "3d", is3d = true),
        )
        val exclusions = SourceExclusions(exclude3d = false)

        assertTrue(exclusions.isEmpty)
        assertEquals(sources, exclusions.filter(sources))
    }

    @Test
    fun `default exclusions hide 3D sources while keeping 2D sources`() {
        val twoD = source(Quality.FHD_1080, HdrType.SDR).copy(id = "2d", is3d = false)
        val threeD = source(Quality.FHD_1080, HdrType.SDR).copy(id = "3d", is3d = true)
        val defaults = SourceExclusions()

        assertTrue(defaults.exclude3d)
        assertFalse(defaults.isEmpty)
        assertTrue(defaults.excludes(threeD))
        assertFalse(defaults.excludes(twoD))
        assertEquals(listOf(twoD), defaults.filter(listOf(twoD, threeD)))
        assertEquals(listOf(twoD, threeD), SourceExclusions(exclude3d = false).filter(listOf(twoD, threeD)))
    }

    @Test
    fun `quality and video feature exclusions are combined`() {
        val exclusions = SourceExclusions(
            qualities = setOf(Quality.UHD_2160),
            hdrTypes = setOf(HdrType.DOLBY_VISION),
        )
        val uhdSdr = source(Quality.UHD_2160, HdrType.SDR)
        val fullHdDolbyVision = source(Quality.FHD_1080, HdrType.DOLBY_VISION)
        val fullHdHdr10 = source(Quality.FHD_1080, HdrType.HDR10)

        assertTrue(exclusions.excludes(uhdSdr))
        assertTrue(exclusions.excludes(fullHdDolbyVision))
        assertFalse(exclusions.excludes(fullHdHdr10))
        assertEquals(
            listOf(fullHdHdr10),
            exclusions.filter(listOf(uhdSdr, fullHdDolbyVision, fullHdHdr10)),
        )
    }

    @Test
    fun `audio exclusions match any advertised codec`() {
        val exclusions = SourceExclusions(audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DTS))
        val atmosTrueHd = source(Quality.UHD_2160, HdrType.DOLBY_VISION).copy(
            audioCodecs = setOf(AudioCodec.DOLBY_ATMOS, AudioCodec.DOLBY_TRUEHD),
        )
        val dtsX = source(Quality.FHD_1080, HdrType.HDR10).copy(
            audioCodecs = AudioCodec.parse("DTS:X"),
        )
        val aac = source(Quality.FHD_1080, HdrType.SDR).copy(audioCodecs = setOf(AudioCodec.AAC))

        assertTrue(exclusions.excludes(atmosTrueHd))
        assertTrue(exclusions.excludes(dtsX))
        assertFalse(exclusions.excludes(aac))
        assertEquals(listOf(aac), exclusions.filter(listOf(atmosTrueHd, dtsX, aac)))
    }

    @Test
    fun `size options increase in steps and end without a limit`() {
        assertEquals(
            listOf(1, 2, 4, 8, 20).map(SourceSizeLimits::gigabytes) + null,
            SourceSizeLimits.OPTIONS,
        )
    }

    @Test
    fun `size limit excludes only known sizes above the limit`() {
        val limit = SourceSizeLimits.gigabytes(1)
        val exclusions = SourceExclusions(maxSizeBytes = limit)
        val exact = source(Quality.FHD_1080, HdrType.SDR).copy(id = "exact", sizeBytes = limit)
        val oversized = source(Quality.FHD_1080, HdrType.SDR).copy(id = "oversized", sizeBytes = limit + 1)
        val unknown = source(Quality.FHD_1080, HdrType.SDR).copy(id = "unknown", sizeBytes = 0)

        assertFalse(exclusions.isEmpty)
        assertFalse(exclusions.excludes(exact))
        assertTrue(exclusions.excludes(oversized))
        assertFalse(exclusions.excludes(unknown))
        assertEquals(listOf(exact, unknown), exclusions.filter(listOf(exact, oversized, unknown)))
    }

    private fun source(quality: Quality, hdrType: HdrType) = StreamSource(
        id = "$quality-$hdrType",
        title = "Source",
        infoHash = idHash(quality, hdrType),
        fileIdx = null,
        magnet = "",
        quality = quality,
        hdrType = hdrType,
        sizeBytes = 1_000,
        seeders = 1,
        isCached = true,
    )

    private fun idHash(quality: Quality, hdrType: HdrType) = "${quality.name}-${hdrType.name}"
}
