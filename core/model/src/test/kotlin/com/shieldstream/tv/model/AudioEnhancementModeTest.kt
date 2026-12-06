package com.shieldstream.tv.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioEnhancementModeTest {
    @Test
    fun `next cycles OFF to DIALOGUE to NIGHT and back to OFF`() {
        assertEquals(AudioEnhancementMode.DIALOGUE, AudioEnhancementMode.OFF.next())
        assertEquals(AudioEnhancementMode.NIGHT, AudioEnhancementMode.DIALOGUE.next())
        assertEquals(AudioEnhancementMode.OFF, AudioEnhancementMode.NIGHT.next())
    }
}
