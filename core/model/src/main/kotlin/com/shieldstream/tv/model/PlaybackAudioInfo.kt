package com.shieldstream.tv.model

data class PlaybackAudioInfo(
    val codec: AudioCodec?,
    val isAtmos: Boolean = false,
    val channelCount: Int? = null,
) {
    val channelsLabel: String?
        get() = when (channelCount) {
            1 -> "1.0"
            2 -> "2.0"
            6 -> "5.1"
            8 -> "7.1"
            null -> null
            else -> if (channelCount > 0) "${channelCount}ch" else null
        }
}
