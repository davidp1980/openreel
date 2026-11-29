package com.shieldstream.tv.media

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * Load error policy tuned for high-bitrate debrid HTTP streams over Wi-Fi:
 * fails fast on permanent 4xx HTTP responses so source failover kicks in immediately,
 * while giving transient socket/CDN drops up to [MIN_LOADABLE_RETRY_COUNT] fast retries.
 */
@OptIn(UnstableApi::class)
internal class StreamingLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy(MIN_LOADABLE_RETRY_COUNT) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val httpError = generateSequence<Throwable>(loadErrorInfo.exception) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
        if (httpError != null && isNonRetryableHttpStatus(httpError.responseCode)) {
            return C.TIME_UNSET
        }
        return cappedRetryDelayMs(super.getRetryDelayMsFor(loadErrorInfo))
    }

    internal companion object {
        const val MIN_LOADABLE_RETRY_COUNT = 5
        const val MAX_RETRY_DELAY_MS = 3_000L
    }
}

internal fun isNonRetryableHttpStatus(statusCode: Int): Boolean =
    statusCode in 400..499 && statusCode != 408 && statusCode != 429

internal fun cappedRetryDelayMs(baseDelayMs: Long): Long =
    if (baseDelayMs == C.TIME_UNSET) C.TIME_UNSET else minOf(baseDelayMs, StreamingLoadErrorHandlingPolicy.MAX_RETRY_DELAY_MS)
