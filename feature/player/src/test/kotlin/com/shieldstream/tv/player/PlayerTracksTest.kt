package com.shieldstream.tv.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.Texts
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTracksTest {

    @Test
    fun `audioOptions includes unsupported tracks labeled and disabled alongside supported ones`() {
        val trueHd = Format.Builder()
            .setId("a-truehd")
            .setLanguage("es")
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setChannelCount(8)
            .build()
        val ac3 = Format.Builder()
            .setId("a-ac3")
            .setLanguage("en")
            .setSampleMimeType(MimeTypes.AUDIO_AC3)
            .setChannelCount(6)
            .build()
        val tracks = Tracks(
            listOf(
                Tracks.Group(TrackGroup("truehd", trueHd), false, intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE), booleanArrayOf(false)),
                Tracks.Group(TrackGroup("ac3", ac3), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)),
            ),
        )

        val options = audioOptions(tracks, mockk<Player>(relaxed = true), TestTexts) {}

        assertEquals(2, options.size)
        assertFalse(options[0].enabled)
        assertFalse(options[0].selected)
        assertTrue(options[0].detail.contains("Dolby TrueHD 7.1"))
        assertTrue(options[0].detail.contains("unsupported"))

        assertTrue(options[1].enabled)
        assertTrue(options[1].selected)
        assertFalse(options[1].detail.contains("unsupported"))
    }

    @Test
    fun `audioOptions returns empty list when media has no audio track groups`() {
        val options = audioOptions(Tracks.EMPTY, mockk<Player>(relaxed = true), TestTexts) {}
        assertTrue(options.isEmpty())
    }

    @Test
    fun `initialAudioFocusIndex prefers selected enabled track and skips unsupported tracks`() {
        val unsupported = TrackOption("a0", "TrueHD", "unsupported", selected = false, enabled = false) {}
        val firstSupported = TrackOption("a1", "DD+", "", selected = false, enabled = true) {}
        val selectedSupported = TrackOption("a2", "AAC", "", selected = true, enabled = true) {}

        assertEquals(2, initialAudioFocusIndex(listOf(unsupported, firstSupported, selectedSupported)))
        assertEquals(1, initialAudioFocusIndex(listOf(unsupported, firstSupported)))
        assertEquals(-1, initialAudioFocusIndex(listOf(unsupported)))
        assertEquals(-1, initialAudioFocusIndex(emptyList()))
    }

    private object TestTexts : Texts {
        override fun get(id: Int, vararg formatArgs: Any): String = when (id) {
            StringsR.string.player_audio_unsupported -> "unsupported"
            StringsR.string.player_stereo -> "stereo"
            StringsR.string.player_track_number -> "Track ${formatArgs[0]}"
            else -> "text $id"
        }

        override fun quantity(id: Int, count: Int, vararg formatArgs: Any): String = "text $id"
    }
}
