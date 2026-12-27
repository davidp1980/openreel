package com.shieldstream.tv.home

import com.shieldstream.tv.ui.theme.themedScreenBackground
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.Category
import com.shieldstream.tv.model.ContinueInfo
import com.shieldstream.tv.model.Episode
import com.shieldstream.tv.model.HomeFilter
import com.shieldstream.tv.model.LiveChannelEntry
import androidx.hilt.navigation.compose.hiltViewModel
import com.shieldstream.tv.ui.component.NavTab
import com.shieldstream.tv.ui.component.TopNavBar
import com.shieldstream.tv.ui.component.TopNavHeight
import com.shieldstream.tv.ui.component.onBackKey
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.home.calendar.CalendarScreen

@Composable
fun MainScreen(
    onExit: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onContinue: (CatalogItem, ContinueInfo) -> Unit,
    onOpenNewEpisode: (CatalogItem, Episode) -> Unit,
    onUpNext: (CatalogItem, Episode) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayLive: (List<LiveChannelEntry>, Int) -> Unit = { _, _ -> },
    consumeLastLiveChannelKey: () -> String? = { null },
    profileInitial: String? = null,
    profileAvatar: Int = 0,
    kidsProfile: Boolean = false,
    onSwitchProfile: () -> Unit = {},
    minigamesContent: @Composable (preferNavFocus: Boolean, onExitTop: () -> Unit) -> Unit = { _, _ -> },
) {
    var savedTab by rememberSaveable { mutableStateOf(NavTab.HOME) }
    val tabs = availableNavTabs(kidsProfile)
    val tab = visibleNavTab(savedTab, kidsProfile)
    LaunchedEffect(savedTab, kidsProfile) {
        if (savedTab != tab) savedTab = tab
    }
    var category by rememberSaveable { mutableStateOf<Category?>(null) }
    var navFocused by remember { mutableStateOf(false) }
    var preferNavFocus by rememberSaveable { mutableStateOf(true) }
    var keepNavFocusOnTabChange by remember { mutableStateOf(false) }
    var enterContentTick by remember { mutableIntStateOf(0) }
    var restoreNavFocusTick by remember { mutableIntStateOf(0) }
    var homeTopNavVisible by remember { mutableStateOf(true) }
    var revealTopNav by remember { mutableStateOf(false) }
    var showExitConfirmation by remember { mutableStateOf(false) }
    val navRequester = remember { FocusRequester() }
    val contentRequester = remember { FocusRequester() }
    val filter = when (tab) {
        NavTab.TV -> HomeFilter.TV
        NavTab.MOVIES -> HomeFilter.MOVIES
        NavTab.DOCUMENTARIES -> HomeFilter.DOCUMENTARIES
        else -> HomeFilter.ALL
    }
    val episodeCenter: EpisodeCenterViewModel = hiltViewModel()
    val episodeState by episodeCenter.uiState.collectAsState()
    LaunchedEffect(tab) {
        homeTopNavVisible = true
        revealTopNav = false
        if (tab == NavTab.EPISODES) episodeCenter.activate()
        withFrameNanos { }
        if (navFocused) keepNavFocusOnTabChange = false
    }
    LaunchedEffect(Unit) {
        if (preferNavFocus) {
            navRequester.requestFocusWithRetry()
        }
    }
    val focusNav: () -> Unit = { runCatching { navRequester.requestFocus() } }
    val isBrowseTab = tab == NavTab.HOME || tab == NavTab.MOVIES || tab == NavTab.TV || tab == NavTab.DOCUMENTARIES
    val showTopNav = !isBrowseTab || homeTopNavVisible || navFocused || revealTopNav
    val focusOrRevealNav: () -> Unit = {
        preferNavFocus = true
        if (showTopNav) focusNav() else revealTopNav = true
    }
    LaunchedEffect(revealTopNav) { if (revealTopNav) navRequester.requestFocusWithRetry() }
    LaunchedEffect(restoreNavFocusTick) {
        if (restoreNavFocusTick > 0) {
            revealTopNav = true
            withFrameNanos { }
            navRequester.requestFocusWithRetry()
        }
    }
    LaunchedEffect(enterContentTick) {
        if (enterContentTick > 0 && !preferNavFocus) {
            withFrameNanos { }
            val entered = contentRequester.requestFocusWithRetry()
            if (!entered && navFocused) {
                preferNavFocus = true
            }
        }
    }

    val navFocusable = true
    val dismissExitDialog: () -> Unit = {
        showExitConfirmation = false
        preferNavFocus = true
        restoreNavFocusTick++
    }
    val handleMainBack: () -> Unit = {
        when (mainBackAction(category != null, showExitConfirmation, navFocused, navFocusable, tab)) {
            MainBackAction.DISMISS_EXIT_DIALOG -> dismissExitDialog()
            MainBackAction.CLOSE_CATEGORY -> category = null
            MainBackAction.FOCUS_NAV -> {
                preferNavFocus = true
                restoreNavFocusTick++
            }
            MainBackAction.RETURN_HOME_TAB -> {
                keepNavFocusOnTabChange = true
                preferNavFocus = true
                savedTab = NavTab.HOME
                restoreNavFocusTick++
            }
            MainBackAction.REQUEST_EXIT -> showExitConfirmation = true
        }
    }
    BackHandler(enabled = true) { handleMainBack() }

    val onEnterContent: (NavTab) -> Unit = { selected ->
        if (selected in tabs) {
            keepNavFocusOnTabChange = false
            preferNavFocus = false
            if (selected != tab) {
                savedTab = selected
            }
            enterContentTick++
        }
    }
    val onDownFromNav: () -> Unit = { onEnterContent(tab) }
    val onFocusTab: (NavTab) -> Unit = { focused ->
        if (focused in tabs && focused != tab) {
            keepNavFocusOnTabChange = true
            preferNavFocus = true
            savedTab = focused
        }
    }
    val newEpisodeCount = (episodeState as? EpisodeCenterUiState.Content)?.newEpisodeCount ?: 0
    val onNavFocusChange: (Boolean) -> Unit = { focused ->
        if (navFocused && !focused) revealTopNav = false
        navFocused = focused
        if (focused) {
            preferNavFocus = true
            keepNavFocusOnTabChange = false
        } else if (!keepNavFocusOnTabChange) {
            preferNavFocus = false
        }
    }

    val saveable = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize().themedScreenBackground()) {
        val openCategory = category
        if (openCategory != null) {
            CategoryScreen(
                category = openCategory,
                filter = filter,
                onItemClick = onOpenItem,
                onBack = { category = null },
            )
        } else {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = if (isBrowseTab) 0.dp else TopNavHeight)
                        .onBackKey(enabled = true) { focusOrRevealNav() }
                        .focusProperties {
                            this.onExit = {
                                if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
                                    cancelFocusChange()
                                }
                            }
                        }
                        .focusRequester(contentRequester)
                        .focusGroup(),
                ) {
                    if (isBrowseTab) {
                        saveable.SaveableStateProvider("tab_${tab.name}") {
                            HomeScreen(
                                filter = filter,
                                onItemClick = onOpenItem,
                                onContinueClick = onContinue,
                                onNewEpisodeClick = onOpenNewEpisode,
                                onUpNextClick = onUpNext,
                                onOpenCategory = { category = it },
                                onContentReady = episodeCenter::activate,
                                onInteractive = {},
                                navRequester = navRequester,
                                focusNav = { if (!navFocused) focusNav() },
                                preferNavFocus = preferNavFocus,
                                onNavFocusConsumed = {},
                                onTopNavVisibleChange = { homeTopNavVisible = it },
                                onBackToNav = focusOrRevealNav,
                            )
                        }
                    } else {
                        when (tab) {
                            NavTab.CALENDAR -> CalendarScreen(
                                onOpenEpisode = { onOpenNewEpisode(it.show, it.episode) },
                                onOpenRelease = { onOpenItem(it.item) },
                                preferNavFocus = preferNavFocus,
                                onExitTop = focusNav,
                            )
                            NavTab.SEARCH -> SearchScreen(
                                onItemClick = onOpenItem,
                                preferNavFocus = preferNavFocus,
                                onExitTop = focusNav,
                            )
                            NavTab.EPISODES -> EpisodeCenterScreen(
                                onOpenEpisode = onOpenNewEpisode,
                                preferNavFocus = preferNavFocus,
                                onExitTop = focusNav,
                                viewModel = episodeCenter,
                            )
                            NavTab.LIVE -> LiveTvScreen(
                                onPlayLive = onPlayLive,
                                consumeLastLiveChannelKey = consumeLastLiveChannelKey,
                                preferNavFocus = preferNavFocus,
                                onExitTop = focusNav,
                            )
                            NavTab.MINIGAMES -> minigamesContent(preferNavFocus, focusNav)
                            else -> saveable.SaveableStateProvider("tab_${tab.name}") {
                                MyListScreen(
                                    onItemClick = onOpenItem,
                                    preferNavFocus = preferNavFocus,
                                    onExitTop = focusNav,
                                )
                            }
                        }
                    }
                }
                if (showTopNav) {
                    TopNavBar(
                        selected = tab,
                        onSelect = onEnterContent,
                        onSettings = onOpenSettings,
                        selectedRequester = navRequester,
                        contentRequester = contentRequester,
                        focusable = navFocusable,
                        showSettings = !kidsProfile,
                        solidBackground = !isBrowseTab,
                        newEpisodeCount = newEpisodeCount,
                        tabs = tabs,
                        profileInitial = profileInitial,
                        profileAvatar = profileAvatar,
                        onProfile = onSwitchProfile,
                        onFocusChange = onNavFocusChange,
                        onFocusTab = onFocusTab,
                        onDown = onDownFromNav,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        }
        if (showExitConfirmation) {
            ExitConfirmationDialog(
                onDismiss = dismissExitDialog,
                onExit = onExit,
            )
        }
    }
}

internal enum class MainBackAction {
    DISMISS_EXIT_DIALOG,
    CLOSE_CATEGORY,
    FOCUS_NAV,
    RETURN_HOME_TAB,
    REQUEST_EXIT,
}

internal fun mainBackAction(
    categoryOpen: Boolean,
    showExitConfirmation: Boolean,
    navFocused: Boolean,
    navFocusable: Boolean,
    tab: NavTab,
): MainBackAction = when {
    showExitConfirmation -> MainBackAction.DISMISS_EXIT_DIALOG
    categoryOpen -> MainBackAction.CLOSE_CATEGORY
    !navFocused && navFocusable -> MainBackAction.FOCUS_NAV
    tab != NavTab.HOME -> MainBackAction.RETURN_HOME_TAB
    else -> MainBackAction.REQUEST_EXIT
}

internal fun availableNavTabs(kidsProfile: Boolean): List<NavTab> =
    if (kidsProfile) NavTab.entries.filterNot { it == NavTab.CALENDAR || it == NavTab.LIVE } else NavTab.entries

internal fun visibleNavTab(requested: NavTab, kidsProfile: Boolean): NavTab =
    requested.takeIf { it in availableNavTabs(kidsProfile) } ?: NavTab.HOME

internal fun shouldRequestExit(categoryOpen: Boolean, navFocused: Boolean): Boolean = !categoryOpen && navFocused
