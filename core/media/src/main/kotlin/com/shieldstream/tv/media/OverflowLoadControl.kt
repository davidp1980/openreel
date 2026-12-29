package com.shieldstream.tv.media

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [DefaultLoadControl] with extra overflow memory for poorly interleaved MP4s (e.g. REMUX files
 * where audio blocks sit far from video blocks). If the normal buffer fills while less than
 * [OVERFLOW_UNTIL_US] of audio+video is buffered together, loading continues up to [hardCapBytes]
 * instead of stalling. Subclassing keeps all other [DefaultLoadControl] behavior unchanged.
 */
@OptIn(UnstableApi::class)
class OverflowLoadControl(
    minBufferMs: Int,
    maxBufferMs: Int,
    bufferForPlaybackMs: Int,
    bufferForPlaybackAfterRebufferMs: Int,
    targetBufferBytes: Int,
    backBufferMs: Int,
    private val hardCapBytes: Long,
) : DefaultLoadControl(
    DefaultAllocator(/* trimOnReset= */ true, BUFFER_SEGMENT_SIZE),
    minBufferMs,
    maxBufferMs,
    bufferForPlaybackMs,
    bufferForPlaybackAfterRebufferMs,
    targetBufferBytes,
    /* prioritizeTimeOverSizeThresholds= */ false,
    backBufferMs,
    /* retainBackBufferFromKeyframe= */ false,
) {
    private val warned = AtomicBoolean(false)

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (super.shouldContinueLoading(parameters)) return true
        val allocated = allocator.totalBytesAllocated.toLong()
        if (parameters.bufferedDurationUs < OVERFLOW_UNTIL_US && allocated < hardCapBytes) {
            if (warned.compareAndSet(false, true)) {
                Log.i(
                    TAG,
                    "BUFFER_OVERFLOW buffered=${parameters.bufferedDurationUs / 1000}ms " +
                        "allocated=${allocated / MIB}MB cap=${hardCapBytes / MIB}MB",
                )
            }
            return true
        }
        return false
    }

    companion object {
        private const val TAG = "Media3Factory"
        private const val MIB = 1024 * 1024
        private const val OVERFLOW_UNTIL_US = 15_000_000L
        private const val BUFFER_SEGMENT_SIZE = 64 * 1024

        /** Allow up to double the target buffer without exceeding 40% of the JVM heap limit. */
        fun hardCapFor(targetBufferBytes: Int): Long =
            minOf(targetBufferBytes * 2L, Runtime.getRuntime().maxMemory() * 4 / 10)
                .coerceAtLeast(targetBufferBytes.toLong())
    }
}
