package com.shieldstream.tv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechDetectorTest {
    @Test
    fun `segments merges short gaps and drops short noise bursts`() {
        val flags = BooleanArray(120) { false }
        // Short noise: 2 frames = 40 ms (ignored)
        for (i in 0 until 2) flags[i] = true
        // Dialogue burst A: 20 frames = 400 ms
        for (i in 10 until 30) flags[i] = true
        // 200 ms gap (10 frames) -> should merge
        for (i in 40 until 65) flags[i] = true
        // Separate burst after 600 ms gap
        for (i in 95 until 115) flags[i] = true

        val segments = SpeechDetector.segments(startMs = 1_000L, frameMs = 20, speech = flags)

        assertEquals(
            listOf(
                SubInterval(1_200L, 2_300L),
                SubInterval(2_900L, 3_300L),
            ),
            segments,
        )
    }

    @Test
    fun `VoiceActivityCollector resamples 48kHz 5_1 center channel to 16kHz frames`() {
        val seen = mutableListOf<ShortArray>()
        val collector = VoiceActivityCollector { frame ->
            seen += frame.copyOf()
            frame.any { it.toInt() == 1234 }
        }
        val channels = 6
        val sampleRate = 48_000
        val inputFrames = 960 // 20 ms at 48 kHz -> 320 samples at 16 kHz = 1 VAD frame
        val samples = ShortArray(inputFrames * channels)
        for (i in 0 until inputFrames) {
            samples[i * channels + 2] = 1234 // center channel
        }

        collector.add(samples, channels, sampleRate, timeMs = 5_000L)

        assertEquals(5_000L, collector.startMs)
        assertEquals(1, seen.size)
        assertEquals(VoiceActivityCollector.FRAME_SAMPLES, seen.first().size)
        assertTrue(collector.flags().single())
    }

    @Test
    fun `alignAudio finds shifted dialogue offset when halves agree`() {
        val baseSpeech = listOf(
            SubInterval(5_000, 8_000),
            SubInterval(12_000, 16_000),
            SubInterval(22_000, 26_000),
            SubInterval(35_000, 41_000),
            SubInterval(48_000, 52_000),
            SubInterval(62_000, 68_000),
            SubInterval(80_000, 85_000),
            SubInterval(92_000, 99_000),
            SubInterval(108_000, 114_000),
            SubInterval(120_000, 128_000),
            SubInterval(134_000, 141_000),
        )
        val shiftMs = 3_000L
        val external = baseSpeech.map { SubInterval(it.startMs - shiftMs, it.endMs - shiftMs) }

        val result = SubtitleSync.alignAudio(baseSpeech, SubInterval(0, 150_000), external)

        assertNotNull(result)
        assertEquals(shiftMs, result!!.timing.offsetMs)
    }
}
