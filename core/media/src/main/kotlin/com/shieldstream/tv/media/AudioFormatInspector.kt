package com.shieldstream.tv.media

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.PlaybackAudioInfo

@OptIn(UnstableApi::class)
object AudioFormatInspector {
    fun inspect(format: Format): PlaybackAudioInfo? {
        val (codec, isAtmos) = when (format.sampleMimeType) {
            MimeTypes.AUDIO_E_AC3_JOC -> AudioCodec.DOLBY_DIGITAL_PLUS to true
            MimeTypes.AUDIO_TRUEHD -> AudioCodec.DOLBY_TRUEHD to false
            MimeTypes.AUDIO_E_AC3 -> AudioCodec.DOLBY_DIGITAL_PLUS to false
            MimeTypes.AUDIO_AC3 -> AudioCodec.DOLBY_DIGITAL to false
            MimeTypes.AUDIO_DTS_X -> AudioCodec.DTS_X to false
            MimeTypes.AUDIO_DTS_HD -> AudioCodec.DTS_HD to false
            MimeTypes.AUDIO_DTS_EXPRESS -> AudioCodec.DTS_EXPRESS to false
            MimeTypes.AUDIO_DTS -> AudioCodec.DTS to false
            MimeTypes.AUDIO_AAC -> AudioCodec.AAC to false
            MimeTypes.AUDIO_OPUS -> AudioCodec.OPUS to false
            MimeTypes.AUDIO_FLAC -> AudioCodec.FLAC to false
            MimeTypes.AUDIO_MPEG -> AudioCodec.MP3 to false
            MimeTypes.AUDIO_RAW -> AudioCodec.PCM to false
            else -> null to false
        }
        val channelCount = format.channelCount.takeIf { it > 0 }
        if (codec == null && channelCount == null) return null
        return PlaybackAudioInfo(
            codec = codec,
            isAtmos = isAtmos,
            channelCount = channelCount,
        )
    }
}
