package com.shieldstream.tv.home

import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes
import com.shieldstream.tv.ui.theme.leopardFocusBorder
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.ui.component.ActionMenuDialog
import com.shieldstream.tv.ui.component.ActionMenuItem
import com.shieldstream.tv.ui.component.AppIcons
import com.shieldstream.tv.ui.component.LineIcons
import com.shieldstream.tv.ui.component.PosterCard
import com.shieldstream.tv.ui.component.StatusPill
import com.shieldstream.tv.ui.component.tvClickable
import kotlinx.coroutines.delay

@Composable
fun MyListScreen(
    onItemClick: (CatalogItem) -> Unit,
    preferNavFocus: Boolean = false,
    onExitTop: () -> Unit = {},
    viewModel: MyListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val firstChipRequester = remember { FocusRequester() }
    val clearHistoryRequester = remember { FocusRequester() }
    val cardRequester = remember { FocusRequester() }
    var lastCardKey by rememberSaveable { mutableStateOf<String?>(null) }
    var lastFocusInGrid by rememberSaveable { mutableStateOf(false) }
    var cardToRestore by remember { mutableStateOf<String?>(null) }
    var restoreClearChipTick by remember { mutableIntStateOf(0) }
    var menuItem by remember { mutableStateOf<CatalogItem?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    LaunchedEffect(state is MyListUiState.Content) {
        if (preferNavFocus || state !is MyListUiState.Content || lastCardKey == null) return@LaunchedEffect
        withFrameNanos { }
        repeat(4) {
            if (runCatching { cardRequester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(60)
        }
    }
    LaunchedEffect(cardToRestore) {
        if (cardToRestore == null) return@LaunchedEffect
        withFrameNanos { }
        repeat(4) {
            if (runCatching { cardRequester.requestFocus() }.isSuccess) {
                cardToRestore = null
                return@LaunchedEffect
            }
            delay(60)
        }
        cardToRestore = null
    }
    LaunchedEffect(restoreClearChipTick) {
        if (restoreClearChipTick > 0) {
            withFrameNanos { }
            runCatching { clearHistoryRequester.requestFocus() }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusProperties {
                onEnter = {
                    val preferChips = requestedFocusDirection == FocusDirection.Down ||
                        requestedFocusDirection == FocusDirection.Enter
                    val focusedCard = !preferChips && lastFocusInGrid && lastCardKey != null &&
                        runCatching { cardRequester.requestFocus() }.getOrDefault(false)
                    if (!focusedCard) runCatching { firstChipRequester.requestFocus() }
                }
            }
            .focusGroup(),
    ) {
        Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 36.dp, top = 24.dp)) {
        val currentSort = when (val s = state) {
            is MyListUiState.Content -> s.sort
            is MyListUiState.Empty -> s.sort
            MyListUiState.Loading -> MyListSort.RECENT
        }
        val hidingCompleted = when (val s = state) {
            is MyListUiState.Content -> s.hideCompleted
            is MyListUiState.Empty -> s.hideCompleted
            MyListUiState.Loading -> false
        }
        val current = when (val s = state) {
            is MyListUiState.Content -> s.filter
            is MyListUiState.Empty -> s.filter
            MyListUiState.Loading -> MyListFilter.ALL
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                localizedStringResource(StringsR.string.home_my_list),
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(Modifier.width(24.dp))
            listOf(
                MyListFilter.ALL to localizedStringResource(StringsR.string.home_all),
                MyListFilter.TV to localizedStringResource(StringsR.string.home_tv_shows),
                MyListFilter.MOVIES to localizedStringResource(StringsR.string.home_movies),
                MyListFilter.HISTORY to localizedStringResource(StringsR.string.home_history),
            ).forEachIndexed { index, (f, label) ->
                FilterChip(
                    label = label,
                    selected = f == current,
                    onClick = { viewModel.setFilter(f) },
                    onFocused = { lastFocusInGrid = false },
                    modifier = (if (index == 0) Modifier.focusRequester(firstChipRequester) else Modifier)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                                onExitTop()
                                true
                            } else {
                                false
                            }
                        },
                )
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.weight(1f))
            if (state is MyListUiState.Content) {
                Text(localizedStringResource(StringsR.string.home_hold_ok_to_remove), color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (current == MyListFilter.HISTORY) {
                val effectiveSort = if (currentSort == MyListSort.TITLE) MyListSort.TITLE else MyListSort.RECENT
                listOf(
                    MyListSort.RECENT to localizedStringResource(StringsR.string.home_recent),
                    MyListSort.TITLE to localizedStringResource(StringsR.string.home_a_z),
                ).forEach { (value, label) ->
                    FilterChip(
                        label = label,
                        selected = value == effectiveSort,
                        onClick = { viewModel.setSort(value) },
                        onFocused = { lastFocusInGrid = false },
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Spacer(Modifier.weight(1f))
                if (state is MyListUiState.Content) {
                    FilterChip(
                        label = localizedStringResource(StringsR.string.home_clear_history),
                        selected = false,
                        onClick = { confirmClearHistory = true },
                        onFocused = { lastFocusInGrid = false },
                        modifier = Modifier
                            .focusRequester(clearHistoryRequester)
                            .focusProperties { up = firstChipRequester },
                    )
                }
            } else {
                listOf(
                    MyListSort.NEW_FIRST to localizedStringResource(StringsR.string.home_new_first),
                    MyListSort.RECENT to localizedStringResource(StringsR.string.home_recent),
                    MyListSort.TITLE to localizedStringResource(StringsR.string.home_a_z),
                ).forEach { (value, label) ->
                    FilterChip(
                        label = label,
                        selected = value == currentSort,
                        onClick = { viewModel.setSort(value) },
                        onFocused = { lastFocusInGrid = false },
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Spacer(Modifier.weight(1f))
                FilterChip(
                    label = localizedStringResource(StringsR.string.home_hide_completed),
                    selected = hidingCompleted,
                    onClick = viewModel::toggleHideCompleted,
                    onFocused = { lastFocusInGrid = false },
                    modifier = Modifier.focusProperties { up = firstChipRequester },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        when (val s = state) {
            MyListUiState.Loading -> Text(localizedStringResource(StringsR.string.home_loading), color = Color.White.copy(alpha = 0.6f))
            is MyListUiState.Empty -> Text(
                when {
                    s.filter == MyListFilter.HISTORY -> localizedStringResource(StringsR.string.home_history_empty)
                    s.filter == MyListFilter.ALL -> localizedStringResource(StringsR.string.home_your_list_is_empty_add_movies_and)
                    s.hideCompleted -> localizedStringResource(StringsR.string.home_no_unfinished_shows_match_these_filters)
                    else -> localizedStringResource(StringsR.string.home_nothing_of_this_kind_in_your_list)
                },
                color = Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.titleMedium,
            )
            is MyListUiState.Content -> LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(s.items, key = { it.key }) { item ->
                    PosterCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onFocused = {
                            lastCardKey = item.key
                            lastFocusInGrid = true
                        },
                        onLongClick = { menuItem = item },
                        newEpisodeCount = if (s.filter == MyListFilter.HISTORY) 0 else s.newEpisodeCounts[item.key] ?: 0,
                        overlay = {
                            if (s.filter == MyListFilter.HISTORY) {
                                s.historyBadges[item.key]?.let { badge ->
                                    StatusPill(
                                        text = localizedStringResource(StringsR.string.home_history_episode_tag, badge.season, badge.episode),
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                                    )
                                }
                            }
                        },
                        width = 140.dp,
                        modifier = if (item.key == lastCardKey) Modifier.focusRequester(cardRequester) else Modifier,
                    )
                }
            }
        }
        }
        val activeFilter = when (val s = state) {
            is MyListUiState.Content -> s.filter
            is MyListUiState.Empty -> s.filter
            MyListUiState.Loading -> MyListFilter.ALL
        }
        menuItem?.let { item ->
            val removeLabel = if (activeFilter == MyListFilter.HISTORY) {
                localizedStringResource(StringsR.string.home_remove_from_history)
            } else {
                localizedStringResource(StringsR.string.home_remove)
            }
            MyListActions(
                item = item,
                removeLabel = removeLabel,
                onDetails = {
                    menuItem = null
                    onItemClick(item)
                },
                onRemove = {
                    val neighbour = (state as? MyListUiState.Content)?.items?.let { items ->
                        val index = items.indexOfFirst { it.key == item.key }
                        if (index < 0) null else items.getOrNull(index + 1) ?: items.getOrNull(index - 1)
                    }
                    lastCardKey = neighbour?.key
                    cardToRestore = neighbour?.key
                    menuItem = null
                    if (activeFilter == MyListFilter.HISTORY) {
                        viewModel.removeFromHistory(item)
                    } else {
                        viewModel.remove(item)
                    }
                    if (neighbour == null) {
                        runCatching { firstChipRequester.requestFocus() }
                    }
                },
                onCancel = {
                    cardToRestore = item.key
                    menuItem = null
                },
            )
        }
        if (confirmClearHistory) {
            val traktConnected = (state as? MyListUiState.Content)?.traktConnected == true
            val dismissClearConfirm: () -> Unit = {
                confirmClearHistory = false
                restoreClearChipTick++
            }
            ActionMenuDialog(
                title = localizedStringResource(
                    if (traktConnected) StringsR.string.home_clear_history_confirm_trakt_title else StringsR.string.home_clear_history_confirm_title,
                ),
                onDismiss = dismissClearConfirm,
                consumeOpeningKeyRelease = false,
                actions = listOf(
                    ActionMenuItem(localizedStringResource(StringsR.string.home_cancel), LineIcons.Close, dismissClearConfirm),
                    ActionMenuItem(localizedStringResource(StringsR.string.home_clear_history), LineIcons.Delete) {
                        confirmClearHistory = false
                        lastCardKey = null
                        viewModel.clearHistory()
                        runCatching { firstChipRequester.requestFocus() }
                    },
                ),
            )
        }
    }
}

@Composable
internal fun MyListActions(
    item: CatalogItem,
    removeLabel: String = localizedStringResource(StringsR.string.home_remove),
    onDetails: () -> Unit,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) = ActionMenuDialog(
    title = item.title,
    onDismiss = onCancel,
    consumeOpeningKeyRelease = true,
    actions = listOf(
        ActionMenuItem(localizedStringResource(StringsR.string.home_cancel), LineIcons.Close, onCancel),
        ActionMenuItem(localizedStringResource(StringsR.string.home_view_details), AppIcons.List, onDetails),
        ActionMenuItem(removeLabel, LineIcons.Delete, onRemove),
    ),
)

@Composable
private fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .background(
                when {
                    focused -> AppColors.Accent
                    selected -> AppColors.ControlSelected
                    else -> AppColors.ControlIdle
                },
                AppShapes.Pill,
            )
            .leopardFocusBorder(focused, AppShapes.Pill, defaultWidth = 0.dp, aliWidth = 2.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tvClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            color = if (focused) AppColors.OnAccent else AppColors.TextPrimary,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}
