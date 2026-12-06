package com.shieldstream.tv.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.shieldstream.tv.model.AudioEnhancementMode
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tanh

@OptIn(UnstableApi::class)
class AudioEnhancementProcessor(
    initialMode: AudioEnhancementMode = AudioEnhancementMode.OFF,
) : BaseAudioProcessor() {

    @Volatile
    var mode: AudioEnhancementMode = initialMode

    private var frameSamples = FloatArray(DEFAULT_CHANNEL_CAPACITY)
    private var hpPrevInL = 0f
    private var hpPrevOutL = 0f
    private var hpPrevInR = 0f
    private var hpPrevOutR = 0f
    private var envelope = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if ((encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) ||
            inputAudioFormat.channelCount <= 0 ||
            inputAudioFormat.sampleRate <= 0
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        if (mode == AudioEnhancementMode.OFF && inputAudioFormat.channelCount > 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount > frameSamples.size) {
            frameSamples = FloatArray(inputAudioFormat.channelCount)
        }
        val outputChannels = if (inputAudioFormat.channelCount == 1) 1 else 2
        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            outputChannels,
            C.ENCODING_PCM_16BIT,
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val frameSize = inputAudioFormat.bytesPerFrame
        if (frameSize <= 0) return
        val frameCount = inputBuffer.remaining() / frameSize
        if (frameCount == 0) return

        val currentMode = mode
        val inputChannels = inputAudioFormat.channelCount
        val outputChannels = outputAudioFormat.channelCount
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val out = replaceOutputBuffer(frameCount * outputAudioFormat.bytesPerFrame)

        if (currentMode == AudioEnhancementMode.OFF) {
            processOff(inputBuffer, out, frameCount, inputChannels, outputChannels, isFloat)
            out.flip()
            return
        }

        val sampleRate = inputAudioFormat.sampleRate.toFloat()
        val params = paramsFor(currentMode)
        val hpAlpha = 1f / (1f + 2f * PI.toFloat() * params.highPassHz / sampleRate)
        val attackCoeff = exp(-1f / (ATTACK_SECONDS * sampleRate))
        val releaseCoeff = exp(-1f / (params.releaseSeconds * sampleRate))
        val isMono = outputChannels == 1

        for (frame in 0 until frameCount) {
            for (ch in 0 until inputChannels) {
                frameSamples[ch] = if (isFloat) inputBuffer.float else inputBuffer.short / PCM_16_SCALE
            }

            var left: Float
            var right: Float
            when (inputChannels) {
                1 -> {
                    left = frameSamples[0]
                    right = left
                }
                2 -> {
                    left = frameSamples[0]
                    right = frameSamples[1]
                }
                6 -> {
                    left = frameSamples[0] * params.front +
                        frameSamples[2] * params.center +
                        frameSamples[4] * params.surround +
                        frameSamples[3] * params.lfe
                    right = frameSamples[1] * params.front +
                        frameSamples[2] * params.center +
                        frameSamples[5] * params.surround +
                        frameSamples[3] * params.lfe
                }
                8 -> {
                    val s = params.surround * SURROUND_7_1_SCALE
                    left = frameSamples[0] * params.front +
                        frameSamples[2] * params.center +
                        (frameSamples[4] + frameSamples[6]) * s +
                        frameSamples[3] * params.lfe
                    right = frameSamples[1] * params.front +
                        frameSamples[2] * params.center +
                        (frameSamples[5] + frameSamples[7]) * s +
                        frameSamples[3] * params.lfe
                }
                else -> {
                    left = frameSamples[0] * params.front + frameSamples[2] * params.center
                    right = frameSamples[1] * params.front + frameSamples[2] * params.center
                    val extraGain = params.surround * 0.5f
                    for (ch in 3 until inputChannels) {
                        val extra = frameSamples[ch] * extraGain
                        left += extra
                        right += extra
                    }
                }
            }

            // 1-pole high-pass filter to tame low-end rumble.
            val hpOutL = hpAlpha * (hpPrevOutL + left - hpPrevInL)
            hpPrevInL = left
            hpPrevOutL = hpOutL
            left = hpOutL

            if (!isMono) {
                val hpOutR = hpAlpha * (hpPrevOutR + right - hpPrevInR)
                hpPrevInR = right
                hpPrevOutR = hpOutR
                right = hpOutR
            }

            // Linked-stereo DRC + makeup gain.
            val peak = if (isMono) abs(left) else max(abs(left), abs(right))
            envelope = if (peak > envelope) {
                attackCoeff * envelope + (1f - attackCoeff) * peak
            } else {
                releaseCoeff * envelope + (1f - releaseCoeff) * peak
            }
            val envDb = 20f * log10(max(envelope, MIN_ENVELOPE))
            val gainReductionDb = if (envDb > params.thresholdDb) {
                (envDb - params.thresholdDb) * (1f - 1f / params.ratio)
            } else {
                0f
            }
            val gain = 10f.pow((params.makeupGainDb - gainReductionDb) / 20f)

            writePcm16(out, softLimit(left * gain))
            if (!isMono) {
                writePcm16(out, softLimit(right * gain))
            }
        }
        out.flip()
    }

    private fun processOff(
        inputBuffer: ByteBuffer,
        out: ByteBuffer,
        frameCount: Int,
        inputChannels: Int,
        outputChannels: Int,
        isFloat: Boolean,
    ) {
        if (!isFloat && inputChannels == outputChannels) {
            val totalBytes = frameCount * inputAudioFormat.bytesPerFrame
            val slice = inputBuffer.slice().apply { limit(totalBytes) }
            out.put(slice)
            inputBuffer.position(inputBuffer.position() + totalBytes)
            return
        }

        val isMono = outputChannels == 1
        for (frame in 0 until frameCount) {
            for (ch in 0 until inputChannels) {
                frameSamples[ch] = if (isFloat) inputBuffer.float else inputBuffer.short / PCM_16_SCALE
            }
            if (isMono) {
                writePcm16(out, frameSamples[0].coerceIn(-1f, 1f))
            } else if (inputChannels == 2) {
                writePcm16(out, frameSamples[0].coerceIn(-1f, 1f))
                writePcm16(out, frameSamples[1].coerceIn(-1f, 1f))
            } else {
                // Neutral ITU stereo downmix for any transient multichannel buffer when switching OFF.
                val center = frameSamples[2] * NEUTRAL_CENTER
                var left = (frameSamples[0] + center) * NEUTRAL_SCALE
                var right = (frameSamples[1] + center) * NEUTRAL_SCALE
                if (inputChannels >= 6) {
                    left += frameSamples[4] * NEUTRAL_SURROUND
                    right += frameSamples[5] * NEUTRAL_SURROUND
                }
                if (inputChannels >= 8) {
                    left += frameSamples[6] * NEUTRAL_SURROUND * SURROUND_7_1_SCALE
                    right += frameSamples[7] * NEUTRAL_SURROUND * SURROUND_7_1_SCALE
                }
                writePcm16(out, left.coerceIn(-1f, 1f))
                writePcm16(out, right.coerceIn(-1f, 1f))
            }
        }
    }

    override fun onFlush() {
        resetState()
    }

    override fun onReset() {
        resetState()
    }

    private fun resetState() {
        hpPrevInL = 0f
        hpPrevOutL = 0f
        hpPrevInR = 0f
        hpPrevOutR = 0f
        envelope = 0f
    }

    private fun writePcm16(out: ByteBuffer, sample: Float) {
        val scaled = (sample * PCM_16_MAX).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        out.putShort(scaled.toShort())
    }

    private fun softLimit(x: Float): Float {
        val absX = abs(x)
        if (absX <= LIMITER_THRESHOLD) return x
        val limited = LIMITER_THRESHOLD + LIMITER_HEADROOM * tanh((absX - LIMITER_THRESHOLD) / LIMITER_HEADROOM)
        return if (x >= 0f) limited else -limited
    }

    private fun paramsFor(mode: AudioEnhancementMode): ModeParams = when (mode) {
        AudioEnhancementMode.OFF -> DIALOGUE_PARAMS
        AudioEnhancementMode.DIALOGUE -> DIALOGUE_PARAMS
        AudioEnhancementMode.NIGHT -> NIGHT_PARAMS
    }

    private data class ModeParams(
        val front: Float,
        val center: Float,
        val surround: Float,
        val lfe: Float,
        val highPassHz: Float,
        val releaseSeconds: Float,
        val thresholdDb: Float,
        val ratio: Float,
        val makeupGainDb: Float,
    )

    private companion object {
        const val DEFAULT_CHANNEL_CAPACITY = 16
        const val PCM_16_SCALE = 32768f
        const val PCM_16_MAX = 32767f
        const val ATTACK_SECONDS = 0.010f
        const val MIN_ENVELOPE = 1e-6f
        const val LIMITER_THRESHOLD = 0.85f
        const val LIMITER_HEADROOM = 0.13f
        const val SURROUND_7_1_SCALE = 0.7f
        const val NEUTRAL_SCALE = 0.5f
        const val NEUTRAL_CENTER = 0.707f
        const val NEUTRAL_SURROUND = 0.5f * 0.707f

        val DIALOGUE_PARAMS = ModeParams(
            front = 0.72f,
            center = 1.10f,
            surround = 0.50f,
            lfe = 0.25f,
            highPassHz = 50f,
            releaseSeconds = 0.180f,
            thresholdDb = -24f,
            ratio = 3.0f,
            makeupGainDb = 7.5f,
        )

        val NIGHT_PARAMS = ModeParams(
            front = 0.65f,
            center = 1.35f,
            surround = 0.40f,
            lfe = 0.10f,
            highPassHz = 90f,
            releaseSeconds = 0.250f,
            thresholdDb = -30f,
            ratio = 6.0f,
            makeupGainDb = 13.5f,
        )
    }
}
