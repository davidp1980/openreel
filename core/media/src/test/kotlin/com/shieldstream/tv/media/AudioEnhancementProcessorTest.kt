package com.shieldstream.tv.media

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import com.shieldstream.tv.model.AudioEnhancementMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class AudioEnhancementProcessorTest {

    @Test
    fun `OFF mode passes stereo 16-bit PCM through unchanged`() {
        val processor = AudioEnhancementProcessor(AudioEnhancementMode.OFF)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val input = pcm16Buffer(shortArrayOf(1200, -3400, 8000, -15000))
        processor.queueInput(input)
        val output = readPcm16(processor.getOutput())

        assertEquals(listOf<Short>(1200, -3400, 8000, -15000), output.toList())
    }

    @Test
    fun `OFF mode bypasses multichannel PCM configuration`() {
        val processor = AudioEnhancementProcessor(AudioEnhancementMode.OFF)
        val configured = processor.configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, configured)
        assertFalse(processor.isActive)
    }

    @Test
    fun `5_1 and 7_1 downmix emphasize center channel dialogue`() {
        fun centerVsFrontRms(channels: Int): Pair<Double, Double> {
            val frames = 1024
            val samples = ShortArray(frames * channels)
            // Frame block 1: center-only dialogue signal vs front-only signal on separate fresh processors.
            val centerProcessor = AudioEnhancementProcessor(AudioEnhancementMode.DIALOGUE)
            val centerFormat = centerProcessor.configure(AudioProcessor.AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
            assertEquals(2, centerFormat.channelCount)
            centerProcessor.flush()

            val centerInput = ShortArray(frames * channels)
            for (f in 0 until frames) {
                centerInput[f * channels + 2] = sine1kHz(f, 1500) // FC
            }
            centerProcessor.queueInput(pcm16Buffer(centerInput))
            val centerRms = rms(readPcm16(centerProcessor.getOutput()))

            val frontProcessor = AudioEnhancementProcessor(AudioEnhancementMode.DIALOGUE)
            frontProcessor.configure(AudioProcessor.AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
            frontProcessor.flush()

            for (f in 0 until frames) {
                samples[f * channels + 0] = sine1kHz(f, 1500) // FL
            }
            frontProcessor.queueInput(pcm16Buffer(samples))
            val frontRms = rms(readPcm16(frontProcessor.getOutput()))
            return centerRms to frontRms
        }

        val (center51, front51) = centerVsFrontRms(6)
        assertTrue("Expected 5.1 center RMS ($center51) > front-left RMS ($front51)", center51 > front51)

        val (center71, front71) = centerVsFrontRms(8)
        assertTrue("Expected 7.1 center RMS ($center71) > front-left RMS ($front71)", center71 > front71)
    }

    @Test
    fun `NIGHT mode boosts quiet stereo signals more than DIALOGUE mode`() {
        val frames = 1024
        val quiet = ShortArray(frames * 2) { i -> sine1kHz(i / 2, 300) }

        val dialogue = AudioEnhancementProcessor(AudioEnhancementMode.DIALOGUE).apply {
            configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
            flush()
            queueInput(pcm16Buffer(quiet))
        }
        val night = AudioEnhancementProcessor(AudioEnhancementMode.NIGHT).apply {
            configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
            flush()
            queueInput(pcm16Buffer(quiet))
        }

        val inputRms = rms(quiet)
        val dialogueRms = rms(readPcm16(dialogue.getOutput()))
        val nightRms = rms(readPcm16(night.getOutput()))

        assertTrue("Expected dialogue RMS ($dialogueRms) > input RMS ($inputRms)", dialogueRms > inputRms)
        assertTrue("Expected night RMS ($nightRms) > dialogue RMS ($dialogueRms)", nightRms > dialogueRms)
    }

    @Test
    fun `soft limiter prevents clipping overflow on loud peaks in NIGHT mode`() {
        val processor = AudioEnhancementProcessor(AudioEnhancementMode.NIGHT)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val loud = ShortArray(2048 * 2) { i ->
            if ((i / 2) % 2 == 0) 32_000 else -32_000
        }
        processor.queueInput(pcm16Buffer(loud))
        val out = readPcm16(processor.getOutput())

        assertTrue(out.isNotEmpty())
        assertTrue(out.all { abs(it.toInt()) <= 32_200 })
    }

    @Test
    fun `PCM_FLOAT input converts to 16-bit PCM output and flush resets state`() {
        val processor = AudioEnhancementProcessor(AudioEnhancementMode.DIALOGUE)
        val format = processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_16BIT, format.encoding)
        processor.flush()

        val floats = ByteBuffer.allocateDirect(4 * 2 * 4).order(ByteOrder.nativeOrder())
        repeat(4) {
            floats.putFloat(0.1f)
            floats.putFloat(-0.1f)
        }
        floats.flip()

        processor.queueInput(floats)
        val firstRun = readPcm16(processor.getOutput())
        assertEquals(8, firstRun.size)

        processor.flush()
        floats.rewind()
        processor.queueInput(floats)
        val afterFlush = readPcm16(processor.getOutput())
        assertEquals(firstRun.toList(), afterFlush.toList())
    }

    @Test
    fun `SmartPassthroughAudioSink forces local PCM when active and decoder exists`() {
        var preferPcm = true
        var decoderExists = true
        val delegate = fakeAudioSink(supportsFormat = true, formatSupport = AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY)
        val sink = SmartPassthroughAudioSink(
            delegate = delegate,
            forcePcm = { false },
            preferPcm = { preferPcm },
            hasLocalDecoder = { decoderExists },
        )

        val eac3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3).build()
        val raw = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).build()

        // Prefer PCM + decoder exists -> bypass passthrough so MediaCodec decodes to PCM.
        assertFalse(sink.supportsFormat(eac3))
        assertEquals(AudioSink.SINK_FORMAT_UNSUPPORTED, sink.getFormatSupport(eac3))

        // Raw PCM always delegates.
        assertTrue(sink.supportsFormat(raw))
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(raw))

        // Passthrough-only track (no local decoder) keeps passthrough.
        decoderExists = false
        assertTrue(sink.supportsFormat(eac3))
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(eac3))

        // OFF mode keeps passthrough.
        decoderExists = true
        preferPcm = false
        assertTrue(sink.supportsFormat(eac3))
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(eac3))
    }

    private fun pcm16Buffer(samples: ShortArray): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder()).apply {
            samples.forEach(::putShort)
            flip()
        }

    private fun readPcm16(buffer: ByteBuffer): ShortArray {
        val count = buffer.remaining() / 2
        return ShortArray(count) { buffer.short }
    }

    private fun sine1kHz(frame: Int, amplitude: Int): Short =
        (sin(2.0 * PI * 1_000.0 * frame / 48_000.0) * amplitude).toInt().toShort()

    private fun rms(samples: ShortArray): Double {
        var sum = 0.0
        for (s in samples) {
            val v = s.toDouble()
            sum += v * v
        }
        return sqrt(sum / samples.size.coerceAtLeast(1))
    }

    private fun fakeAudioSink(supportsFormat: Boolean, formatSupport: Int): AudioSink =
        Proxy.newProxyInstance(
            AudioSink::class.java.classLoader,
            arrayOf(AudioSink::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "supportsFormat" -> supportsFormat
                "getFormatSupport" -> formatSupport
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    else -> null
                }
            }
        } as AudioSink
}
