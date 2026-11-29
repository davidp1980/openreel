package com.shieldstream.tv.media

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingLoadErrorHandlingPolicyTest {
    @Test
    fun `permanent client errors do not retry while transient codes do`() {
        assertTrue(isNonRetryableHttpStatus(400))
        assertTrue(isNonRetryableHttpStatus(403))
        assertTrue(isNonRetryableHttpStatus(404))
        assertTrue(isNonRetryableHttpStatus(410))

        assertFalse(isNonRetryableHttpStatus(408))
        assertFalse(isNonRetryableHttpStatus(429))
        assertFalse(isNonRetryableHttpStatus(500))
        assertFalse(isNonRetryableHttpStatus(502))
        assertFalse(isNonRetryableHttpStatus(503))
    }

    @Test
    fun `retry delay caps backoff while preserving TIME_UNSET`() {
        assertEquals(C.TIME_UNSET, cappedRetryDelayMs(C.TIME_UNSET))
        assertEquals(0L, cappedRetryDelayMs(0L))
        assertEquals(2_000L, cappedRetryDelayMs(2_000L))
        assertEquals(StreamingLoadErrorHandlingPolicy.MAX_RETRY_DELAY_MS, cappedRetryDelayMs(5_000L))
    }

    @Test
    fun `minimum loadable retry count allows five transient retries`() {
        val policy = StreamingLoadErrorHandlingPolicy()
        assertEquals(5, policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
    }
}
