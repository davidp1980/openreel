package com.shieldstream.tv.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.shieldstream.tv.domain.MinigameScoresRepository
import com.shieldstream.tv.domain.ProfileRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MinigameScoresRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileRepository,
) : MinigameScoresRepository {

    private val _highScores = MutableStateFlow(load(profiles.active.value.id))
    override val highScores: StateFlow<Map<String, Int>> = _highScores.asStateFlow()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            profiles.active.distinctUntilChangedBy { it.id }.drop(1).collect { profile ->
                _highScores.value = load(profile.id)
            }
        }
    }

    override fun highScore(gameId: String): Int {
        if (gameId.isBlank()) return 0
        val profileId = profiles.active.value.id
        return prefsFor(profileId).getInt(gameId, 0).coerceAtLeast(0)
    }

    override fun recordScore(gameId: String, score: Int): Boolean {
        if (gameId.isBlank() || score <= 0) return false
        val profileId = profiles.active.value.id
        val prefs = prefsFor(profileId)
        val current = prefs.getInt(gameId, 0).coerceAtLeast(0)
        if (score <= current) return false
        prefs.edit().putInt(gameId, score).apply()
        _highScores.value = load(profileId)
        return true
    }

    private fun prefsFor(profileId: String): SharedPreferences =
        context.getSharedPreferences(prefsNameFor(profileId), Context.MODE_PRIVATE)

    private fun load(profileId: String): Map<String, Int> =
        prefsFor(profileId).all.mapNotNull { (key, value) ->
            val score = (value as? Number)?.toInt() ?: return@mapNotNull null
            if (score > 0) key to score else null
        }.toMap()

    companion object {
        fun prefsNameFor(profileId: String) = "minigame_scores_$profileId"
    }
}
