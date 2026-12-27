package com.shieldstream.tv.ui.component

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes
import com.shieldstream.tv.ui.theme.LeopardTiles
import com.shieldstream.tv.ui.theme.isAliTheme
import com.shieldstream.tv.ui.theme.leopardFocusBorder

/** Height occupied by the top navigation bar. */
val TopNavHeight: Dp = 64.dp

enum class NavTab(val icon: ImageVector) {
    SEARCH(LineIcons.Search),
    HOME(LineIcons.Home),
    MOVIES(LineIcons.Movie),
    TV(LineIcons.Tv),
    DOCUMENTARIES(LineIcons.Documentary),
    LIVE(LineIcons.LiveTv),
    EPISODES(LineIcons.Episodes),
    CALENDAR(LineIcons.Calendar),
    MY_LIST(LineIcons.Bookmark),
    MINIGAMES(LineIcons.Gamepad),
}

@get:StringRes
private val NavTab.labelResource: Int
    get() = when (this) {
        NavTab.SEARCH -> StringsR.string.common_search
        NavTab.HOME -> StringsR.string.common_home
        NavTab.MOVIES -> StringsR.string.common_movies
        NavTab.TV -> StringsR.string.common_tv_shows
        NavTab.DOCUMENTARIES -> StringsR.string.common_documentaries
        NavTab.LIVE -> StringsR.string.common_live_tv
        NavTab.EPISODES -> StringsR.string.common_episodes
        NavTab.CALENDAR -> StringsR.string.calendar_title
        NavTab.MY_LIST -> StringsR.string.common_my_list
        NavTab.MINIGAMES -> StringsR.string.common_minigames
    }

/**
 * Horizontal top navigation bar for Android TV.
 *
 * Left: profile switcher. Center: primary destination text pills (all tabs except [NavTab.SEARCH]).
 * Right: Search and Settings icon buttons. Entering from below with Up focuses the currently
 * selected tab; pressing Down returns focus to [contentRequester].
 */
@Composable
fun TopNavBar(
    selected: NavTab,
    onSelect: (NavTab) -> Unit,
    onSettings: () -> Unit,
    selectedRequester: FocusRequester,
    modifier: Modifier = Modifier,
    contentRequester: FocusRequester = FocusRequester.Default,
    focusable: Boolean = true,
    showSettings: Boolean = true,
    solidBackground: Boolean = true,
    profileInitial: String? = null,
    profileAvatar: Int = 0,
    onProfile: () -> Unit = {},
    newEpisodeCount: Int = 0,
    tabs: List<NavTab> = NavTab.entries,
    onFocusChange: (Boolean) -> Unit = {},
    onFocusTab: (NavTab) -> Unit = {},
    onDown: () -> Unit = { onSelect(selected) },
) {
    val centerTabs = remember(tabs) { tabs.filterNot { it == NavTab.SEARCH } }
    val showSearch = NavTab.SEARCH in tabs
    val showProfile = profileInitial != null
    val profileRequester = remember { FocusRequester() }
    val tabRequesters = remember(centerTabs) { centerTabs.associateWith { FocusRequester() } }
    val searchRequester = remember { FocusRequester() }
    val settingsRequester = remember { FocusRequester() }
    val itemRequesters = remember(showProfile, centerTabs, showSearch, showSettings, selected, selectedRequester) {
        buildList {
            if (showProfile) add(profileRequester)
            centerTabs.forEach { tab ->
                add(if (tab == selected) selectedRequester else tabRequesters.getValue(tab))
            }
            if (showSearch) {
                add(if (selected == NavTab.SEARCH) selectedRequester else searchRequester)
            }
            if (showSettings) add(settingsRequester)
        }
    }
    var cursor = 0
    val profileIndex = if (showProfile) cursor++ else -1
    val firstTabIndex = cursor
    cursor += centerTabs.size
    val searchIndex = if (showSearch) cursor++ else -1
    val settingsIndex = if (showSettings) cursor else -1
    val ali = isAliTheme()
    val solidColor = AppColors.Background

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TopNavHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .then(
                when {
                    solidBackground && ali -> Modifier
                        .background(LeopardTiles.backgroundBrush)
                        .drawBehind {
                            val stripHeight = 3.dp.toPx()
                            drawRect(
                                brush = LeopardTiles.accentBrush,
                                topLeft = Offset(0f, size.height - stripHeight),
                                size = Size(size.width, stripHeight),
                            )
                        }
                    solidBackground -> Modifier.background(solidColor)
                    else -> Modifier
                },
            )
            .padding(horizontal = 32.dp, vertical = 10.dp)
            .onFocusChanged { onFocusChange(it.hasFocus) }
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Up) {
                        selectedRequester.requestFocus()
                    }
                }
                onExit = {
                    if (
                        requestedFocusDirection == FocusDirection.Left ||
                        requestedFocusDirection == FocusDirection.Right ||
                        requestedFocusDirection == FocusDirection.Up
                    ) {
                        cancelFocusChange()
                    }
                }
            }
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (profileInitial != null) {
            TopNavProfileButton(
                profileInitial = profileInitial,
                profileAvatar = profileAvatar,
                onClick = onProfile,
                onDown = onDown,
                leftRequester = itemRequesters.getOrNull(profileIndex - 1) ?: FocusRequester.Cancel,
                rightRequester = itemRequesters.getOrNull(profileIndex + 1) ?: FocusRequester.Cancel,
                focusable = focusable,
                modifier = Modifier.focusRequester(itemRequesters[profileIndex]),
            )
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .then(
                        if (solidBackground) {
                            Modifier
                        } else {
                            Modifier
                                .background(AppColors.PillScrim, AppShapes.Pill)
                                .then(if (ali) Modifier.border(1.5.dp, LeopardTiles.accentBrush, AppShapes.Pill) else Modifier)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        },
                    ),
            ) {
                centerTabs.forEachIndexed { idx, tab ->
                    val label = localizedStringResource(tab.labelResource)
                    val itemIdx = firstTabIndex + idx
                    TopNavTabPill(
                        label = label,
                        selected = tab == selected,
                        badgeCount = if (tab == NavTab.EPISODES) newEpisodeCount else 0,
                        onClick = { onSelect(tab) },
                        onDown = { onSelect(tab) },
                        onFocused = { onFocusTab(tab) },
                        leftRequester = itemRequesters.getOrNull(itemIdx - 1) ?: FocusRequester.Cancel,
                        rightRequester = itemRequesters.getOrNull(itemIdx + 1) ?: FocusRequester.Cancel,
                        focusable = focusable,
                        modifier = Modifier.focusRequester(itemRequesters[itemIdx]),
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showSearch) {
                TopNavIconButton(
                    icon = LineIcons.Search,
                    contentDescription = localizedStringResource(StringsR.string.common_search),
                    selected = selected == NavTab.SEARCH,
                    solidBackground = solidBackground,
                    onClick = { onSelect(NavTab.SEARCH) },
                    onDown = { onSelect(NavTab.SEARCH) },
                    onFocused = { onFocusTab(NavTab.SEARCH) },
                    leftRequester = itemRequesters.getOrNull(searchIndex - 1) ?: FocusRequester.Cancel,
                    rightRequester = itemRequesters.getOrNull(searchIndex + 1) ?: FocusRequester.Cancel,
                    contentRequester = contentRequester,
                    focusable = focusable,
                    modifier = Modifier.focusRequester(itemRequesters[searchIndex]),
                )
            }
            if (showSettings) {
                TopNavIconButton(
                    icon = LineIcons.Settings,
                    contentDescription = localizedStringResource(StringsR.string.common_settings),
                    selected = false,
                    solidBackground = solidBackground,
                    onClick = onSettings,
                    onDown = onDown,
                    leftRequester = itemRequesters.getOrNull(settingsIndex - 1) ?: FocusRequester.Cancel,
                    rightRequester = itemRequesters.getOrNull(settingsIndex + 1) ?: FocusRequester.Cancel,
                    contentRequester = contentRequester,
                    focusable = focusable,
                    modifier = Modifier.focusRequester(itemRequesters[settingsIndex]),
                )
            }
        }
    }
}

@Composable
private fun TopNavProfileButton(
    profileInitial: String,
    profileAvatar: Int,
    onClick: () -> Unit,
    onDown: () -> Unit,
    leftRequester: FocusRequester,
    rightRequester: FocusRequester,
    focusable: Boolean,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(38.dp)
            .background(
                if (focused) AppColors.Accent else Color.Transparent,
                CircleShape,
            )
            .leopardFocusBorder(focused, CircleShape, defaultWidth = 0.dp, aliWidth = 2.dp)
            .focusProperties {
                canFocus = focusable
                left = leftRequester
                right = rightRequester
                up = FocusRequester.Cancel
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    onDown()
                    true
                } else {
                    false
                }
            }
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(onClick = onClick),
    ) {
        ProfileAvatar(
            initial = profileInitial,
            avatar = profileAvatar,
            size = 28.dp,
            shape = CircleShape,
        )
    }
}

@Composable
private fun TopNavTabPill(
    label: String,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    onDown: () -> Unit,
    onFocused: () -> Unit = {},
    leftRequester: FocusRequester = FocusRequester.Default,
    rightRequester: FocusRequester = FocusRequester.Default,
    focusable: Boolean,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val ali = isAliTheme()
    val highlightColor = AppColors.Highlight
    val accentColor = AppColors.Accent
    val onAccentColor = AppColors.OnAccent
    val background = when {
        focused -> accentColor
        selected -> AppColors.ControlSelected
        else -> Color.Transparent
    }
    val tint = when {
        focused -> onAccentColor
        selected -> AppColors.TextPrimary
        else -> AppColors.TextPrimary.copy(alpha = 0.72f)
    }
    val showIndicator = selected && !focused
    Row(
        modifier = modifier
            .height(38.dp)
            .background(background, AppShapes.Pill)
            .leopardFocusBorder(focused, AppShapes.Pill, defaultWidth = 0.dp, aliWidth = 2.dp)
            .drawBehind {
                if (showIndicator) {
                    val width = IndicatorWidth.toPx()
                    val height = IndicatorHeight.toPx()
                    if (ali) {
                        drawRoundRect(
                            brush = LeopardTiles.accentBrush,
                            topLeft = Offset((size.width - width) / 2f, size.height - height - 2.dp.toPx()),
                            size = Size(width, height),
                            cornerRadius = CornerRadius(height / 2f),
                        )
                    } else {
                        drawRoundRect(
                            color = highlightColor,
                            topLeft = Offset((size.width - width) / 2f, size.height - height - 2.dp.toPx()),
                            size = Size(width, height),
                            cornerRadius = CornerRadius(height / 2f),
                        )
                    }
                }
            }
            .focusProperties {
                canFocus = focusable
                left = leftRequester
                right = rightRequester
                up = FocusRequester.Cancel
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    onDown()
                    true
                } else {
                    false
                }
            }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tvClickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            softWrap = false,
        )
        if (badgeCount > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                color = if (focused) accentColor else AppColors.Background,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .background(if (focused) onAccentColor else highlightColor, AppShapes.Pill)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun TopNavIconButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    solidBackground: Boolean,
    onClick: () -> Unit,
    contentRequester: FocusRequester,
    focusable: Boolean,
    modifier: Modifier = Modifier,
    onDown: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    leftRequester: FocusRequester = FocusRequester.Default,
    rightRequester: FocusRequester = FocusRequester.Default,
) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> AppColors.Accent
        selected -> AppColors.ControlSelected
        solidBackground -> AppColors.ControlIdle
        else -> AppColors.PillScrim
    }
    val tint = when {
        focused -> AppColors.OnAccent
        selected -> AppColors.TextPrimary
        else -> AppColors.TextPrimary.copy(alpha = 0.8f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(38.dp)
            .background(background, CircleShape)
            .leopardFocusBorder(focused, CircleShape, defaultWidth = 0.dp, aliWidth = 2.dp)
            .focusProperties {
                canFocus = focusable
                left = leftRequester
                right = rightRequester
                up = FocusRequester.Cancel
                if (onDown == null) down = contentRequester
            }
            .then(
                if (onDown != null) {
                    Modifier.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                            onDown()
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    Modifier
                },
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tvClickable(onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

private val IndicatorWidth = 18.dp
private val IndicatorHeight = 2.5.dp
