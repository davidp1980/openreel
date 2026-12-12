package com.shieldstream.tv.minigames

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldstream.tv.minigames.orangewar.OrangeWarSprites
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.component.AppIcons
import com.shieldstream.tv.ui.component.rememberCardFocusScale
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.ui.component.tvClickable
import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes
import com.shieldstream.tv.ui.theme.DisplayFont
import com.shieldstream.tv.ui.theme.leopardFocusBorder
import kotlin.math.roundToInt

private const val GRID_COLUMNS = 3

@Composable
fun MinigamesHubScreen(
    onPlayGame: (String) -> Unit,
    preferNavFocus: Boolean = false,
    onExitTop: () -> Unit = {},
    viewModel: MinigamesHubViewModel = hiltViewModel(),
) {
    val highScores by viewModel.highScores.collectAsStateWithLifecycle()
    val entries = MinigameCatalog.entries
    val firstCardRequester = remember { FocusRequester() }
    var focusedIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(preferNavFocus) {
        if (!preferNavFocus && entries.isNotEmpty()) {
            firstCardRequester.requestFocusWithRetry()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusProperties {
                onEnter = {
                    runCatching { firstCardRequester.requestFocus() }
                }
            }
            .focusGroup(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 48.dp, end = 48.dp, top = 24.dp, bottom = 24.dp),
        ) {
            Text(
                text = localizedStringResource(StringsR.string.minigames_title).uppercase(),
                fontFamily = DisplayFont,
                style = MaterialTheme.typography.headlineMedium,
                color = AppColors.TextPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = localizedStringResource(StringsR.string.minigames_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = AppColors.TextSecondary,
            )

            Spacer(Modifier.height(24.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(GRID_COLUMNS),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
                    val bestScore = highScores[entry.id] ?: 0
                    val isTopRow = index < GRID_COLUMNS
                    MinigameCard(
                        entry = entry,
                        bestScore = bestScore,
                        onPlay = { onPlayGame(entry.id) },
                        onFocused = { focusedIndex = index },
                        onExitTop = if (isTopRow) onExitTop else null,
                        modifier = if (index == 0) Modifier.focusRequester(firstCardRequester) else Modifier,
                    )
                }
            }

            val focusedEntry = entries.getOrNull(focusedIndex) ?: entries.firstOrNull()
            if (focusedEntry != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = localizedStringResource(focusedEntry.controlsRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.TextSecondary,
                    )
                    Text(
                        text = localizedStringResource(StringsR.string.minigames_more_coming),
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MinigameCard(
    entry: MinigameEntry,
    bestScore: Int,
    onPlay: () -> Unit,
    onFocused: () -> Unit,
    onExitTop: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableIntStateOf(0) }
    val isFocused = focused > 0
    val scale = rememberCardFocusScale(isFocused)
    val cardShape = AppShapes.Control

    Column(
        modifier = modifier
            .zIndex(if (isFocused) 1f else 0f)
            .onFocusChanged {
                focused = if (it.isFocused) 1 else 0
                if (it.isFocused) onFocused()
            }
            .then(
                if (onExitTop != null) {
                    Modifier.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                            onExitTop()
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    Modifier
                },
            )
            .tvClickable(onClick = onPlay)
            .graphicsLayer {
                val s = scale.value
                scaleX = s
                scaleY = s
            }
            .background(
                if (isFocused) AppColors.SurfaceFocused else AppColors.Surface,
                cardShape,
            )
            .then(
                if (isFocused) {
                    Modifier.leopardFocusBorder(true, cardShape, defaultWidth = 2.dp, aliWidth = 3.dp)
                } else {
                    Modifier.border(1.dp, AppColors.ControlIdle, cardShape)
                },
            )
            .padding(14.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(AppShapes.Badge)
                .background(Color.Black),
        ) {
            MinigameThumbnail(gameId = entry.id, modifier = Modifier.fillMaxSize())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(AppColors.PillScrim, AppShapes.Pill)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = localizedStringResource(entry.playersRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextPrimary,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = localizedStringResource(entry.titleRes),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = AppColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(4.dp))

        Text(
            text = localizedStringResource(entry.descriptionRes),
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.TextSecondary,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(
                        if (bestScore > 0) entry.accentColor.copy(alpha = 0.18f) else AppColors.ControlIdle,
                        AppShapes.Pill,
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                if (bestScore > 0) {
                    Icon(
                        imageVector = AppIcons.Trophy,
                        contentDescription = null,
                        tint = entry.accentColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = if (bestScore > 0) {
                        localizedStringResource(StringsR.string.minigames_best_score, bestScore)
                    } else {
                        localizedStringResource(StringsR.string.minigames_no_record)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (bestScore > 0) AppColors.TextPrimary else AppColors.TextSecondary,
                )
            }

            Text(
                text = localizedStringResource(StringsR.string.minigames_play),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (isFocused) AppColors.OnAccent else AppColors.TextPrimary,
                modifier = Modifier
                    .background(
                        if (isFocused) AppColors.Accent else AppColors.ControlSelected,
                        AppShapes.Pill,
                    )
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun MinigameThumbnail(gameId: String, modifier: Modifier = Modifier) {
    if (gameId == MinigameIds.ORANGE_WAR) {
        val sprites = remember { OrangeWarSprites() }
        Canvas(modifier = modifier) {
            drawImage(
                image = sprites.preview,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.None,
            )
        }
    }
}
