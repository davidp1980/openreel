package com.shieldstream.tv.domain

import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.HdrPreference
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.QualityPreference
import com.shieldstream.tv.model.SizePreference
import com.shieldstream.tv.model.SourceLanguagePreference
import com.shieldstream.tv.model.SourcePriorityCriterion
import com.shieldstream.tv.model.SourceSortConfig
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.VideoCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrioritizeSourcesUseCaseTest {
    private val prioritize = PrioritizeSourcesUseCase()

    @Test
    fun `hardware AV1 is not penalized or labelled as CPU decoding`() {
        val av1 = source(id = "av1", videoCodec = VideoCodec.AV1, softwareDecode = true)
        val hevc = source(id = "hevc", videoCodec = VideoCodec.HEVC)

        val result = prioritize(
            listOf(av1, hevc),
            supportedHdr = setOf(HdrType.SDR),
            hardwareVideoCodecs = setOf(VideoCodec.AV1, VideoCodec.HEVC),
        )

        assertEquals("av1", result.first().id)
        assertFalse(result.first().softwareDecode)
    }

    @Test
    fun `software AV1 remains behind an equivalent hardware source`() {
        val av1 = source(id = "av1", videoCodec = VideoCodec.AV1, softwareDecode = true)
        val hevc = source(id = "hevc", videoCodec = VideoCodec.HEVC)

        val result = prioritize(
            listOf(av1, hevc),
            supportedHdr = setOf(HdrType.SDR),
            hardwareVideoCodecs = setOf(VideoCodec.HEVC),
        )

        assertEquals("hevc", result.first().id)
        assertTrue(result.last().softwareDecode)
    }

    @Test
    fun `4K AV1 requires a hardware decoder`() {
        val av1 = source(
            id = "av1-4k",
            quality = Quality.UHD_2160,
            videoCodec = VideoCodec.AV1,
            softwareDecode = true,
        )
        val hevc = source(id = "hevc-4k", quality = Quality.UHD_2160, videoCodec = VideoCodec.HEVC)

        val softwareOnly = prioritize(
            listOf(av1, hevc),
            supportedHdr = setOf(HdrType.SDR),
            hardwareVideoCodecs = setOf(VideoCodec.HEVC),
        )
        val hardwareAv1 = prioritize(
            listOf(av1, hevc),
            supportedHdr = setOf(HdrType.SDR),
            hardwareVideoCodecs = setOf(VideoCodec.HEVC, VideoCodec.AV1),
        )

        assertEquals(listOf("hevc-4k"), softwareOnly.map { it.id })
        assertEquals(setOf("av1-4k", "hevc-4k"), hardwareAv1.map { it.id }.toSet())
    }

    @Test
    fun `upscaled 1080p DS4K is not mistaken for AV1 4K`() {
        val av1 = source(
            id = "av1-upscaled",
            title = "Movie.1080p.DS4K.AV1",
            quality = Quality.UHD_2160,
            videoCodec = VideoCodec.AV1,
            softwareDecode = true,
        )

        val result = prioritize(
            listOf(av1),
            supportedHdr = setOf(HdrType.SDR),
            hardwareVideoCodecs = emptySet(),
        )

        assertEquals(listOf("av1-upscaled"), result.map { it.id })
    }

    @Test
    fun `Spanish-first puts advertised Spanish audio ahead of other languages and cache status`() {
        val cached = source(id = "cached", isCached = true, seeders = 100, languages = listOf("EN"))
        val spanish = source(
            id = "spanish",
            title = "Movie.Castellano.1080p",
            isCached = false,
            seeders = 1,
            languages = listOf("ES"),
        )

        val spanishFirst = prioritize(
            listOf(cached, spanish),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = true,
        )
        val languageNeutral = prioritize(
            listOf(cached, spanish),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = false,
        )

        assertEquals(listOf("spanish", "cached"), spanishFirst.map { it.id })
        assertEquals(listOf("cached", "spanish"), languageNeutral.map { it.id })
    }

    @Test
    fun `Spanish-first ranks Latino-only releases below Castellano and English`() {
        val latinoTitle = source(
            id = "latino-title",
            title = "Movie.Español.Latino.1080p",
            isCached = true,
            languages = listOf("LAT"),
        )
        val dualLatino = source(
            id = "dual-latino",
            title = "Movie.Dual.Latino.1080p",
            isCached = true,
            languages = listOf("EN"),
        )
        val english = source(
            id = "english",
            title = "Movie.1080p",
            isCached = true,
            languages = listOf("EN"),
        )
        val castellano = source(
            id = "castellano",
            title = "Movie.Castellano.1080p",
            isCached = false,
            languages = listOf("ES"),
        )
        val multiBoth = source(
            id = "multi-both",
            title = "Movie.Castellano.Latino.1080p",
            isCached = true,
            languages = listOf("ES", "LAT"),
        )

        val result = prioritize(
            listOf(latinoTitle, dualLatino, english, castellano, multiBoth),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = true,
        )

        assertEquals(
            listOf("multi-both", "castellano", "english", "latino-title", "dual-latino"),
            result.map { it.id },
        )
    }

    @Test
    fun `unspecified cached source is not demoted below uncached multilingual source without Spanish-first`() {
        val multilingual = source(
            id = "multilingual",
            isCached = false,
            languages = listOf("EN", "RU"),
        )
        val unspecified = source(id = "unspecified", isCached = true)

        val result = prioritize(
            listOf(multilingual, unspecified),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = false,
        )

        assertEquals(listOf("unspecified", "multilingual"), result.map { it.id })
    }

    @Test
    fun `Spanish-first prioritizes Dual Castellano plus VO over Castellano, VO, and Latino`() {
        val latinoWithEsFlag = source(
            id = "latino-es-flag",
            title = "Serie.Dual.Latino.Ingles.1080p",
            languages = listOf("ES", "EN"),
        )
        val vo = source(id = "vo", title = "Serie.1080p", languages = listOf("EN"))
        val castellano = source(id = "castellano", title = "Serie.Castellano.1080p", languages = listOf("ES"))
        val dualCastellanoVo = source(
            id = "dual-cast-vo",
            title = "Serie.Dual.Castellano.Ingles.1080p",
            languages = listOf("ES", "EN"),
        )

        val result = prioritize(
            listOf(latinoWithEsFlag, vo, castellano, dualCastellanoVo),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = true,
        )

        assertEquals(listOf("dual-cast-vo", "castellano", "vo", "latino-es-flag"), result.map { it.id })
    }

    @Test
    fun `resolution outranks HDR within the same availability tier`() {
        val dv1080 = source(id = "dv-1080", quality = Quality.FHD_1080, hdrType = HdrType.DOLBY_VISION)
        val sdr4k = source(id = "sdr-4k", quality = Quality.UHD_2160, hdrType = HdrType.SDR)

        val result = prioritize(
            listOf(dv1080, sdr4k),
            supportedHdr = setOf(HdrType.SDR, HdrType.HDR10, HdrType.DOLBY_VISION),
        )

        assertEquals(listOf("sdr-4k", "dv-1080"), result.map { it.id })
    }

    @Test
    fun `empty supportedHdr does not promote HDR over SDR under AUTOMATIC`() {
        val smallerDv = source(
            id = "smaller-dv",
            hdrType = HdrType.DOLBY_VISION,
            sizeBytes = 5_000_000_000L,
        )
        val largerSdr = source(
            id = "larger-sdr",
            hdrType = HdrType.SDR,
            sizeBytes = 10_000_000_000L,
        )

        val result = prioritize(
            listOf(smallerDv, largerSdr),
            supportedHdr = emptySet(),
            hdrPreference = HdrPreference.AUTOMATIC,
        )

        assertEquals(listOf("larger-sdr", "smaller-dv"), result.map { it.id })
    }

    @Test
    fun `PREFER_SDR puts SDR ahead of HDR within the same resolution`() {
        val dv = source(id = "dv", hdrType = HdrType.DOLBY_VISION, sizeBytes = 20_000_000_000L)
        val hdr10 = source(id = "hdr10", hdrType = HdrType.HDR10, sizeBytes = 15_000_000_000L)
        val sdr = source(id = "sdr", hdrType = HdrType.SDR, sizeBytes = 8_000_000_000L)

        val result = prioritize(
            listOf(dv, hdr10, sdr),
            supportedHdr = setOf(HdrType.SDR, HdrType.HDR10, HdrType.DOLBY_VISION),
            hdrPreference = HdrPreference.PREFER_SDR,
        )

        assertEquals(listOf("sdr", "hdr10", "dv"), result.map { it.id })
    }

    @Test
    fun `IGNORE HDR preference orders purely by size after resolution`() {
        val smallerDv = source(id = "smaller-dv", hdrType = HdrType.DOLBY_VISION, sizeBytes = 5_000_000_000L)
        val largerSdr = source(id = "larger-sdr", hdrType = HdrType.SDR, sizeBytes = 12_000_000_000L)

        val result = prioritize(
            listOf(smallerDv, largerSdr),
            supportedHdr = setOf(HdrType.SDR, HdrType.HDR10, HdrType.DOLBY_VISION),
            hdrPreference = HdrPreference.IGNORE,
        )

        assertEquals(listOf("larger-sdr", "smaller-dv"), result.map { it.id })
    }

    @Test
    fun `cached sources sort by size before seeders while uncached sort by seeders before size`() {
        val cachedSmallHighSeeds = source(
            id = "cached-small",
            isCached = true,
            seeders = 500,
            sizeBytes = 4_000_000_000L,
        )
        val cachedLargeLowSeeds = source(
            id = "cached-large",
            isCached = true,
            seeders = 10,
            sizeBytes = 20_000_000_000L,
        )
        val uncachedSmallHighSeeds = source(
            id = "uncached-small",
            isCached = false,
            seeders = 200,
            sizeBytes = 4_000_000_000L,
        )
        val uncachedLargeLowSeeds = source(
            id = "uncached-large",
            isCached = false,
            seeders = 5,
            sizeBytes = 20_000_000_000L,
        )

        val result = prioritize(
            listOf(cachedSmallHighSeeds, uncachedLargeLowSeeds, uncachedSmallHighSeeds, cachedLargeLowSeeds),
            supportedHdr = setOf(HdrType.SDR),
        )

        assertEquals(
            listOf("cached-large", "cached-small", "uncached-small", "uncached-large"),
            result.map { it.id },
        )
    }

    @Test
    fun `confirmed cached source outranks unconfirmed resolveUrl source`() {
        val unconfirmedResolve = source(
            id = "unconfirmed",
            isCached = false,
            resolveUrl = "https://addon.test/resolve/123",
            sizeBytes = 20_000_000_000L,
        )
        val confirmedCached = source(
            id = "confirmed",
            isCached = true,
            sizeBytes = 5_000_000_000L,
        )

        val result = prioritize(
            listOf(unconfirmedResolve, confirmedCached),
            supportedHdr = setOf(HdrType.SDR),
        )

        assertEquals(listOf("confirmed", "unconfirmed"), result.map { it.id })
    }

    @Test
    fun `resolution outranks seed count within the same availability tier`() {
        val seeded = source(id = "seeded", quality = Quality.HD_720, seeders = 100)
        val higherQuality = source(id = "higher-quality", quality = Quality.UHD_2160, seeders = 1)

        val result = prioritize(
            listOf(higherQuality, seeded),
            supportedHdr = setOf(HdrType.SDR),
        )

        assertEquals(listOf("higher-quality", "seeded"), result.map { it.id })
    }

    @Test
    fun `non-cached zero-seed torrent is demoted below seeded lower-quality source`() {
        val zeroSeed4K = source(
            id = "zero-seed-4k",
            quality = Quality.UHD_2160,
            seeders = 0,
            isCached = false,
        )
        val seeded720 = source(
            id = "seeded-720",
            quality = Quality.HD_720,
            seeders = 2,
            isCached = false,
        )

        val result = prioritize(
            listOf(zeroSeed4K, seeded720),
            supportedHdr = setOf(HdrType.SDR),
        )

        assertEquals(listOf("seeded-720", "zero-seed-4k"), result.map { it.id })
    }

    @Test
    fun `cached and direct sources do not depend on seeders`() {
        val cached = source(id = "cached", seeders = 0, isCached = true, quality = Quality.UHD_2160)
        val direct = source(id = "direct", seeders = 0, isCached = false, directUrl = "https://video.test/direct")
        val seeded = source(id = "seeded", seeders = 100, isCached = false)

        val result = prioritize(
            listOf(seeded, direct, cached),
            supportedHdr = setOf(HdrType.SDR),
        )

        assertEquals(listOf("cached", "direct", "seeded"), result.map { it.id })
    }

    @Test
    fun `unknown seeder count stays above non-cached zero-seed torrent`() {
        val unknown = source(id = "unknown", seeders = null, isCached = false)
        val zero = source(id = "zero", seeders = 0, isCached = false)
        val seeded = source(id = "seeded", seeders = 1, isCached = false)

        val result = prioritize(
            listOf(zero, unknown, seeded),
            supportedHdr = setOf(HdrType.SDR),
        )

        assertEquals(listOf("seeded", "unknown", "zero"), result.map { it.id })
    }

    @Test
    fun `demotes larger TrueHD Atmos release below playable DD+ source when TrueHD is unsupported`() {
        val trueHdAtmos = source(
            id = "truehd-atmos",
            quality = Quality.UHD_2160,
            hdrType = HdrType.DOLBY_VISION,
            sizeBytes = 60_000_000_000L,
            audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DOLBY_ATMOS),
        )
        val ddPlus = source(
            id = "ddp",
            quality = Quality.UHD_2160,
            hdrType = HdrType.HDR10,
            sizeBytes = 15_000_000_000L,
            audioCodecs = setOf(AudioCodec.DOLBY_DIGITAL_PLUS),
        )
        val deviceAudio = setOf(
            AudioCodec.DOLBY_DIGITAL,
            AudioCodec.DOLBY_DIGITAL_PLUS,
            AudioCodec.DOLBY_ATMOS,
            AudioCodec.AAC,
        )

        val result = prioritize(
            listOf(trueHdAtmos, ddPlus),
            supportedHdr = setOf(HdrType.SDR, HdrType.HDR10, HdrType.DOLBY_VISION),
            supportedAudioCodecs = deviceAudio,
        )

        assertEquals(listOf("ddp", "truehd-atmos"), result.map { it.id })
    }

    @Test
    fun `demotes DTS-HD MA when device only supports plain DTS or lacks DTS-HD`() {
        val dtsHd = source(
            id = "dts-hd",
            quality = Quality.UHD_2160,
            sizeBytes = 50_000_000_000L,
            audioCodecs = setOf(AudioCodec.DTS_HD, AudioCodec.DTS),
        )
        val ac3 = source(
            id = "ac3",
            quality = Quality.FHD_1080,
            sizeBytes = 8_000_000_000L,
            audioCodecs = setOf(AudioCodec.DOLBY_DIGITAL),
        )

        val result = prioritize(
            listOf(dtsHd, ac3),
            supportedHdr = setOf(HdrType.SDR),
            supportedAudioCodecs = setOf(AudioCodec.DTS, AudioCodec.DOLBY_DIGITAL, AudioCodec.AAC),
        )

        assertEquals(listOf("ac3", "dts-hd"), result.map { it.id })
    }

    @Test
    fun `keeps releases that advertise at least one supported codec alongside an unsupported one`() {
        val dualTrack = source(
            id = "truehd-plus-ac3",
            quality = Quality.UHD_2160,
            sizeBytes = 40_000_000_000L,
            audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DOLBY_DIGITAL),
        )
        val dtsHdDual = source(
            id = "dtshd-plus-ac3",
            quality = Quality.UHD_2160,
            sizeBytes = 35_000_000_000L,
            audioCodecs = setOf(AudioCodec.DTS_HD, AudioCodec.DTS, AudioCodec.DOLBY_DIGITAL),
        )
        val aac = source(
            id = "aac",
            quality = Quality.FHD_1080,
            sizeBytes = 5_000_000_000L,
            audioCodecs = setOf(AudioCodec.AAC),
        )

        val result = prioritize(
            listOf(aac, dtsHdDual, dualTrack),
            supportedHdr = setOf(HdrType.SDR),
            supportedAudioCodecs = setOf(AudioCodec.DOLBY_DIGITAL, AudioCodec.AAC),
        )

        assertEquals(listOf("truehd-plus-ac3", "dtshd-plus-ac3", "aac"), result.map { it.id })
    }

    @Test
    fun `does not demote releases with unknown audio codecs or when TrueHD is supported`() {
        val unknownAudio = source(
            id = "unknown",
            quality = Quality.UHD_2160,
            sizeBytes = 25_000_000_000L,
            audioCodecs = emptySet(),
        )
        val trueHdAtmos = source(
            id = "truehd-atmos",
            quality = Quality.UHD_2160,
            sizeBytes = 60_000_000_000L,
            audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DOLBY_ATMOS),
        )
        val aac = source(
            id = "aac",
            quality = Quality.FHD_1080,
            sizeBytes = 5_000_000_000L,
            audioCodecs = setOf(AudioCodec.AAC),
        )

        val withoutTrueHd = prioritize(
            listOf(aac, unknownAudio),
            supportedHdr = setOf(HdrType.SDR),
            supportedAudioCodecs = setOf(AudioCodec.AAC),
        )
        val withTrueHd = prioritize(
            listOf(aac, trueHdAtmos),
            supportedHdr = setOf(HdrType.SDR),
            supportedAudioCodecs = setOf(AudioCodec.AAC, AudioCodec.DOLBY_TRUEHD),
        )
        val emptyCapabilities = prioritize(
            listOf(aac, trueHdAtmos),
            supportedHdr = setOf(HdrType.SDR),
            supportedAudioCodecs = emptySet(),
        )

        assertEquals(listOf("unknown", "aac"), withoutTrueHd.map { it.id })
        assertEquals(listOf("truehd-atmos", "aac"), withTrueHd.map { it.id })
        assertEquals(listOf("truehd-atmos", "aac"), emptyCapabilities.map { it.id })
    }

    @Test
    fun `custom priority order puts quality ahead of language and cache when configured`() {
        val es1080 = source(
            id = "es-1080",
            title = "Movie.Castellano.1080p",
            quality = Quality.FHD_1080,
            isCached = true,
            languages = listOf("ES"),
            sizeBytes = 6_000_000_000L,
        )
        val en4k = source(
            id = "en-4k",
            title = "Movie.2160p",
            quality = Quality.UHD_2160,
            isCached = false,
            seeders = 50,
            languages = listOf("EN"),
            sizeBytes = 20_000_000_000L,
        )

        val result = prioritize(
            listOf(es1080, en4k),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = true,
            sortConfig = SourceSortConfig(
                priorityOrder = listOf(
                    SourcePriorityCriterion.QUALITY,
                    SourcePriorityCriterion.LANGUAGE,
                    SourcePriorityCriterion.CACHED,
                    SourcePriorityCriterion.HDR,
                    SourcePriorityCriterion.SIZE,
                    SourcePriorityCriterion.SEEDS,
                ),
            ),
        )

        assertEquals(listOf("en-4k", "es-1080"), result.map { it.id })
    }

    @Test
    fun `quality preference can prioritize 1080p or 720p over 4K`() {
        val uhd = source(id = "4k", quality = Quality.UHD_2160, sizeBytes = 30_000_000_000L)
        val fhd = source(id = "1080", quality = Quality.FHD_1080, sizeBytes = 8_000_000_000L)
        val hd = source(id = "720", quality = Quality.HD_720, sizeBytes = 3_000_000_000L)

        val prefer1080 = prioritize(
            listOf(uhd, fhd, hd),
            supportedHdr = setOf(HdrType.SDR),
            sortConfig = SourceSortConfig(qualityPreference = QualityPreference.PREFER_1080P),
        )
        val prefer720 = prioritize(
            listOf(uhd, fhd, hd),
            supportedHdr = setOf(HdrType.SDR),
            sortConfig = SourceSortConfig(qualityPreference = QualityPreference.PREFER_720P),
        )

        assertEquals(listOf("1080", "4k", "720"), prefer1080.map { it.id })
        assertEquals(listOf("720", "1080", "4k"), prefer720.map { it.id })
    }

    @Test
    fun `size preference smallest puts lightest known files first and zero-size last`() {
        val big = source(id = "big", quality = Quality.FHD_1080, sizeBytes = 12_000_000_000L)
        val small = source(id = "small", quality = Quality.FHD_1080, sizeBytes = 2_000_000_000L)
        val unknownSize = source(id = "unknown", quality = Quality.FHD_1080, sizeBytes = 0L)

        val result = prioritize(
            listOf(big, unknownSize, small),
            supportedHdr = setOf(HdrType.SDR),
            sortConfig = SourceSortConfig(sizePreference = SizePreference.SMALLEST),
        )

        assertEquals(listOf("small", "big", "unknown"), result.map { it.id })
    }

    @Test
    fun `language preference original-first puts VO ahead of Dual and Spanish dubs`() {
        val cast = source(id = "cast", title = "Pelicula.Castellano.1080p", languages = listOf("ES"))
        val dual = source(id = "dual", title = "Pelicula.Castellano.Dual.1080p", languages = listOf("ES", "EN"))
        val vo = source(id = "vo", title = "Movie.English.1080p", languages = listOf("EN"))

        val result = prioritize(
            listOf(cast, dual, vo),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = true,
            sortConfig = SourceSortConfig(languagePreference = SourceLanguagePreference.ORIGINAL_FIRST),
        )

        assertEquals(listOf("vo", "dual", "cast"), result.map { it.id })
    }

    @Test
    fun `SourceSortConfig normalizes duplicates and moves criteria safely`() {
        val messy = SourceSortConfig(
            priorityOrder = listOf(SourcePriorityCriterion.QUALITY, SourcePriorityCriterion.QUALITY),
        ).normalized()

        assertEquals(SourcePriorityCriterion.entries.size, messy.priorityOrder.size)
        assertEquals(SourcePriorityCriterion.QUALITY, messy.priorityOrder.first())

        val moved = SourceSortConfig.DEFAULT.move(SourcePriorityCriterion.QUALITY, -2)
        assertEquals(SourcePriorityCriterion.QUALITY, moved.priorityOrder.first())
    }

    @Test
    fun `english VO beats 4K russian dub and russian with ES subs on non-russian movie`() {
        val russian4k = source(
            id = "ru-4k",
            title = "Movie.2023.RUS.2160p.BDRemux",
            quality = Quality.UHD_2160,
            sizeBytes = 50_000_000_000L,
            languages = listOf("RU", "ES"),
        )
        val english1080 = source(
            id = "en-1080",
            title = "Movie.2023.1080p.WEB-DL",
            quality = Quality.FHD_1080,
            sizeBytes = 4_000_000_000L,
            languages = listOf("EN"),
        )

        val spanishPrefResult = prioritize(
            listOf(russian4k, english1080),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = true,
            originalLanguage = "en",
        )
        assertEquals(listOf("en-1080", "ru-4k"), spanishPrefResult.map { it.id })

        val originalPrefResult = prioritize(
            listOf(russian4k, english1080),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = false,
            originalLanguage = "en",
        )
        assertEquals(listOf("en-1080", "ru-4k"), originalPrefResult.map { it.id })
    }

    @Test
    fun `russian original film does not demote russian VO release`() {
        val russian4k = source(
            id = "ru-4k",
            title = "Stalker.1979.RUS.2160p",
            quality = Quality.UHD_2160,
            languages = listOf("RU"),
        )
        val english1080 = source(
            id = "en-1080",
            title = "Stalker.1979.ENG.1080p",
            quality = Quality.FHD_1080,
            languages = listOf("EN"),
        )

        val result = prioritize(
            listOf(english1080, russian4k),
            supportedHdr = setOf(HdrType.SDR),
            preferSpanish = false,
            originalLanguage = "ru",
        )
        assertEquals(listOf("ru-4k", "en-1080"), result.map { it.id })
    }

    private fun source(
        id: String,
        title: String = id,
        quality: Quality = Quality.FHD_1080,
        hdrType: HdrType = HdrType.SDR,
        sizeBytes: Long = 1_000_000_000L,
        videoCodec: VideoCodec? = null,
        audioCodecs: Set<AudioCodec> = emptySet(),
        softwareDecode: Boolean = false,
        seeders: Int? = 10,
        isCached: Boolean = true,
        languages: List<String> = emptyList(),
        directUrl: String? = null,
        resolveUrl: String? = null,
    ) = StreamSource(
        id = id,
        title = title,
        infoHash = id.padEnd(40, '0'),
        fileIdx = null,
        magnet = "magnet:?xt=urn:btih:$id",
        quality = quality,
        hdrType = hdrType,
        sizeBytes = sizeBytes,
        seeders = seeders,
        isCached = isCached,
        languages = languages,
        directUrl = directUrl,
        resolveUrl = resolveUrl,
        videoCodec = videoCodec,
        audioCodecs = audioCodecs,
        softwareDecode = softwareDecode,
    )
}
