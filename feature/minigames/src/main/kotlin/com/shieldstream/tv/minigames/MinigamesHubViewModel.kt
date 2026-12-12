package com.shieldstream.tv.minigames

import androidx.lifecycle.ViewModel
import com.shieldstream.tv.domain.MinigameScoresRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class MinigamesHubViewModel @Inject constructor(
    scores: MinigameScoresRepository,
) : ViewModel() {
    val highScores: StateFlow<Map<String, Int>> = scores.highScores
}
