package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackAudioInfoTest {
    @Test
    fun `channelsLabel formats standard and custom channel counts`() {
        assertEquals("1.0", PlaybackAudioInfo(AudioCodec.PCM, channelCount = 1).channelsLabel)
        assertEquals("2.0", PlaybackAudioInfo(AudioCodec.AAC, channelCount = 2).channelsLabel)
        assertEquals("5.1", PlaybackAudioInfo(AudioCodec.DOLBY_DIGITAL, channelCount = 6).channelsLabel)
        assertEquals("7.1", PlaybackAudioInfo(AudioCodec.DOLBY_TRUEHD, channelCount = 8).channelsLabel)
        assertEquals("4ch", PlaybackAudioInfo(AudioCodec.OPUS, channelCount = 4).channelsLabel)
        assertNull(PlaybackAudioInfo(AudioCodec.AAC, channelCount = 0).channelsLabel)
        assertNull(PlaybackAudioInfo(AudioCodec.AAC, channelCount = -1).channelsLabel)
        assertNull(PlaybackAudioInfo(AudioCodec.AAC, channelCount = null).channelsLabel)
    }
}
