package com.shieldstream.tv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PreferredAudioLanguagesTest {

    @Test
    fun `spanishFirst orders Spanish then original language then English`() {
        val preferred = preferredAudioLanguages(spanishFirst = true, originalLanguage = "ko")
        assertEquals(listOf("es-ES", "es", "spa", "ko", "kor", "en", "eng"), preferred)
    }

    @Test
    fun `originalFirst puts original language before English and Spanish`() {
        val preferred = preferredAudioLanguages(spanishFirst = false, originalLanguage = "ja")
        assertEquals(listOf("ja", "jpn", "en", "eng", "es-ES", "es", "spa"), preferred)
    }

    @Test
    fun `english original does not duplicate English when spanishFirst is false`() {
        val preferred = preferredAudioLanguages(spanishFirst = false, originalLanguage = "en")
        assertEquals(listOf("en", "eng", "es-ES", "es", "spa"), preferred)
    }

    @Test
    fun `null original language still prioritizes English ahead of track 1 foreign dubs`() {
        val preferred = preferredAudioLanguages(spanishFirst = false, originalLanguage = null)
        assertEquals(listOf("en", "eng", "es-ES", "es", "spa"), preferred)
    }
}
