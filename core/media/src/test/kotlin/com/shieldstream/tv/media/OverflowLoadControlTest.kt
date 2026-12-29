package com.shieldstream.tv.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class OverflowLoadControlTest {

    @Test
    fun `hardCapFor doubles target buffer without dropping below target`() {
        val small = 1024 * 1024
        assertEquals(small * 2L, OverflowLoadControl.hardCapFor(small))

        val huge = Int.MAX_VALUE
        assertEquals(huge.toLong(), OverflowLoadControl.hardCapFor(huge))
    }

    @Test
    fun `allows loading past target buffer while buffered duration is under 15 seconds`() {
        val target = 64 * 1024
        val control = OverflowLoadControl(
            minBufferMs = 15_000,
            maxBufferMs = 50_000,
            bufferForPlaybackMs = 2_500,
            bufferForPlaybackAfterRebufferMs = 3_000,
            targetBufferBytes = target,
            backBufferMs = 15_000,
            hardCapBytes = target * 2L,
        )
        assertEquals(15_000_000L, control.getBackBufferDurationUs(PlayerId.UNSET))
        assertFalse(control.retainBackBufferFromKeyframe(PlayerId.UNSET))
        control.onPrepared(PlayerId.UNSET)
        val buffer = control.allocator.allocate()
        assertTrue(control.allocator.totalBytesAllocated >= target)

        val shortBuffer = LoadControl.Parameters(
            PlayerId.UNSET,
            Timeline.EMPTY,
            MediaSource.MediaPeriodId(Any()),
            0L,
            5_000_000L,
            1f,
            false,
            false,
            C.TIME_UNSET,
            C.TIME_UNSET,
        )
        assertTrue(control.shouldContinueLoading(shortBuffer))

        val fullBuffer = LoadControl.Parameters(
            PlayerId.UNSET,
            Timeline.EMPTY,
            MediaSource.MediaPeriodId(Any()),
            0L,
            20_000_000L,
            1f,
            false,
            false,
            C.TIME_UNSET,
            C.TIME_UNSET,
        )
        assertFalse(control.shouldContinueLoading(fullBuffer))

        control.allocator.release(buffer)
        control.onStopped(PlayerId.UNSET)
        control.onReleased(PlayerId.UNSET)
    }
}
