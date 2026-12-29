package com.shieldstream.tv.model

data class WatchProgress(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val sourceId: String? = null,
    /** Finished previously: rewatching tracks current position without clearing watched state. */
    val finishedBefore: Boolean = false,
) {
    val fraction: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    private val reachedEnd: Boolean
        get() = durationMs > 0 && fraction >= WATCHED_FRACTION

    val isWatched: Boolean
        get() = finishedBefore || reachedEnd

    /** In-progress playback, including while rewatching a previously finished title. */
    val isResumable: Boolean
        get() = !reachedEnd && positionMs >= MIN_RESUME_MS

    val countsForRecommendations: Boolean
        get() = isWatched || (durationMs > 0 && fraction >= MIN_RECOMMENDATION_FRACTION && positionMs >= MIN_RECOMMENDATION_MS)

    val remainingMs: Long
        get() = (durationMs - positionMs).coerceAtLeast(0L)

    companion object {
        const val WATCHED_FRACTION = 0.93f
        const val MIN_RESUME_MS = 30_000L
        const val MIN_RECOMMENDATION_FRACTION = 0.25f
        const val MIN_RECOMMENDATION_MS = 5 * 60_000L

        fun movieKey(movieId: String) = "movie:$movieId"

        fun episodeKey(showId: String, season: Int, episode: Int) = "tv:$showId:$season:$episode"

        fun showPrefix(showId: String) = "tv:$showId:"
    }
}
