package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Test

class HdrTypeQualityTest {

    @Test
    fun `HdrType ignores audio Dolby and fake HDR tags`() {
        assertEquals(HdrType.SDR, HdrType.fromName("Movie.2024.1080p.WEB-DL.Dolby.Atmos.DDP5.1"))
        assertEquals(HdrType.SDR, HdrType.fromName("Movie.2024.1080p.Dolby.Digital.Plus"))
        assertEquals(HdrType.SDR, HdrType.fromName("Movie.2024.1080p.Dolby.TrueHD"))
        assertEquals(HdrType.SDR, HdrType.fromName("Movie.2024.HDRip.x264"))
        assertEquals(HdrType.SDR, HdrType.fromName("Movie.2024.1080p.HDRezka"))

        assertEquals(HdrType.DOLBY_VISION, HdrType.fromName("Movie.2024.2160p.Dolby.Vision.Atmos"))
        assertEquals(HdrType.DOLBY_VISION, HdrType.fromName("Movie.2024.2160p.DoVi.HDR10"))
        assertEquals(HdrType.DOLBY_VISION, HdrType.fromName("Movie.2024.2160p.DV.MKV"))
        assertEquals(HdrType.HDR10_PLUS, HdrType.fromName("Movie.2024.2160p.HDR10+.x265"))
        assertEquals(HdrType.HDR10_PLUS, HdrType.fromName("Movie.2024.2160p.HDR10Plus"))
        assertEquals(HdrType.HDR10, HdrType.fromName("Movie.2024.2160p.HDR.x265"))
        assertEquals(HdrType.HLG, HdrType.fromName("Movie.2024.2160p.HLG.x265"))
    }

    @Test
    fun `Quality avoids UHD 1080p, Wolfmax4k, bitrate and substring false positives`() {
        assertEquals(Quality.FHD_1080, Quality.fromName("Movie.2024.1080p.UHD.BluRay.x265"))
        assertEquals(Quality.FHD_1080, Quality.fromName("Pelicula.Wolfmax4k.1080p.Castellano"))
        assertEquals(Quality.UHD_2160, Quality.fromName("Movie.2024.2160p.UHD.BluRay"))
        assertEquals(Quality.UHD_2160, Quality.fromName("Movie.2024.4K.WEB-DL"))
        assertEquals(Quality.UNKNOWN, Quality.fromName("Movie.2024.AAC.224kbps"))
        assertEquals(Quality.UNKNOWN, Quality.fromName("Wednesday.S01E01.WEB-DL"))
        assertEquals(Quality.SD, Quality.fromName("Movie.2005.480p.DVDRip.XviD"))
        assertEquals(Quality.SD, Quality.fromName("Movie.2005.576p.SD"))
    }
}
