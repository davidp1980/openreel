package com.shieldstream.tv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechDetectorTest {
    @Test
    fun `segments merges short gaps and drops short noise bursts`() {
        val flags = BooleanArray(140) { false }
        // Isolated short noise: 2 frames = 40 ms (dropped because gap to next burst is > 300 ms)
        for (i in 0 until 2) flags[i] = true
        // Dialogue burst A: 20 frames = 400 ms (starts at 1,500 ms -> 460 ms gap after noise)
        for (i in 25 until 45) flags[i] = true
        // 200 ms gap (10 frames) -> should merge
        for (i in 55 until 80) flags[i] = true
        // Separate burst after 600 ms gap
        for (i in 110 until 130) flags[i] = true

        val segments = SpeechDetector.segments(startMs = 1_000L, frameMs = 20, speech = flags)

        assertEquals(
            listOf(
                SubInterval(1_500L, 2_600L),
                SubInterval(3_200L, 3_600L),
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
            // First half (0..75 s): 12 speech intervals
            SubInterval(4_000, 6_000),
            SubInterval(8_500, 10_500),
            SubInterval(13_000, 15_000),
            SubInterval(19_000, 21_500),
            SubInterval(24_000, 26_000),
            SubInterval(30_000, 32_500),
            SubInterval(36_000, 38_000),
            SubInterval(42_500, 45_000),
            SubInterval(49_000, 51_000),
            SubInterval(55_000, 57_500),
            SubInterval(62_000, 64_000),
            SubInterval(68_500, 71_000),
            // Second half (75..150 s): 12 speech intervals
            SubInterval(78_000, 80_000),
            SubInterval(83_500, 85_500),
            SubInterval(89_000, 91_500),
            SubInterval(94_500, 96_500),
            SubInterval(100_000, 102_500),
            SubInterval(106_000, 108_000),
            SubInterval(112_500, 114_500),
            SubInterval(119_000, 121_500),
            SubInterval(125_000, 127_000),
            SubInterval(131_000, 133_500),
            SubInterval(138_000, 140_000),
            SubInterval(144_000, 146_500),
        )
        val shiftMs = 3_000L
        val external = baseSpeech.map { SubInterval(it.startMs - shiftMs, it.endMs - shiftMs) }

        val result = SubtitleSync.alignAudio(baseSpeech, SubInterval(0, 150_000), external)

        assertNotNull(result)
        assertEquals(shiftMs, result!!.timing.offsetMs)
    }
}
