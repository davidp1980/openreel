package com.shieldstream.tv.media

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.PlaybackAudioInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioFormatInspectorTest {
    @Test
    fun `maps supported audio mime types and channel counts`() {
        val cases = listOf(
            Triple(MimeTypes.AUDIO_E_AC3_JOC, 6, PlaybackAudioInfo(AudioCodec.DOLBY_DIGITAL_PLUS, isAtmos = true, channelCount = 6)),
            Triple(MimeTypes.AUDIO_TRUEHD, 8, PlaybackAudioInfo(AudioCodec.DOLBY_TRUEHD, isAtmos = false, channelCount = 8)),
            Triple(MimeTypes.AUDIO_E_AC3, 6, PlaybackAudioInfo(AudioCodec.DOLBY_DIGITAL_PLUS, isAtmos = false, channelCount = 6)),
            Triple(MimeTypes.AUDIO_AC3, 6, PlaybackAudioInfo(AudioCodec.DOLBY_DIGITAL, isAtmos = false, channelCount = 6)),
            Triple(MimeTypes.AUDIO_DTS_X, 8, PlaybackAudioInfo(AudioCodec.DTS_X, isAtmos = false, channelCount = 8)),
            Triple(MimeTypes.AUDIO_DTS_HD, 6, PlaybackAudioInfo(AudioCodec.DTS_HD, isAtmos = false, channelCount = 6)),
            Triple(MimeTypes.AUDIO_DTS_EXPRESS, 6, PlaybackAudioInfo(AudioCodec.DTS_EXPRESS, isAtmos = false, channelCount = 6)),
            Triple(MimeTypes.AUDIO_DTS, 6, PlaybackAudioInfo(AudioCodec.DTS, isAtmos = false, channelCount = 6)),
            Triple(MimeTypes.AUDIO_AAC, 2, PlaybackAudioInfo(AudioCodec.AAC, isAtmos = false, channelCount = 2)),
            Triple(MimeTypes.AUDIO_OPUS, 2, PlaybackAudioInfo(AudioCodec.OPUS, isAtmos = false, channelCount = 2)),
            Triple(MimeTypes.AUDIO_FLAC, 6, PlaybackAudioInfo(AudioCodec.FLAC, isAtmos = false, channelCount = 6)),
            Triple(MimeTypes.AUDIO_MPEG, 2, PlaybackAudioInfo(AudioCodec.MP3, isAtmos = false, channelCount = 2)),
            Triple(MimeTypes.AUDIO_RAW, 1, PlaybackAudioInfo(AudioCodec.PCM, isAtmos = false, channelCount = 1)),
        )

        cases.forEach { (mimeType, channels, expected) ->
            val info = AudioFormatInspector.inspect(
                Format.Builder()
                    .setSampleMimeType(mimeType)
                    .setChannelCount(channels)
                    .build(),
            )
            assertEquals("Mismatch for $mimeType", expected, info)
        }
    }

    @Test
    fun `returns channels without codec for unknown mime type when channel count is positive`() {
        val info = AudioFormatInspector.inspect(
            Format.Builder()
                .setSampleMimeType("audio/unknown")
                .setChannelCount(2)
                .build(),
        )

        assertEquals(PlaybackAudioInfo(codec = null, isAtmos = false, channelCount = 2), info)
    }

    @Test
    fun `returns null when both mime type and channel count are missing or non-positive`() {
        assertNull(AudioFormatInspector.inspect(Format.Builder().build()))
        assertNull(
            AudioFormatInspector.inspect(
                Format.Builder()
                    .setSampleMimeType("audio/unknown")
                    .setChannelCount(0)
                    .build(),
            ),
        )
        assertNull(
            AudioFormatInspector.inspect(
                Format.Builder()
                    .setSampleMimeType("audio/unknown")
                    .setChannelCount(Format.NO_VALUE)
                    .build(),
            ),
        )
    }
}
