package com.shieldstream.tv.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.konovalov.vad.webrtc.VadWebRTC
import com.konovalov.vad.webrtc.config.FrameSize
import com.konovalov.vad.webrtc.config.Mode
import com.konovalov.vad.webrtc.config.SampleRate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Extracts speech activity intervals from the video's audio track as a fallback reference
 * for synchronizing external subtitles when no embedded text track is available.
 */
internal interface SpeechReferenceReader {
    suspend fun read(sourceUrl: String, positionMs: Long, audioLanguage: String? = null): EmbeddedReference?
}

@OptIn(UnstableApi::class)
internal class PlayerSpeechReader(
    private val context: Context,
    private val dataSourceFactory: DataSource.Factory,
) : SpeechReferenceReader {

    override suspend fun read(sourceUrl: String, positionMs: Long, audioLanguage: String?): EmbeddedReference? =
        withContext(Dispatchers.Main) {
            val startedAt = System.currentTimeMillis()
            val endMs = positionMs + WINDOW_MS
            val vad = runCatching {
                VadWebRTC(
                    sampleRate = SampleRate.SAMPLE_RATE_16K,
                    frameSize = FrameSize.FRAME_SIZE_320,
                    mode = VAD_MODE,
                )
            }.onFailure { Log.i(TAG, "SPEECH_NO_VAD ${it.message}") }.getOrNull() ?: return@withContext null

            val collector = VoiceActivityCollector({ vad.isSpeech(it) })
            val sink = SpeechCaptureSink(collector, endMs)
            val renderers = object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioOutputPlaybackParameters: Boolean,
                ): AudioSink = sink
            }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

            val loadControl = DefaultLoadControl.Builder()
                .setTargetBufferBytes(BUFFER_BYTES)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, 500, 500)
                .build()

            val player = ExoPlayer.Builder(context, renderers)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .setLoadControl(loadControl)
                .build()

            var failed: String? = null
            try {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .setPreferredAudioLanguage(audioLanguage)
                    .build()
                player.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        failed = error.errorCodeName
                    }
                })
                player.setMediaItem(MediaItem.fromUri(sourceUrl), positionMs)
                player.volume = 0f
                player.prepare()
                player.play()
                val finished = withTimeoutOrNull(TIMEOUT_MS) {
                    while (!sink.done && failed == null && player.playbackState != Player.STATE_ENDED) {
                        delay(POLL_MS)
                    }
                    true
                } ?: false
                if (!finished) Log.i(TAG, "SPEECH_TIMEOUT endMs=$endMs")
            } finally {
                player.release()
                runCatching { vad.close() }
            }

            if (failed != null || collector.startMs < 0) {
                Log.i(TAG, "SPEECH_EMPTY failed=$failed startMs=${collector.startMs}")
                return@withContext null
            }
            val segments = SpeechDetector.segments(
                startMs = collector.startMs,
                frameMs = VoiceActivityCollector.FRAME_MS,
                speech = collector.flags(),
            )
            if (segments.size < SubtitleSync.MIN_REFERENCE_CUES) {
                Log.i(TAG, "SPEECH_TOO_FEW segments=${segments.size}")
                return@withContext null
            }
            EmbeddedReference(
                sourceUrl = sourceUrl,
                track = "audio:${audioLanguage.orEmpty()}",
                sampledWindow = SubInterval(collector.startMs, collector.endMs),
                intervals = segments,
                elapsedMs = System.currentTimeMillis() - startedAt,
                bytesRead = 0L,
                seeks = 0,
            )
        }

    private companion object {
        const val TAG = "SubSync"
        const val WINDOW_MS = 300_000L
        const val TIMEOUT_MS = 25_000L
        const val POLL_MS = 100L
        const val MIN_BUFFER_MS = 15_000
        const val MAX_BUFFER_MS = 60_000
        const val BUFFER_BYTES = 160 * 1024 * 1024
        val VAD_MODE = Mode.VERY_AGGRESSIVE
    }
}

@OptIn(UnstableApi::class)
private class SpeechCaptureSink(
    private val collector: VoiceActivityCollector,
    private val endMs: Long,
) : AudioSink {
    private var listener: AudioSink.Listener? = null
    private var format: Format? = null
    private var params: PlaybackParameters = PlaybackParameters.DEFAULT
    private var attributes: AudioAttributes? = null
    private var positionUs: Long = AudioSink.CURRENT_POSITION_NOT_SET
    private var ended = false

    @Volatile
    var done = false
        private set

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun supportsFormat(format: Format): Boolean =
        format.sampleMimeType == MimeTypes.AUDIO_RAW && format.pcmEncoding == C.ENCODING_PCM_16BIT

    override fun getFormatSupport(format: Format): Int =
        if (supportsFormat(format)) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = positionUs

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        format = inputFormat
        positionUs = AudioSink.CURRENT_POSITION_NOT_SET
    }

    override fun play() = Unit

    override fun handleDiscontinuity() {
        positionUs = AudioSink.CURRENT_POSITION_NOT_SET
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val f = format ?: return true
        val timeMs = presentationTimeUs / 1_000L
        positionUs = presentationTimeUs
        if (timeMs >= endMs) {
            done = true
            buffer.position(buffer.limit())
            return true
        }
        val remaining = buffer.remaining()
        val sampleCount = remaining / 2
        if (sampleCount > 0) {
            val samples = ShortArray(sampleCount)
            val slice = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)
            slice.asShortBuffer().get(samples)
            collector.add(samples, f.channelCount, f.sampleRate, timeMs)
        }
        buffer.position(buffer.limit())
        return true
    }

    override fun playToEndOfStream() {
        ended = true
    }

    override fun isEnded(): Boolean = ended

    override fun hasPendingData(): Boolean = false

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        params = playbackParameters
    }

    override fun getPlaybackParameters(): PlaybackParameters = params

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) = Unit

    override fun getSkipSilenceEnabled(): Boolean = false

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        attributes = audioAttributes
    }

    override fun getAudioAttributes(): AudioAttributes? = attributes

    override fun setAudioSessionId(audioSessionId: Int) = Unit

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = Unit

    override fun getAudioTrackBufferSizeUs(): Long = 0L

    override fun enableTunnelingV21() = Unit

    override fun disableTunneling() = Unit

    override fun setVolume(volume: Float) = Unit

    override fun pause() = Unit

    override fun flush() {
        positionUs = AudioSink.CURRENT_POSITION_NOT_SET
        ended = false
    }

    override fun reset() = flush()
}

/**
 * Classifies 20 ms speech frames at 16 kHz. Uses the center channel on 5.1+ tracks
 * (where dialogue lives) or averages stereo channels otherwise.
 */
internal class VoiceActivityCollector(
    private val classify: (ShortArray) -> Boolean,
) {
    private val flags = ArrayList<Boolean>()
    private val frame = ShortArray(FRAME_SAMPLES)
    private var filled = 0
    private var phase = 0L
    private var sum = 0.0
    private var count = 0
    var startMs: Long = -1L
        private set
    val endMs: Long get() = startMs + flags.size.toLong() * FRAME_MS

    fun add(samples: ShortArray, channels: Int, sampleRate: Int, timeMs: Long) {
        if (channels <= 0 || sampleRate <= 0) return
        if (startMs < 0L) startMs = timeMs
        val center = if (channels >= 6) 2 else -1
        var i = 0
        while (i + channels <= samples.size) {
            val value = if (center >= 0) {
                samples[i + center].toDouble()
            } else {
                (samples[i].toDouble() + samples[i + minOf(1, channels - 1)]) / 2.0
            }
            sum += value
            count++
            phase += TARGET_RATE
            if (phase >= sampleRate) {
                phase -= sampleRate
                push((sum / count).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                sum = 0.0
                count = 0
            }
            i += channels
        }
    }

    private fun push(sample: Short) {
        frame[filled++] = sample
        if (filled == FRAME_SAMPLES) {
            flags += classify(frame)
            filled = 0
        }
    }

    fun flags(): BooleanArray = flags.toBooleanArray()

    companion object {
        const val TARGET_RATE = 16_000
        const val FRAME_MS = 20
        const val FRAME_SAMPLES = TARGET_RATE * FRAME_MS / 1_000
    }
}

/** Converts 20 ms speech flags into merged dialogue intervals, filtering short pauses and noise bursts. */
internal object SpeechDetector {
    private const val MAX_GAP_MS = 300L
    private const val MIN_SEGMENT_MS = 300L
    private const val MAX_SEGMENT_MS = 8_000L

    fun segments(startMs: Long, frameMs: Int, speech: BooleanArray): List<SubInterval> {
        val raw = ArrayList<SubInterval>()
        var runStart = -1
        for (i in speech.indices) {
            if (speech[i] && runStart < 0) runStart = i
            if ((!speech[i] || i == speech.lastIndex) && runStart >= 0) {
                val end = if (speech[i]) i + 1 else i
                raw += SubInterval(startMs + runStart.toLong() * frameMs, startMs + end.toLong() * frameMs)
                runStart = -1
            }
        }
        val merged = ArrayList<SubInterval>()
        for (interval in raw) {
            val last = merged.lastOrNull()
            if (last != null && interval.startMs - last.endMs <= MAX_GAP_MS && interval.endMs - last.startMs <= MAX_SEGMENT_MS) {
                merged[merged.lastIndex] = SubInterval(last.startMs, interval.endMs)
            } else {
                merged += interval
            }
        }
        return merged.filter { it.endMs - it.startMs >= MIN_SEGMENT_MS }
    }
}
