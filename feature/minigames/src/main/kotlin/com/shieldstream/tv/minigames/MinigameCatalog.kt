package com.shieldstream.tv.minigames

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.shieldstream.tv.strings.R as StringsR

object MinigameIds {
    const val ORANGE_WAR = "orange_war"
}

data class MinigameEntry(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
    @param:StringRes val playersRes: Int,
    @param:StringRes val controlsRes: Int,
    val accentColor: Color,
)

object MinigameCatalog {
    val entries: List<MinigameEntry> = listOf(
        MinigameEntry(
            id = MinigameIds.ORANGE_WAR,
            titleRes = StringsR.string.minigame_orange_war_title,
            descriptionRes = StringsR.string.minigame_orange_war_desc,
            playersRes = StringsR.string.minigame_orange_war_players,
            controlsRes = StringsR.string.minigame_orange_war_controls,
            accentColor = Color(0xFFFF9A1F),
        ),
    )
}
