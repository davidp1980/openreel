package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCodecTest {

    @Test
    fun `detects atmos together with its underlying codec`() {
        assertEquals(
            setOf(AudioCodec.DOLBY_ATMOS, AudioCodec.DOLBY_TRUEHD),
            AudioCodec.parse("Movie.2160p.TrueHD.7.1.Atmos"),
        )
    }

    @Test
    fun `dolby digital plus tags do not become dolby digital`() {
        listOf("EAC3", "E-AC-3", "DDP5.1", "DD+ 5.1", "Dolby Digital Plus").forEach { tag ->
            assertEquals(tag, setOf(AudioCodec.DOLBY_DIGITAL_PLUS), AudioCodec.parse(tag))
        }
        listOf("AC3", "DD5.1", "Dolby Digital 5.1").forEach { tag ->
            assertEquals(tag, setOf(AudioCodec.DOLBY_DIGITAL), AudioCodec.parse(tag))
        }
    }

    @Test
    fun `specific dts variants also match the dts family exclusion`() {
        assertEquals(setOf(AudioCodec.DTS_X, AudioCodec.DTS), AudioCodec.parse("DTS:X 7.1"))
        assertEquals(setOf(AudioCodec.DTS_HD, AudioCodec.DTS), AudioCodec.parse("DTS-HD.MA.7.1"))
        assertEquals(setOf(AudioCodec.DTS_EXPRESS, AudioCodec.DTS), AudioCodec.parse("DTS Express"))
        assertEquals(setOf(AudioCodec.DTS), AudioCodec.parse("DTS5.1"))
    }

    @Test
    fun `detects other advertised codecs and ignores unknown metadata`() {
        assertEquals(
            setOf(AudioCodec.AAC, AudioCodec.OPUS, AudioCodec.FLAC, AudioCodec.MP3, AudioCodec.PCM),
            AudioCodec.parse("AAC Opus FLAC MP3 LPCM"),
        )
        assertTrue(AudioCodec.parse("Movie 1080p HEVC").isEmpty())
    }

    @Test
    fun `maps audio MIME types to AudioCodec sets`() {
        assertEquals(setOf(AudioCodec.DOLBY_ATMOS, AudioCodec.DOLBY_DIGITAL_PLUS), AudioCodec.fromMimeType("audio/eac3-joc"))
        assertEquals(setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DOLBY_ATMOS), AudioCodec.fromMimeType("audio/true-hd"))
        assertEquals(setOf(AudioCodec.DOLBY_DIGITAL_PLUS), AudioCodec.fromMimeType("audio/eac3"))
        assertEquals(setOf(AudioCodec.DOLBY_DIGITAL), AudioCodec.fromMimeType("audio/ac3"))
        assertEquals(setOf(AudioCodec.DTS_X), AudioCodec.fromMimeType("audio/vnd.dts.uhd;profile=p2"))
        assertEquals(setOf(AudioCodec.DTS_X), AudioCodec.fromMimeType("audio/vnd.dts.uhd"))
        assertEquals(setOf(AudioCodec.DTS_HD), AudioCodec.fromMimeType("audio/vnd.dts.hd"))
        assertEquals(setOf(AudioCodec.DTS_EXPRESS), AudioCodec.fromMimeType("audio/vnd.dts.hd;profile=lbr"))
        assertEquals(setOf(AudioCodec.DTS), AudioCodec.fromMimeType("audio/vnd.dts"))
        assertEquals(setOf(AudioCodec.AAC), AudioCodec.fromMimeType("audio/mp4a-latm"))
        assertEquals(setOf(AudioCodec.OPUS), AudioCodec.fromMimeType("audio/opus"))
        assertEquals(setOf(AudioCodec.FLAC), AudioCodec.fromMimeType("audio/flac"))
        assertEquals(setOf(AudioCodec.MP3), AudioCodec.fromMimeType("audio/mpeg"))
        assertEquals(setOf(AudioCodec.PCM), AudioCodec.fromMimeType("audio/raw"))
        assertTrue(AudioCodec.fromMimeType("audio/unknown").isEmpty())
    }

    @Test
    fun `effectiveCodecs removes broad tags when specific underlying codecs are present`() {
        assertEquals(
            setOf(AudioCodec.DOLBY_TRUEHD),
            AudioCodec.effectiveCodecs(setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DOLBY_ATMOS)),
        )
        assertEquals(
            setOf(AudioCodec.DOLBY_DIGITAL_PLUS),
            AudioCodec.effectiveCodecs(setOf(AudioCodec.DOLBY_DIGITAL_PLUS, AudioCodec.DOLBY_ATMOS)),
        )
        assertEquals(
            setOf(AudioCodec.DOLBY_ATMOS),
            AudioCodec.effectiveCodecs(setOf(AudioCodec.DOLBY_ATMOS)),
        )
        assertEquals(
            setOf(AudioCodec.DTS_HD),
            AudioCodec.effectiveCodecs(setOf(AudioCodec.DTS_HD, AudioCodec.DTS)),
        )
        assertEquals(
            setOf(AudioCodec.DTS_HD, AudioCodec.DOLBY_DIGITAL),
            AudioCodec.effectiveCodecs(setOf(AudioCodec.DTS_HD, AudioCodec.DTS, AudioCodec.DOLBY_DIGITAL)),
        )
        assertTrue(AudioCodec.effectiveCodecs(emptySet()).isEmpty())
    }
}
