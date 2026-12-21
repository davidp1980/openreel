package com.shieldstream.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.shieldstream.tv.details.DetailsScreen
import com.shieldstream.tv.details.PersonScreen
import com.shieldstream.tv.domain.EpisodeTarget
import com.shieldstream.tv.domain.SelectedContentHolder
import com.shieldstream.tv.home.MainScreen
import com.shieldstream.tv.minigames.MinigameHostScreen
import com.shieldstream.tv.minigames.MinigamesHubScreen
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.player.PlayerScreen
import com.shieldstream.tv.settings.AddonsScreen
import com.shieldstream.tv.settings.SettingsScreen
import com.shieldstream.tv.settings.SetupGateViewModel
import com.shieldstream.tv.settings.SetupScreen
import com.shieldstream.tv.settings.profiles.ProfileEditScreen
import com.shieldstream.tv.settings.profiles.ProfileEditViewModel
import com.shieldstream.tv.settings.profiles.ProfilePickerScreen
import com.shieldstream.tv.settings.profiles.ProfilesViewModel
import com.shieldstream.tv.settings.profiles.TraktConnectScreen
import com.shieldstream.tv.settings.phoneconfig.PhoneConfigMode
import com.shieldstream.tv.settings.phoneconfig.PhoneConfigScreen
import com.shieldstream.tv.settings.update.UpdatePrompt
import com.shieldstream.tv.ui.component.restartApp
import com.shieldstream.tv.watchnext.WatchNextNavigationViewModel
import com.shieldstream.tv.watchnext.WatchNextRequest
import kotlinx.coroutines.flow.StateFlow

@Composable
fun AppNavHost(
    holder: SelectedContentHolder,
    onExit: () -> Unit,
    watchNextRequest: StateFlow<WatchNextRequest?>,
    onWatchNextHandled: (WatchNextRequest) -> Unit,
    registerReturnToProfiles: (((Boolean) -> Unit)?) -> Unit = {},
) {
    val navController = rememberNavController()
    val gate: SetupGateViewModel = hiltViewModel()
    val watchNextNavigation: WatchNextNavigationViewModel = hiltViewModel()
    val start = remember { if (gate.needsSetup) "setup" else "profiles" }
    val request by watchNextRequest.collectAsState()
    val currentEntry by navController.currentBackStackEntryFlow.collectAsState(initial = null)

    LaunchedEffect(request?.requestedAtNs) {
        if (request != null && navController.currentDestination?.route in WATCH_NEXT_INTERRUPT_ROUTES) {
            navController.popBackStack("main", inclusive = false)
        }
    }

    LaunchedEffect(request, currentEntry?.destination?.route) {
        val pending = request ?: return@LaunchedEffect
        if (currentEntry?.destination?.route != "main") return@LaunchedEffect

        val resolved = watchNextNavigation.resolve(pending)
        if (resolved != null) {
            holder.selectItem(resolved.item, resolved.target, playImmediately = true)
            onWatchNextHandled(pending)
            navController.navigate("details") { launchSingleTop = true }
        } else {
            onWatchNextHandled(pending)
        }
    }
    val toMainFresh = {
        navController.navigate("main") { popUpTo(navController.graph.id) { inclusive = true } }
    }

    DisposableEffect(navController, holder) {
        val callback: (Boolean) -> Unit = { screenOff ->
            if (shouldReturnToProfiles(navController.currentDestination?.route, screenOff)) {
                holder.clear()
                navController.navigate("profiles") {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
        registerReturnToProfiles(callback)
        onDispose { registerReturnToProfiles(null) }
    }

    NavHost(navController = navController, startDestination = start) {
        composable("setup") { entry ->
            val toProfiles = {
                if (entry.isVisible()) {
                    navController.navigate("profiles") {
                        popUpTo("setup") { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            SetupScreen(
                onFinish = toProfiles,
                onExit = toProfiles,
                onOpenPhone = {
                    if (entry.isVisible()) navController.navigate("phone_setup") { launchSingleTop = true }
                },
            )
        }
        composable("profiles") { entry ->
            ProfilePickerScreen(
                onSelected = { if (entry.isVisible()) toMainFresh() },
                onEdit = { id -> if (entry.isVisible()) navController.navigate("profile_edit/$id") },
                onAdd = { if (entry.isVisible()) navController.navigate("profile_edit/${ProfileEditViewModel.NEW}") },
            )
            UpdatePrompt()
        }
        composable("profile_edit/{id}") { entry ->
            ProfileEditScreen(
                onDone = { if (entry.isVisible()) navController.popBackStack() },
                onConnectTrakt = { id -> if (entry.isVisible()) navController.navigate("trakt_connect/$id") },
            )
        }
        composable("trakt_connect/{id}") { entry ->
            TraktConnectScreen(onDone = { if (entry.isVisible()) navController.popBackStack() })
        }
        composable("setup_again") { entry ->
            SetupScreen(
                onFinish = { if (entry.isVisible()) navController.popBackStack() },
                onExit = { if (entry.isVisible()) navController.popBackStack() },
                onOpenPhone = {
                    if (entry.isVisible()) navController.navigate("phone_setup_again") { launchSingleTop = true }
                },
            )
        }
        composable("main") { entry ->
            val profiles: ProfilesViewModel = hiltViewModel()
            val active by profiles.active.collectAsState()
            MainScreen(
                onExit = onExit,
                profileInitial = active.initial,
                profileAvatar = active.avatar,
                kidsProfile = active.kids,
                onSwitchProfile = {
                    if (entry.isVisible()) navController.navigate("profiles") { launchSingleTop = true }
                },
                onOpenItem = { item ->
                    if (entry.isVisible()) {
                        holder.selectItem(item)
                        navController.navigate("details")
                    }
                },
                onContinue = { item, info ->
                    if (entry.isVisible()) {
                        val target = info.season?.let { season ->
                            info.episode?.let { episode -> EpisodeTarget(season, episode) }
                        }
                        holder.selectItem(item, target)
                        navController.navigate("details")
                    }
                },
                onOpenNewEpisode = { item, episode ->
                    if (entry.isVisible()) {
                        holder.selectItem(item, EpisodeTarget(episode.season, episode.number))
                        navController.navigate("details")
                    }
                },
                onUpNext = { item, episode ->
                    if (entry.isVisible()) {
                        holder.selectItem(
                            item,
                            EpisodeTarget(episode.season, episode.number),
                        )
                        navController.navigate("details")
                    }
                },
                onOpenSettings = {
                    if (entry.isVisible()) navController.navigate("settings") { launchSingleTop = true }
                },
                onPlayLive = { channels, index ->
                    val current = channels.getOrNull(index)
                    if (entry.isVisible() && current != null) {
                        holder.playQueue(
                            sources = current.sources,
                            label = current.displayTitle,
                            progressKey = null,
                            fromStart = true,
                            media = null,
                            next = null,
                            isLive = true,
                            liveChannels = channels,
                            liveChannelIndex = index,
                        )
                        navController.navigate("player") { launchSingleTop = true }
                    }
                },
                consumeLastLiveChannelKey = holder::consumeLastLiveChannelKey,
                minigamesContent = { preferNavFocus, onExitTop ->
                    MinigamesHubScreen(
                        onPlayGame = { gameId ->
                            if (entry.isVisible()) {
                                navController.navigate("minigame/$gameId") { launchSingleTop = true }
                            }
                        },
                        preferNavFocus = preferNavFocus,
                        onExitTop = onExitTop,
                    )
                },
            )
            UpdatePrompt()
        }
        composable("details") { entry ->
            val profiles: ProfilesViewModel = hiltViewModel()
            val active by profiles.active.collectAsState()
            DetailsScreen(
                onBack = { if (entry.isVisible()) navController.popBackStack() },
                onPlay = { if (entry.isVisible()) navController.navigate("player") { launchSingleTop = true } },
                onOpenActor = { personId ->
                    if (!active.kids && entry.isVisible()) navController.navigate("person/$personId")
                },
                onOpenItem = { item ->
                    if (!active.kids && entry.isVisible()) {
                        holder.selectItem(item)
                        navController.navigate("details")
                    }
                },
                kidsProfile = active.kids,
            )
        }
        composable("person/{personId}") { entry ->
            val personId = entry.arguments?.getString("personId")?.toIntOrNull() ?: return@composable
            PersonScreen(
                personId = personId,
                onBack = { if (entry.isVisible()) navController.popBackStack() },
                onOpenItem = { item ->
                    if (entry.isVisible()) {
                        holder.selectItem(item)
                        navController.navigate("details")
                    }
                },
            )
        }
        composable("player") { entry ->
            PlayerScreen(
                onBack = { if (entry.isVisible()) navController.popBackStack() },
                onSleepTimerFinished = {
                    if (entry.isVisible()) navController.popBackStack("main", inclusive = false)
                },
            )
        }
        composable("minigame/{gameId}") { entry ->
            val gameId = entry.arguments?.getString("gameId") ?: return@composable
            MinigameHostScreen(
                gameId = gameId,
                onBack = { if (entry.isVisible()) navController.popBackStack() },
            )
        }
        composable("settings") { entry ->
            SettingsScreen(
                onBack = { if (entry.isVisible()) navController.popBackStack() },
                onOpenSetup = {
                    if (entry.isVisible()) navController.navigate("setup_again") { launchSingleTop = true }
                },
                onOpenPhoneConfig = {
                    if (entry.isVisible()) navController.navigate("phone_config") { launchSingleTop = true }
                },
                onOpenAddons = {
                    if (entry.isVisible()) navController.navigate("addons") { launchSingleTop = true }
                },
            )
        }
        composable("addons") { entry ->
            AddonsScreen(onBack = { if (entry.isVisible()) navController.popBackStack() })
        }
        composable("phone_config") { entry ->
            PhoneConfigScreen(onDone = { if (entry.isVisible()) navController.popBackStack() })
        }
        composable("phone_setup") { entry ->
            val context = LocalContext.current
            PhoneConfigScreen(
                mode = PhoneConfigMode.SETUP,
                onDone = { if (entry.isVisible()) navController.popBackStack() },
                onFinishSetup = { language ->
                    if (language != Lang.current) {
                        restartApp(context)
                    } else {
                        navController.navigate("profiles") {
                            popUpTo("setup") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
            )
        }
        composable("phone_setup_again") { entry ->
            val context = LocalContext.current
            PhoneConfigScreen(
                mode = PhoneConfigMode.SETUP,
                onDone = { if (entry.isVisible()) navController.popBackStack() },
                onFinishSetup = { language ->
                    if (language != Lang.current) {
                        restartApp(context)
                    } else {
                        navController.popBackStack("settings", inclusive = false)
                    }
                },
            )
        }
    }
}

private val WATCH_NEXT_INTERRUPT_ROUTES = setOf("details", "person/{personId}", "player", "settings", "minigame/{gameId}")

private val PROFILE_RETURN_EXEMPT_ROUTES = setOf("setup", "phone_setup", "profiles")
private val CONTENT_RETURN_ROUTES = setOf("main", "details", "person/{personId}", "player", "minigame/{gameId}")

internal fun shouldReturnToProfiles(currentRoute: String?, screenOff: Boolean): Boolean {
    if (currentRoute == null || currentRoute in PROFILE_RETURN_EXEMPT_ROUTES) return false
    return screenOff || currentRoute in CONTENT_RETURN_ROUTES
}

private fun NavBackStackEntry.isVisible() = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
