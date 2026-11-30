package com.shieldstream.tv.model

import java.net.URLDecoder
import java.util.Locale

/**
 * Measures real video bitrate in bits per second from compressed video frames queued into a
 * decoder over a 3-second media-time sliding window. Thread-safe across decoder and UI threads.
 */
class VideoBitrateMeter {
    private val timesUs = LongArray(CAPACITY)
    private val sampleBytes = IntArray(CAPACITY)
    private var head = 0
    private var size = 0
    private var totalBytes = 0L
    private var maxPtsUs = Long.MIN_VALUE

    @Synchronized
    fun recordSample(presentationTimeUs: Long, bytes: Int) {
        if (presentationTimeUs < 0L || bytes <= 0) return

        if (size > 0 && (
                presentationTimeUs < maxPtsUs - DISCONTINUITY_BACKWARD_US ||
                    presentationTimeUs > maxPtsUs + DISCONTINUITY_FORWARD_US
                )
        ) {
            resetLocked()
        }

        if (presentationTimeUs > maxPtsUs) {
            maxPtsUs = presentationTimeUs
        }

        while (size > 0 && (size == CAPACITY || maxPtsUs - timesUs[head] > WINDOW_US)) {
            totalBytes -= sampleBytes[head]
            head = (head + 1) % CAPACITY
            size--
        }

        val tail = (head + size) % CAPACITY
        timesUs[tail] = presentationTimeUs
        sampleBytes[tail] = bytes
        size++
        totalBytes += bytes
    }

    @Synchronized
    fun currentBitrateBps(): Long? {
        if (size < MIN_SAMPLES) return null

        var minPts = Long.MAX_VALUE
        var maxPts = Long.MIN_VALUE
        for (i in 0 until size) {
            val pts = timesUs[(head + i) % CAPACITY]
            if (pts < minPts) minPts = pts
            if (pts > maxPts) maxPts = pts
        }

        val spanUs = maxPts - minPts
        if (spanUs < MIN_SPAN_US) return null

        val coveredUs = spanUs.toDouble() * size.toDouble() / (size - 1).toDouble()
        val bps = ((totalBytes.toDouble() * 8_000_000.0) / coveredUs).toLong()
        return bps.takeIf { it > 0L }
    }

    @Synchronized
    fun reset() {
        resetLocked()
    }

    private fun resetLocked() {
        head = 0
        size = 0
        totalBytes = 0L
        maxPtsUs = Long.MIN_VALUE
    }

    private companion object {
        const val CAPACITY = 512
        const val WINDOW_US = 3_000_000L
        const val MIN_SPAN_US = 800_000L
        const val MIN_SAMPLES = 10
        const val DISCONTINUITY_BACKWARD_US = 2_000_000L
        const val DISCONTINUITY_FORWARD_US = 5_000_000L
    }
}

object PlaybackBitrate {
    fun resolve(measuredBps: Long?, formatAverageBitrate: Int, formatBitrate: Int): Long? =
        measuredBps?.takeIf { it > 0L }
            ?: formatAverageBitrate.takeIf { it > 0 }?.toLong()
            ?: formatBitrate.takeIf { it > 0 }?.toLong()

    fun format(bps: Long): String? {
        if (bps <= 0L) return null
        val mbps = bps / 1_000_000.0
        return when {
            mbps >= 100.0 -> String.format(Locale.US, "%.0f Mbps", mbps)
            mbps >= 1.0 -> String.format(Locale.US, "%.1f Mbps", mbps)
            else -> {
                val kbps = (bps + 500L) / 1_000L
                if (kbps > 0L) "$kbps kbps" else null
            }
        }
    }
}

object PlaybackFileName {
    private val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "m4v", "avi", "mov", "ts", "m2ts",
        "webm", "mpg", "mpeg", "wmv", "flv", "ogm", "vob", "iso",
    )

    fun resolve(
        sourceFileName: String?,
        resolvedUrl: String?,
        sourceTitle: String?,
        displayTitle: String,
        isLive: Boolean,
    ): String? {
        if (isLive) return null

        cleanBaseName(sourceFileName)?.let { return it }
        extractFromUrl(resolvedUrl)?.let { return it }

        val titleLine = sourceTitle?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
        if (!titleLine.isNullOrBlank() && !titleLine.equals(displayTitle.trim(), ignoreCase = true)) {
            return titleLine
        }
        return null
    }

    private fun cleanBaseName(raw: String?): String? =
        raw?.substringAfterLast('/')?.substringAfterLast('\\')?.trim()?.takeIf { it.isNotEmpty() }

    private fun extractFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val path = url.substringBefore('#').substringBefore('?')
        val segment = path.substringAfterLast('/')
        if (segment.isBlank()) return null
        val decoded = runCatching {
            URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(segment)
        val candidate = cleanBaseName(decoded) ?: return null
        val dot = candidate.lastIndexOf('.')
        if (dot <= 0 || dot == candidate.lastIndex) return null
        val ext = candidate.substring(dot + 1).lowercase(Locale.US)
        return candidate.takeIf { ext in VIDEO_EXTENSIONS }
    }
}
