package com.shieldstream.tv.minigames.orangewar

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

internal class OrangeWarAudio : OrangeWarSfx {
    private enum class Wave { SQUARE, TRIANGLE, SAWTOOTH, NOISE_LP }

    private class Voice {
        var active = false
        var wave = Wave.SQUARE
        var freqStart = 440f
        var freqEnd = 440f
        var duration = 0.1f
        var age = 0f
        var delay = 0f
        var vol = 0.05f
        var phase = 0f
        var lpState = 0f
    }

    private val voices = Array(16) { Voice() }
    private val lock = Any()
    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val mutedFlag = AtomicBoolean(false)
    private var thread: Thread? = null
    private var track: AudioTrack? = null
    private val noiseRng = Random(7)

    var muted: Boolean
        get() = mutedFlag.get()
        set(value) {
            mutedFlag.set(value)
        }

    fun start() {
        if (running.getAndSet(true)) return
        val created = runCatching {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(CHUNK_SAMPLES * 2)
            AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                max(minBuf, CHUNK_SAMPLES * 4),
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE,
            ).apply { play() }
        }.getOrNull()

        if (created == null) {
            running.set(false)
            return
        }
        track = created
        thread = Thread({ renderLoop(created) }, "OrangeWarAudio").apply {
            isDaemon = true
            start()
        }
    }

    fun pause() {
        paused.set(true)
        runCatching { track?.pause() }
    }

    fun resume() {
        paused.set(false)
        runCatching { track?.play() }
    }

    fun release() {
        running.set(false)
        paused.set(true)
        runCatching { thread?.join(250) }
        thread = null
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
        track = null
    }

    private fun renderLoop(audioTrack: AudioTrack) {
        val pcm = ShortArray(CHUNK_SAMPLES)
        val dt = 1f / SAMPLE_RATE
        while (running.get()) {
            if (paused.get()) {
                try {
                    Thread.sleep(20)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }
            val isMuted = mutedFlag.get()
            for (i in 0 until CHUNK_SAMPLES) {
                var mix = 0f
                synchronized(lock) {
                    for (v in voices) {
                        if (!v.active) continue
                        if (v.delay > 0f) {
                            v.delay -= dt
                            continue
                        }
                        val progress = (v.age / v.duration).coerceIn(0f, 1f)
                        val sampleVal = when (v.wave) {
                            Wave.SQUARE -> {
                                val f = freqAt(v.freqStart, v.freqEnd, progress)
                                v.phase = (v.phase + f * dt) % 1f
                                if (v.phase < 0.5f) 1f else -1f
                            }
                            Wave.TRIANGLE -> {
                                val f = freqAt(v.freqStart, v.freqEnd, progress)
                                v.phase = (v.phase + f * dt) % 1f
                                1f - 4f * kotlin.math.abs(v.phase - 0.5f)
                            }
                            Wave.SAWTOOTH -> {
                                val f = freqAt(v.freqStart, v.freqEnd, progress)
                                v.phase = (v.phase + f * dt) % 1f
                                2f * v.phase - 1f
                            }
                            Wave.NOISE_LP -> {
                                val raw = (noiseRng.nextFloat() * 2f - 1f) * (1f - progress) * (1f - progress)
                                v.lpState += 0.25f * (raw - v.lpState)
                                v.lpState
                            }
                        }
                        val env = if (v.wave == Wave.NOISE_LP) 1f else (1f - progress).pow(1.4f)
                        mix += sampleVal * v.vol * env
                        v.age += dt
                        if (v.age >= v.duration) v.active = false
                    }
                }
                val out = if (isMuted) 0 else (mix.coerceIn(-0.9f, 0.9f) * 32767f).toInt()
                pcm[i] = out.toShort()
            }
            runCatching { audioTrack.write(pcm, 0, pcm.size) }
        }
    }

    private fun freqAt(f0: Float, f1: Float, progress: Float): Float =
        if (f1 <= 0f || f1 == f0) f0 else f0 * (f1 / f0).pow(progress)

    private fun enqueue(
        wave: Wave,
        freq: Float,
        dur: Float,
        vol: Float,
        freqEnd: Float = 0f,
        delay: Float = 0f,
    ) {
        if (mutedFlag.get() || !running.get()) return
        synchronized(lock) {
            val slot = voices.firstOrNull { !it.active } ?: voices.maxByOrNull { it.age / it.duration } ?: return
            slot.active = true
            slot.wave = wave
            slot.freqStart = freq
            slot.freqEnd = freqEnd
            slot.duration = dur.coerceAtLeast(0.01f)
            slot.age = 0f
            slot.delay = delay
            slot.vol = vol
            slot.phase = 0f
            slot.lpState = 0f
        }
    }

    override fun playCatch() = enqueue(Wave.SQUARE, 660f, 0.08f, 0.12f, freqEnd = 990f)

    override fun playGold() {
        val notes = floatArrayOf(784f, 988f, 1175f, 1568f)
        for (i in notes.indices) {
            enqueue(Wave.SQUARE, notes[i], 0.09f, 0.12f, delay = i * 0.06f)
        }
    }

    override fun playPick() = enqueue(Wave.SAWTOOTH, 220f, 0.18f, 0.12f, freqEnd = 520f)

    override fun playThrow() = enqueue(Wave.TRIANGLE, 900f, 0.30f, 0.18f, freqEnd = 180f)

    override fun playBoom() {
        enqueue(Wave.NOISE_LP, 0f, 0.70f, 0.45f)
        enqueue(Wave.SQUARE, 140f, 0.45f, 0.15f, freqEnd = 35f)
    }

    override fun playHurt() = enqueue(Wave.SQUARE, 420f, 0.40f, 0.15f, freqEnd = 70f)

    override fun playTick() = enqueue(Wave.SQUARE, 1400f, 0.04f, 0.09f)

    override fun playSplat() = enqueue(Wave.TRIANGLE, 200f, 0.07f, 0.12f, freqEnd = 90f)

    override fun playSel() = enqueue(Wave.SQUARE, 520f, 0.06f, 0.10f)

    override fun playGo() = enqueue(Wave.SQUARE, 880f, 0.35f, 0.13f, freqEnd = 1320f)

    override fun playWin() {
        val notes = floatArrayOf(523f, 659f, 784f, 1047f)
        for (i in notes.indices) {
            enqueue(Wave.SQUARE, notes[i], 0.18f, 0.13f, delay = i * 0.13f)
        }
    }

    override fun playLose() {
        val notes = floatArrayOf(392f, 330f, 262f, 196f)
        for (i in notes.indices) {
            enqueue(Wave.SQUARE, notes[i], 0.22f, 0.13f, delay = i * 0.16f)
        }
    }

    override fun playMusicNote(freqHz: Float, durationSec: Float, square: Boolean, volume: Float) {
        enqueue(if (square) Wave.SQUARE else Wave.TRIANGLE, freqHz, durationSec, volume * 1.8f)
    }

    private companion object {
        const val SAMPLE_RATE = 22050
        const val CHUNK_SAMPLES = 512
    }
}
