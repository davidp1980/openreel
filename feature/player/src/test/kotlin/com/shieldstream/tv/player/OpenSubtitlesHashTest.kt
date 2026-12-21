package com.shieldstream.tv.player

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OpenSubtitlesHashTest {
    @Test
    fun `of computes size plus 64-bit little-endian sum of head and tail`() {
        val head = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(1L).putLong(2L).array()
        val tail = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putLong(10L).putLong(20L).array()

        assertEquals("0000000000000045", OpenSubtitlesHash.of(size = 0x24L, head = head, tail = tail))
    }

    @Test
    fun `of ignores trailing bytes shorter than 8 bytes`() {
        val head = ByteArray(10) { 0 }
        val tail = ByteArray(10) { 0 }

        assertEquals("0000000000000014", OpenSubtitlesHash.of(size = 20L, head = head, tail = tail))
    }
}
