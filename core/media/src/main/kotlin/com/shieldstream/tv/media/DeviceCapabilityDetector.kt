package com.shieldstream.tv.media

import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.DeviceCapabilities
import com.shieldstream.tv.model.VideoCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceCapabilityDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val displayCapabilities: DisplayCapabilityDetector,
) {
    private val staticCapabilities by lazy {
        DeviceCapabilities(
            model = Build.MODEL.ifBlank { "Android TV" },
            heapLimitBytes = Runtime.getRuntime().maxMemory(),
            hardwareVideoCodecs = hardwareVideoCodecs(),
            supportedHdr = emptySet(),
        )
    }

    private val decoderAudioCodecs: Set<AudioCodec> by lazy {
        runCatching {
            val decoded = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filterNot { it.isEncoder }
                .flatMap { codec -> runCatching { codec.supportedTypes.asList() }.getOrDefault(emptyList()) }
                .flatMap { AudioCodec.fromMimeType(it) }
                .toSet()
            if (decoded.isEmpty()) emptySet() else decoded + AudioCodec.PCM
        }.getOrDefault(emptySet())
    }

    val capabilities: DeviceCapabilities
        get() = staticCapabilities.copy(
            supportedHdr = displayCapabilities.supportedHdrTypes(),
            supportedAudioCodecs = decoderAudioCodecs + passthroughAudioCodecs(),
        )

    @OptIn(UnstableApi::class)
    private fun passthroughAudioCodecs(): Set<AudioCodec> = runCatching {
        @Suppress("DEPRECATION")
        val audio = AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
        buildSet {
            if (audio.supportsEncoding(C.ENCODING_AC3)) add(AudioCodec.DOLBY_DIGITAL)
            if (audio.supportsEncoding(C.ENCODING_E_AC3)) add(AudioCodec.DOLBY_DIGITAL_PLUS)
            if (audio.supportsEncoding(C.ENCODING_E_AC3_JOC)) {
                add(AudioCodec.DOLBY_DIGITAL_PLUS)
                add(AudioCodec.DOLBY_ATMOS)
            }
            if (audio.supportsEncoding(C.ENCODING_DOLBY_TRUEHD)) {
                add(AudioCodec.DOLBY_TRUEHD)
                add(AudioCodec.DOLBY_ATMOS)
            }
            if (audio.supportsEncoding(C.ENCODING_DTS)) add(AudioCodec.DTS)
            if (audio.supportsEncoding(C.ENCODING_DTS_HD)) {
                add(AudioCodec.DTS_HD)
                add(AudioCodec.DTS_EXPRESS)
            }
            if (audio.supportsEncoding(C.ENCODING_DTS_UHD_P2)) add(AudioCodec.DTS_X)
        }
    }.getOrDefault(emptySet())

    private fun hardwareVideoCodecs(): Set<VideoCodec> = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filterNot { it.isEncoder }
            .filterNot(::isSoftwareDecoder)
            .flatMap { codec -> runCatching { codec.supportedTypes.asList() }.getOrDefault(emptyList()) }
            .mapNotNull(VideoCodec::fromMimeType)
            .toSet()
    }.getOrDefault(emptySet())

    private fun isSoftwareDecoder(codec: android.media.MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return !codec.isHardwareAccelerated
        val name = codec.name.lowercase()
        return SOFTWARE_DECODER_PREFIXES.any(name::startsWith)
    }

    private companion object {
        val SOFTWARE_DECODER_PREFIXES = listOf("omx.google.", "c2.android.", "c2.dav1d.", "c2.lib")
    }
}
