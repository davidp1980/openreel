package com.shieldstream.tv.model

enum class AudioEnhancementMode {
    OFF,
    DIALOGUE,
    NIGHT,
    ;

    fun next(): AudioEnhancementMode = entries[(ordinal + 1) % entries.size]
}
