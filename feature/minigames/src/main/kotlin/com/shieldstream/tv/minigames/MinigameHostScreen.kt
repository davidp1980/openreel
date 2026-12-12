package com.shieldstream.tv.minigames

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.shieldstream.tv.minigames.orangewar.OrangeWarScreen

@Composable
fun MinigameHostScreen(
    gameId: String,
    onBack: () -> Unit,
) {
    when (gameId) {
        MinigameIds.ORANGE_WAR -> OrangeWarScreen(onBack = onBack)
        else -> LaunchedEffect(gameId) { onBack() }
    }
}
