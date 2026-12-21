package com.shieldstream.tv.media

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/**
 * Forces local PCM decoding when [forcePcm] is enabled (e.g. playback speed changes or FFmpeg mode)
 * or when audio enhancement is active and a local decoder exists, while preserving passthrough
 * otherwise.
 */
@OptIn(UnstableApi::class)
internal class SmartPassthroughAudioSink(
    delegate: AudioSink,
    private val forcePcm: () -> Boolean,
    private val preferPcm: () -> Boolean,
    private val hasLocalDecoder: (String) -> Boolean,
) : ForwardingAudioSink(delegate) {

    override fun supportsFormat(format: Format): Boolean =
        if (shouldDecodeLocally(format)) false else super.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int =
        if (shouldDecodeLocally(format)) AudioSink.SINK_FORMAT_UNSUPPORTED else super.getFormatSupport(format)

    private fun shouldDecodeLocally(format: Format): Boolean {
        val mime = format.sampleMimeType ?: return false
        if (mime == MimeTypes.AUDIO_RAW) return false
        if (forcePcm()) return true
        if (!preferPcm()) return false
        return hasLocalDecoder(mime)
    }
}
