package com.shieldstream.tv.domain

import kotlinx.coroutines.flow.StateFlow

/** Persists per-profile best scores for built-in minigames keyed by game ID. */
interface MinigameScoresRepository {
    val highScores: StateFlow<Map<String, Int>>

    fun highScore(gameId: String): Int

    /** Records [score] if it beats the current profile record for [gameId]. Returns true when a new record is set. */
    fun recordScore(gameId: String, score: Int): Boolean
}
