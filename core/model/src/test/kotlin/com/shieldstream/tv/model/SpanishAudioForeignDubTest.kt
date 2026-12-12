package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpanishAudioForeignDubTest {

    @Test
    fun `russian release with spanish subtitle flag is treated as foreign dub only`() {
        val source = source(
            title = "Тайна (2023) BDRip 1080p | RuTracker",
            languages = listOf("RU", "ES"),
        )

        assertTrue(SpanishAudio.isForeignDubOnly(source, originalLanguage = "en"))
        assertEquals(-2, SpanishAudio.score(source, originalLanguage = "en"))
    }

    @Test
    fun `russian multi-track with english audio is not treated as Spanish audio despite ES sub flag`() {
        val source = source(
            title = "Movie.2023.RUS.ENG.BDRemux.1080p",
            languages = listOf("RU", "EN", "ES"),
        )

        assertFalse(SpanishAudio.isForeignDubOnly(source, originalLanguage = "en"))
        assertEquals(0, SpanishAudio.score(source, originalLanguage = "en"))
    }

    @Test
    fun `original russian movie is never penalized as a foreign dub`() {
        val source = source(
            title = "Idi.i.Smotri.1985.1080p.RUS",
            languages = listOf("RU"),
        )

        assertFalse(SpanishAudio.isForeignDubOnly(source, originalLanguage = "ru"))
        assertEquals(0, SpanishAudio.score(source, originalLanguage = "ru"))
    }

    @Test
    fun `explicit castellano audio with russian subtitles keeps full dual score`() {
        val source = source(
            title = "Pelicula.2023.Castellano.Dual.1080p",
            languages = listOf("ES", "EN", "RU"),
        )

        assertFalse(SpanishAudio.isForeignDubOnly(source, originalLanguage = "en"))
        assertEquals(4, SpanishAudio.score(source, originalLanguage = "en"))
    }

    @Test
    fun `non-origin dub flag is flagged only when it does not match original language`() {
        val frenchDubForAmericanMovie = source(
            title = "Movie.2023.FRENCH.1080p",
            languages = listOf("FR"),
        )

        assertTrue(SpanishAudio.isForeignDubOnly(frenchDubForAmericanMovie, originalLanguage = "en"))
        assertEquals(-2, SpanishAudio.score(frenchDubForAmericanMovie, originalLanguage = "en"))
        assertFalse(SpanishAudio.isForeignDubOnly(frenchDubForAmericanMovie, originalLanguage = "fr"))
    }

    private fun source(
        title: String,
        languages: List<String>,
        fileName: String? = null,
    ) = StreamSource(
        id = "id",
        title = title,
        infoHash = "0".repeat(40),
        fileIdx = null,
        magnet = "",
        quality = Quality.FHD_1080,
        hdrType = HdrType.SDR,
        sizeBytes = 1_000_000_000L,
        seeders = 10,
        isCached = true,
        fileName = fileName,
        languages = languages,
    )
}
