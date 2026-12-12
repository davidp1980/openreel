package com.shieldstream.tv.minigames.orangewar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldstream.tv.domain.MinigameScoresRepository
import com.shieldstream.tv.minigames.MinigameIds
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class OrangeWarViewModel @Inject constructor(
    private val scores: MinigameScoresRepository,
) : ViewModel() {

    val highScore: StateFlow<Int> = scores.highScores
        .map { it[MinigameIds.ORANGE_WAR] ?: 0 }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = scores.highScore(MinigameIds.ORANGE_WAR),
        )

    fun recordMatchScore(score: Int): Boolean =
        scores.recordScore(MinigameIds.ORANGE_WAR, score)
}
