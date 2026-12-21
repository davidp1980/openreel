package com.shieldstream.tv.player

import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.strings.rememberTexts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextOverflow
import com.shieldstream.tv.model.PlaybackAudioInfo
import com.shieldstream.tv.model.PlaybackVideoInfo
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.KeyEvent as AndroidKeyEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.shieldstream.tv.model.PlaybackBitrate
import com.shieldstream.tv.model.VideoFit
import com.shieldstream.tv.ui.component.AppIcons
import com.shieldstream.tv.ui.component.CardImage
import com.shieldstream.tv.ui.component.PlaybackMediaBadges
import com.shieldstream.tv.ui.component.onBackKey
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.ui.component.tvClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs


@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    onSleepTimerFinished: () -> Unit = onBack,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val player by viewModel.player.collectAsStateWithLifecycle()
    val videoInfo by viewModel.videoInfo.collectAsStateWithLifecycle()
    val audioInfo by viewModel.audioInfo.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val fileName by viewModel.fileName.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val externalSubs by viewModel.externalSubs.collectAsStateWithLifecycle()
    val activeExternal by viewModel.activeExternal.collectAsStateWithLifecycle()
    val subtitleTiming by viewModel.subtitleTiming.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val subtitleAppearance by viewModel.subtitleAppearance.collectAsStateWithLifecycle()
    val videoFit by viewModel.videoFit.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()
    val sleepTimerRemainingMinutes by viewModel.sleepTimerRemainingMinutes.collectAsStateWithLifecycle()
    val audioEnhancement by viewModel.audioEnhancement.collectAsStateWithLifecycle()
    val rawThumbnailsEnabled by viewModel.seekThumbnails.collectAsStateWithLifecycle()
    val liveChannelIndex by viewModel.liveChannelIndex.collectAsStateWithLifecycle()
    val liveChannels = viewModel.liveChannels
    val isLive = viewModel.isLive
    val canZap = viewModel.canZapLiveChannels
    val currentLiveChannel = liveChannels.getOrNull(liveChannelIndex)
    val channelBadge = if (canZap) {
        localizedStringResource(StringsR.string.player_live_channel_position, liveChannelIndex + 1, liveChannels.size)
    } else {
        null
    }
    val thumbnailsEnabled = !isLive && rawThumbnailsEnabled
    val nextUp by viewModel.nextUp.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val skipPrompt by viewModel.skipPrompt.collectAsStateWithLifecycle()
    val texts = rememberTexts()
    LaunchedEffect(Unit) { viewModel.goNext.collect { onBack() } }
    LaunchedEffect(Unit) { viewModel.backToSources.collect { onBack() } }
    LaunchedEffect(Unit) {
        viewModel.sleepTimerFinished.collect {
            delay(1_500)
            onSleepTimerFinished()
        }
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_500)
            viewModel.clearNotice()
        }
    }

    LaunchedEffect(Unit) { viewModel.start() }

    var tracksOpen by remember { mutableStateOf(false) }
    var syncOpen by remember { mutableStateOf(false) }
    var channelListOpen by remember { mutableStateOf(false) }
    var liveActionsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(activeExternal) { if (activeExternal == null) syncOpen = false }

    LaunchedEffect(externalSubs) {
        if (externalSubs is ExternalSubsState.Attached) {
            tracksOpen = false
            viewModel.resetExternalSubtitles()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onStart()
                Lifecycle.Event.ON_STOP -> viewModel.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onStop()
        }
    }

    val playback = rememberPlaybackState(player)
    var showBufferingIndicator by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player, playback.isBuffering) {
        if (playback.isBuffering) {
            delay(BUFFERING_INDICATOR_DELAY_MS)
            showBufferingIndicator = true
        } else {
            showBufferingIndicator = false
        }
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(seekFeedback) {
        if (seekFeedback != null) {
            delay(900)
            seekFeedback = null
        }
    }

    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var resumeAfterScrub by remember { mutableStateOf(false) }
    val scrubbing = scrubMs != null
    val mediaUri = remember(player, scrubbing) {
        player?.currentMediaItem?.localConfiguration?.uri
            ?.takeUnless { player?.videoFormat?.codecs?.let { c -> c.startsWith("dvhe.05") || c.startsWith("dvh1.05") } == true }
    }
    val pqHdr = remember(player, scrubbing) {
        player?.videoFormat?.let {
            it.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 || it.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION
        } ?: false
    }
    val thumbs = rememberSeekThumbnails(mediaUri, pqHdr, active = scrubbing && !isLive)

    var videoSize by remember(player) { mutableStateOf(player?.videoSize ?: VideoSize.UNKNOWN) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoSize = size
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    val frameIs16x9 = videoSize.width > 0 && videoSize.height > 0 &&
        abs(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height - 16f / 9f) < 0.03f
    val itemUri = player?.currentMediaItem?.localConfiguration?.uri
    var letterboxScale by remember(itemUri) { mutableStateOf<Float?>(null) }
    val wantsNoBars = !isLive && videoFit != VideoFit.FIT
    LaunchedEffect(itemUri, wantsNoBars, frameIs16x9, isLive) {
        val p = player
        if (isLive || !wantsNoBars || !frameIs16x9 || letterboxScale != null || itemUri == null || p == null) return@LaunchedEffect
        val format = p.videoFormat
        if (format?.codecs?.let { it.startsWith("dvhe.05") || it.startsWith("dvh1.05") } == true) {
            letterboxScale = 1f
            return@LaunchedEffect
        }
        val duration = snapshotFlow { playback.durationMs }.first { it > 0 }
        delay(1_500)
        val pq = format?.let {
            it.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 || it.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION
        } ?: false
        letterboxScale = LetterboxDetector.measureScale(context, itemUri, pq, duration)
    }
    val barScale = if (!isLive && frameIs16x9) letterboxScale ?: 1f else 1f
    LaunchedEffect(player) { scrubMs = null }

    val focusRequester = remember { FocusRequester() }

    fun showControls() {
        controlsVisible = true
        interactions++
    }

    LaunchedEffect(liveChannelIndex) {
        if (canZap) {
            liveActionsOpen = false
            tracksOpen = false
            showControls()
        }
    }

    LaunchedEffect(controlsVisible, interactions, playback.isPlaying, liveActionsOpen, channelListOpen, tracksOpen) {
        if (controlsVisible && playback.isPlaying && !channelListOpen && !tracksOpen) {
            delay(if (liveActionsOpen) LIVE_ACTIONS_HIDE_MS else CONTROLS_HIDE_MS)
            controlsVisible = false
            liveActionsOpen = false
        }
    }

    LaunchedEffect(tracksOpen, channelListOpen, liveActionsOpen) {
        if (!tracksOpen && !channelListOpen && !liveActionsOpen) {
            focusRequester.requestFocusWithRetry()
        }
    }

    val skipTarget = (skipPrompt as? SkipPromptUiState.Showing)?.targetMs
    var skipExpired by remember { mutableStateOf(false) }
    LaunchedEffect(skipTarget) {
        skipExpired = false
        if (skipTarget != null) {
            delay(SKIP_VISIBLE_MS)
            skipExpired = true
        }
    }
    val skipVisible = skipPrompt is SkipPromptUiState.Showing && (!skipExpired || controlsVisible) &&
        nextUp !is NextUpUiState.Showing

    fun handleKey(event: KeyEvent): Boolean {
        val confirmationKey = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
        if (event.type == KeyEventType.KeyUp) {
            if (confirmationKey && canZap && !tracksOpen && !syncOpen && !channelListOpen && !liveActionsOpen) {
                if (state is PlayerUiState.Error) {
                    channelListOpen = true
                } else if (player != null) {
                    liveActionsOpen = true
                    showControls()
                }
                return true
            }
            return false
        }
        if (event.type != KeyEventType.KeyDown) return false
        if (event.key == Key.MediaStop) {
            if (event.nativeKeyEvent.repeatCount == 0) onBack()
            return true
        }
        fun seekDirectly(targetPlayer: ExoPlayer, stepMs: Long) {
            val duration = targetPlayer.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
            targetPlayer.seekTo((targetPlayer.currentPosition + stepMs).coerceIn(0L, duration))
            seekFeedback = if (stepMs < 0) "« ${-stepMs / 1000} s" else "${stepMs / 1000} s »"
            showControls()
        }
        val keyCode = event.nativeKeyEvent.keyCode
        if (canZap && !tracksOpen && !syncOpen) {
            when (keyCode) {
                AndroidKeyEvent.KEYCODE_CHANNEL_UP, AndroidKeyEvent.KEYCODE_PAGE_UP -> {
                    channelListOpen = false
                    liveActionsOpen = false
                    viewModel.zapLiveChannel(+1)
                    showControls()
                    return true
                }
                AndroidKeyEvent.KEYCODE_CHANNEL_DOWN, AndroidKeyEvent.KEYCODE_PAGE_DOWN -> {
                    channelListOpen = false
                    liveActionsOpen = false
                    viewModel.zapLiveChannel(-1)
                    showControls()
                    return true
                }
                AndroidKeyEvent.KEYCODE_GUIDE -> {
                    if (event.nativeKeyEvent.repeatCount == 0) {
                        liveActionsOpen = false
                        controlsVisible = false
                        channelListOpen = !channelListOpen
                    }
                    return true
                }
            }
        }
        if (channelListOpen) {
            val p = player ?: return false
            return when (event.key) {
                Key.MediaPlayPause, Key.Spacebar -> {
                    if (p.isPlaying) p.pause() else p.play()
                    true
                }
                Key.MediaPlay -> { p.play(); true }
                Key.MediaPause -> { p.pause(); true }
                else -> false
            }
        }
        if (liveActionsOpen) {
            return when (event.key) {
                Key.DirectionUp -> {
                    liveActionsOpen = false
                    viewModel.zapLiveChannel(+1)
                    showControls()
                    true
                }
                Key.DirectionDown -> {
                    liveActionsOpen = false
                    viewModel.zapLiveChannel(-1)
                    showControls()
                    true
                }
                Key.Menu, Key.Captions -> if (player != null) {
                    liveActionsOpen = false
                    controlsVisible = false
                    tracksOpen = true
                    true
                } else false
                Key.MediaPlayPause, Key.Spacebar -> player?.let { p ->
                    if (p.isPlaying) p.pause() else p.play()
                    showControls()
                    true
                } ?: false
                Key.MediaPlay -> player?.let { p -> p.play(); showControls(); true } ?: false
                Key.MediaPause -> player?.let { p -> p.pause(); showControls(); true } ?: false
                Key.MediaRewind -> player?.let { p ->
                    if (p.isCurrentMediaItemSeekable) seekDirectly(p, -seekStepMs(event.nativeKeyEvent.repeatCount)) else showControls()
                    true
                } ?: false
                Key.MediaFastForward -> player?.let { p ->
                    if (p.isCurrentMediaItemSeekable) {
                        if (playback.isAtLiveEdge) {
                            p.seekToDefaultPosition()
                            showControls()
                        } else {
                            seekDirectly(p, seekStepMs(event.nativeKeyEvent.repeatCount))
                        }
                    } else {
                        showControls()
                    }
                    true
                } ?: false
                else -> false
            }
        }
        if (!tracksOpen && !syncOpen && canZap) {
            when (event.key) {
                Key.DirectionUp -> {
                    viewModel.zapLiveChannel(+1)
                    showControls()
                    return true
                }
                Key.DirectionDown -> {
                    viewModel.zapLiveChannel(-1)
                    showControls()
                    return true
                }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> return true
                Key.Menu, Key.Captions -> if (player != null) {
                    controlsVisible = false
                    tracksOpen = true
                    return true
                }
                Key.Info -> {
                    showControls()
                    return true
                }
                else -> Unit
            }
        }
        val p = player ?: return false

        if (tracksOpen || syncOpen) {
            return when (event.key) {
                Key.DirectionLeft -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(-SUBTITLE_FINE_STEP_MS)
                    true
                } else false
                Key.DirectionRight -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(SUBTITLE_FINE_STEP_MS)
                    true
                } else false
                Key.DirectionDown -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(-1_000)
                    true
                } else false
                Key.DirectionUp -> if (syncOpen) {
                    viewModel.adjustSubtitleOffset(1_000)
                    true
                } else false
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (syncOpen) {
                    viewModel.autoSyncNow()
                    true
                } else false
                Key.MediaPlayPause, Key.Spacebar -> {
                    if (p.isPlaying) p.pause() else p.play()
                    true
                }
                Key.MediaPlay -> { p.play(); true }
                Key.MediaPause -> { p.pause(); true }
                Key.MediaRewind -> { seekDirectly(p, -seekStepMs(event.nativeKeyEvent.repeatCount)); true }
                Key.MediaFastForward -> { seekDirectly(p, seekStepMs(event.nativeKeyEvent.repeatCount)); true }
                else -> false
            }
        }
        val okKey = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
        if (okKey && nextUp is NextUpUiState.Showing && scrubMs == null && !syncOpen) {
            viewModel.playNextNow()
            return true
        }
        if (okKey && skipVisible && scrubMs == null && !syncOpen) {
            viewModel.skipSegment()
            return true
        }
        fun scrub(deltaMs: Long) {
            val duration = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
            val from = scrubMs ?: run {
                resumeAfterScrub = p.isPlaying
                p.pause()
                p.currentPosition
            }
            val snapped = Math.round((from + deltaMs).toDouble() / THUMB_SLOT_MS) * THUMB_SLOT_MS
            scrubMs = snapped.coerceIn(0L, duration)
            showControls()
        }
        val target = scrubMs
        if (target != null) {
            when (event.key) {
                // OK / Play: saltar al punto elegido y seguir viendo.
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar, Key.MediaPlay -> {
                    p.seekTo(target)
                    p.play()
                    scrubMs = null
                    showControls()
                    return true
                }
                Key.DirectionUp, Key.DirectionDown, Key.MediaPause -> return true
                else -> Unit
            }
        }
        return when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar -> {
                if (p.isPlaying) p.pause() else p.play()
                showControls()
                true
            }
            Key.MediaPlay -> { p.play(); showControls(); true }
            Key.MediaPause -> { p.pause(); showControls(); true }
            Key.DirectionLeft, Key.MediaRewind -> {
                if (isLive || playback.isCurrentLive) {
                    if (p.isCurrentMediaItemSeekable) {
                        seekDirectly(p, -seekStepMs(event.nativeKeyEvent.repeatCount))
                    } else {
                        showControls()
                    }
                } else {
                    val step = seekStepMs(event.nativeKeyEvent.repeatCount)
                    if (thumbnailsEnabled) scrub(-step) else seekDirectly(p, -step)
                }
                true
            }
            Key.DirectionRight, Key.MediaFastForward -> {
                if (isLive || playback.isCurrentLive) {
                    if (p.isCurrentMediaItemSeekable) {
                        if (playback.isAtLiveEdge) {
                            p.seekToDefaultPosition()
                            showControls()
                        } else {
                            seekDirectly(p, seekStepMs(event.nativeKeyEvent.repeatCount))
                        }
                    } else {
                        showControls()
                    }
                } else {
                    val step = seekStepMs(event.nativeKeyEvent.repeatCount)
                    if (thumbnailsEnabled) scrub(step) else seekDirectly(p, step)
                }
                true
            }
            Key.DirectionDown, Key.Menu, Key.Captions -> {
                if (controlsVisible || event.key != Key.DirectionDown) {
                    controlsVisible = false
                    tracksOpen = true
                } else {
                    showControls()
                }
                true
            }
            Key.DirectionUp, Key.Info -> {
                if ((isLive || playback.isCurrentLive) && controlsVisible && !playback.isAtLiveEdge) {
                    p.seekToDefaultPosition()
                    p.play()
                }
                showControls()
                true
            }
            else -> false
        }
    }

    val handlePlayerBack: () -> Unit = {
        when (
            playerBackAction(
                scrubbing = scrubMs != null,
                channelListOpen = channelListOpen,
                tracksOpen = tracksOpen,
                syncOpen = syncOpen,
                liveActionsOpen = liveActionsOpen,
                nextUpShowing = nextUp is NextUpUiState.Showing,
                controlsVisible = controlsVisible,
                isLive = isLive || playback.isCurrentLive,
                isPlaying = playback.isPlaying,
                hasPlayer = player != null && state == PlayerUiState.Playing,
            )
        ) {
            PlayerBackAction.CANCEL_SCRUB -> {
                scrubMs = null
                if (resumeAfterScrub) player?.play()
                showControls()
            }
            PlayerBackAction.CLOSE_CHANNEL_LIST -> channelListOpen = false
            PlayerBackAction.CLOSE_TRACKS -> tracksOpen = false
            PlayerBackAction.CLOSE_SYNC -> syncOpen = false
            PlayerBackAction.CLOSE_LIVE_ACTIONS -> liveActionsOpen = false
            PlayerBackAction.DISMISS_NEXT_UP -> viewModel.dismissNextUp()
            PlayerBackAction.HIDE_CONTROLS -> controlsVisible = false
            PlayerBackAction.EXIT_PLAYER -> onBack()
        }
    }
    BackHandler(enabled = true, onBack = handlePlayerBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onBackKey(enabled = true, onBack = handlePlayerBack)
            .focusProperties { canFocus = !tracksOpen && !channelListOpen && !liveActionsOpen }
            .focusRequester(focusRequester)
            .onKeyEvent(::handleKey)
            .focusable(),
    ) {
        player?.let { exoPlayer ->
            val displayModeRequest = remember(exoPlayer, viewModel.earlyFrameRate) {
                viewModel.earlyFrameRate?.let { rate ->
                    context.findActivity()?.let { activity -> EarlyDisplayModeRequest(activity, rate) }
                }
            }
            LaunchedEffect(displayModeRequest, exoPlayer) {
                displayModeRequest?.applyAndWait()
                viewModel.onEarlyDisplayModeReady(exoPlayer)
            }
            DisposableEffect(displayModeRequest) {
                onDispose { displayModeRequest?.restore() }
            }
            val playerView = remember(exoPlayer) {
                PlayerView(context).apply {
                    useController = false
                    keepScreenOn = true
                    isFocusable = false
                }
            }
            DisposableEffect(playerView, exoPlayer) {
                val matcher = ContentFrameRateMatcher(
                    playerView = playerView,
                    player = exoPlayer,
                    enabled = viewModel.matchContentFrameRate,
                    initialFrameRate = viewModel.earlyFrameRate,
                )
                matcher.attach()
                onDispose { matcher.detach() }
            }
            DisposableEffect(exoPlayer) {
                val session = runCatching {
                    MediaSession.Builder(context, exoPlayer)
                        .setId("openreel-${System.identityHashCode(exoPlayer)}")
                        .build()
                }.onFailure { android.util.Log.w("Player", "MediaSession unavailable: ${it.message}") }.getOrNull()
                onDispose { session?.release() }
            }
            AndroidView(
                factory = { playerView },
                update = { view ->
                    view.player = exoPlayer
                    if (!isLive) {
                        view.resizeMode = when (videoFit) {
                            VideoFit.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            VideoFit.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            VideoFit.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        }
                        view.videoSurfaceView?.let { surface ->
                            val (sx, sy) = when (videoFit) {
                                VideoFit.FIT -> 1f to 1f
                                VideoFit.ZOOM -> barScale to barScale
                                VideoFit.STRETCH -> 1f to barScale
                            }
                            surface.scaleX = sx
                            surface.scaleY = sy
                        }
                    } else {
                        view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        view.videoSurfaceView?.let { surface ->
                            surface.scaleX = 1f
                            surface.scaleY = 1f
                        }
                    }
                    val evaluating = (externalSubs as? ExternalSubsState.Results)?.evaluating == true
                    view.placeSubtitles(fullScreen = subtitleAppearance.screenEdge)
                    view.subtitleView?.applySubtitleAppearance(subtitleAppearance)
                    view.subtitleView?.visibility = if (activeExternal != null || evaluating) View.GONE else View.VISIBLE
                },
                modifier = Modifier.fillMaxSize(),
            )
            activeExternal?.let { ExternalSubtitleOverlay(exoPlayer, it, subtitleTiming, subtitleAppearance) }
        }

        if (state == PlayerUiState.Playing) {
            AnimatedVisibility(visible = controlsVisible && !syncOpen && !channelListOpen, enter = fadeIn(), exit = fadeOut()) {
                var bitrateBps by remember(player) { mutableStateOf(viewModel.currentBitrateBps()) }
                LaunchedEffect(player) {
                    while (true) {
                        bitrateBps = viewModel.currentBitrateBps()
                        delay(BITRATE_POLL_MS)
                    }
                }
                ControlsOverlay(
                    title = title,
                    fileName = fileName,
                    channelBadge = channelBadge,
                    logoUrl = currentLiveChannel?.logoUrl,
                    videoInfo = videoInfo,
                    audioInfo = audioInfo,
                    bitrateLabel = bitrateBps?.let(PlaybackBitrate::format),
                    playback = playback,
                    scrubMs = scrubMs,
                    thumbs = thumbs,
                    thumbnailsEnabled = thumbnailsEnabled,
                    isLive = isLive,
                    canZap = canZap,
                    channelCount = liveChannels.size,
                    liveActionsOpen = liveActionsOpen,
                    onOpenChannels = {
                        liveActionsOpen = false
                        controlsVisible = false
                        channelListOpen = true
                    },
                    onOpenTracks = {
                        liveActionsOpen = false
                        controlsVisible = false
                        tracksOpen = true
                    },
                    onJumpToLive = {
                        player?.let { p ->
                            p.seekToDefaultPosition()
                            p.play()
                        }
                        liveActionsOpen = false
                        showControls()
                    },
                    onInteraction = ::showControls,
                )
            }
            seekFeedback?.let {
                Text(
                    text = it,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.55f), AppShapes.Control)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            if (showBufferingIndicator && scrubMs == null && seekFeedback == null && !tracksOpen && !channelListOpen) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                ) {
                    CircularProgressIndicator(
                        color = AppColors.Accent,
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }

        if (syncOpen && state == PlayerUiState.Playing) {
            SubtitleSyncBar(timing = subtitleTiming, status = syncStatus, modifier = Modifier.align(Alignment.TopCenter))
        }

        if (state == PlayerUiState.Playing && !syncOpen) {
            notice?.let {
                Text(
                    text = it,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 40.dp)
                        .clip(AppShapes.Pill)
                        .background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }

        if (tracksOpen && state == PlayerUiState.Playing) {
            player?.let {
                TracksPanel(
                    player = it,
                    external = externalSubs,
                    onSearchExternal = { lang -> viewModel.searchExternalSubtitles(lang) },
                    onPickExternal = { sub -> viewModel.downloadExternalSubtitle(sub) },
                    onCloseExternal = { viewModel.resetExternalSubtitles() },
                    externalLabel = activeExternal?.label,
                    syncDetail = syncStatus.describe(texts).ifBlank { subtitleTiming.describe(texts) },
                    appearance = subtitleAppearance,
                    onAppearanceChange = viewModel::setSubtitleAppearance,
                    onExternalOff = { viewModel.disableExternalSubtitle() },
                    onManualSubtitleSelection = viewModel::onManualSubtitleSelection,
                    onOpenSync = {
                        tracksOpen = false
                        syncOpen = true
                    },
                    allowExternalSubtitles = !isLive,
                    isLive = isLive,
                    videoFit = videoFit,
                    onCycleVideoFit = viewModel::cycleVideoFit,
                    playbackSpeed = playbackSpeed,
                    onCycleSpeed = viewModel::cyclePlaybackSpeed,
                    sleepTimer = sleepTimer,
                    sleepTimerRemainingMinutes = sleepTimerRemainingMinutes,
                    onCycleSleepTimer = viewModel::cycleSleepTimer,
                    audioEnhancement = audioEnhancement,
                    onCycleAudioEnhancement = viewModel::cycleAudioEnhancement,
                    onAudioSelected = viewModel::rememberAudioLanguage,
                    onSubtitleSelected = viewModel::rememberSubtitleLanguage,
                    onSubtitlesOff = viewModel::rememberSubtitlesOff,
                )
            }
        }

        val pillBottom by animateDpAsState(if (controlsVisible) 116.dp else 48.dp, label = "pillBottom")
        val pillModifier = Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = pillBottom)
        if (state == PlayerUiState.Playing && !tracksOpen) {
            (nextUp as? NextUpUiState.Showing)?.let { next ->
                val target = next.secondsLeft?.let { seconds ->
                    if (seconds <= NEXT_FILL_SECONDS) 1f - seconds / NEXT_FILL_SECONDS.toFloat() else 0f
                } ?: 0f
                val fill by animateFloatAsState(target, animationSpec = tween(500, easing = LinearEasing), label = "nextFill")
                PlayerPill(localizedStringResource(StringsR.string.player_next_episode), AppIcons.SkipNext, fill, pillModifier)
            }
            if (skipVisible) {
                (skipPrompt as? SkipPromptUiState.Showing)?.let { skip ->
                    PlayerPill(skip.label, AppIcons.FastForward, null, pillModifier)
                }
            }
        }

        when (val s = state) {
            is PlayerUiState.Resolving -> StatusOverlay(
                title = title,
                message = s.message,
                loading = true,
                isLive = isLive,
                canZap = canZap,
                channelBadge = channelBadge,
                logoUrl = currentLiveChannel?.logoUrl,
            )
            is PlayerUiState.Error -> StatusOverlay(
                title = title,
                message = s.message,
                loading = false,
                isLive = isLive,
                canZap = canZap,
                channelBadge = channelBadge,
                logoUrl = currentLiveChannel?.logoUrl,
            )
            PlayerUiState.Playing -> Unit
        }

        if (channelListOpen && canZap) {
            LiveChannelListOverlay(
                channels = liveChannels,
                currentIndex = liveChannelIndex,
                onSelect = { index ->
                    viewModel.selectLiveChannel(index, immediate = true)
                    channelListOpen = false
                    liveActionsOpen = false
                    controlsVisible = true
                },
                onClose = { channelListOpen = false },
            )
        }
    }
}

private const val NEXT_FILL_SECONDS = 10
private const val SKIP_VISIBLE_MS = 10_000L
private const val LIVE_EDGE_TOLERANCE_MS = 15_000L

internal enum class PlayerBackAction {
    CANCEL_SCRUB,
    CLOSE_CHANNEL_LIST,
    CLOSE_TRACKS,
    CLOSE_SYNC,
    CLOSE_LIVE_ACTIONS,
    DISMISS_NEXT_UP,
    HIDE_CONTROLS,
    EXIT_PLAYER,
}

internal fun playerBackAction(
    scrubbing: Boolean,
    channelListOpen: Boolean,
    tracksOpen: Boolean,
    syncOpen: Boolean,
    liveActionsOpen: Boolean,
    nextUpShowing: Boolean,
    controlsVisible: Boolean,
    isLive: Boolean,
    isPlaying: Boolean,
    hasPlayer: Boolean,
): PlayerBackAction = when {
    scrubbing -> PlayerBackAction.CANCEL_SCRUB
    channelListOpen -> PlayerBackAction.CLOSE_CHANNEL_LIST
    tracksOpen -> PlayerBackAction.CLOSE_TRACKS
    syncOpen -> PlayerBackAction.CLOSE_SYNC
    liveActionsOpen -> PlayerBackAction.CLOSE_LIVE_ACTIONS
    nextUpShowing -> PlayerBackAction.DISMISS_NEXT_UP
    controlsVisible && !isLive && isPlaying && hasPlayer -> PlayerBackAction.HIDE_CONTROLS
    else -> PlayerBackAction.EXIT_PLAYER
}
private const val CONTROLS_HIDE_MS = 4_000L
private const val LIVE_ACTIONS_HIDE_MS = 5_000L
private const val BUFFERING_INDICATOR_DELAY_MS = 400L
private const val BITRATE_POLL_MS = 1_000L
private const val SUBTITLE_FINE_STEP_MS = 50L

@Composable
private fun PlayerPill(text: String, icon: ImageVector, fill: Float?, modifier: Modifier = Modifier) {
    val shape = AppShapes.Pill
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.62f))
            .drawBehind {
                if (fill != null && fill > 0f) drawRect(Color.White.copy(alpha = 0.28f), size = size.copy(width = size.width * fill))
            }
            .border(1.5.dp, Color.White.copy(alpha = 0.9f), shape)
            .padding(start = 14.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
    }
}

private fun seekStepMs(repeatCount: Int): Long = when {
    repeatCount > 20 -> 60_000L
    repeatCount > 5 -> 30_000L
    else -> 10_000L
}

@Stable
private class PlaybackState {
    var isPlaying by mutableStateOf(false)
    var isBuffering by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var isCurrentLive by mutableStateOf(false)
    var isAtLiveEdge by mutableStateOf(true)
    var liveOffsetMs by mutableLongStateOf(0L)
}

@Composable
private fun rememberPlaybackState(player: ExoPlayer?): PlaybackState {
    val state = remember { PlaybackState() }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.isPlaying = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                state.isBuffering = playbackState == Player.STATE_BUFFERING
            }

        }
        player?.addListener(listener)
        state.isPlaying = player?.isPlaying == true
        state.isBuffering = player?.playbackState == Player.STATE_BUFFERING
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            player?.let {
                state.positionMs = it.currentPosition
                state.durationMs = it.duration.coerceAtLeast(0L)
                state.bufferedMs = it.bufferedPosition
                state.isCurrentLive = it.isCurrentMediaItemLive
                val offset = it.currentLiveOffset
                state.liveOffsetMs = offset.takeIf { o -> o != C.TIME_UNSET && o > 0L } ?: 0L
                state.isAtLiveEdge = !it.isCurrentMediaItemLive ||
                    offset == C.TIME_UNSET ||
                    offset in 0L..LIVE_EDGE_TOLERANCE_MS
            }
            delay(500)
        }
    }
    return state
}

@Composable
private fun LiveChannelIdentity(logoUrl: String?, channelBadge: String?) {
    if (logoUrl == null && channelBadge == null) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (logoUrl != null) {
            Box(
                modifier = Modifier
                    .background(AppColors.PillScrim, AppShapes.Badge)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                CardImage(
                    url = logoUrl,
                    contentDescription = null,
                    width = 44.dp,
                    height = 22.dp,
                    fit = true,
                    modifier = Modifier.size(44.dp, 22.dp),
                )
            }
        }
        if (channelBadge != null) {
            Text(
                text = channelBadge,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier
                    .background(AppColors.PillScrim, AppShapes.Pill)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ControlsOverlay(
    title: String,
    fileName: String?,
    channelBadge: String?,
    logoUrl: String?,
    videoInfo: PlaybackVideoInfo?,
    audioInfo: PlaybackAudioInfo?,
    bitrateLabel: String?,
    playback: PlaybackState,
    scrubMs: Long?,
    thumbs: SeekThumbnails?,
    thumbnailsEnabled: Boolean,
    isLive: Boolean,
    canZap: Boolean,
    channelCount: Int,
    liveActionsOpen: Boolean,
    onOpenChannels: () -> Unit,
    onOpenTracks: () -> Unit,
    onJumpToLive: () -> Unit,
    onInteraction: () -> Unit,
) {
    val liveMode = isLive || playback.isCurrentLive
    val shownMs = scrubMs ?: playback.positionMs
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent))),
        )
        Column(
            Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 28.dp, end = 48.dp),
        ) {
            if (logoUrl != null || channelBadge != null) {
                LiveChannelIdentity(logoUrl = logoUrl, channelBadge = channelBadge)
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!fileName.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = fileName,
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (videoInfo != null || audioInfo != null || bitrateLabel != null) {
                Spacer(Modifier.height(8.dp))
                PlaybackMediaBadges(info = videoInfo, audioInfo = audioInfo, bitrateLabel = bitrateLabel)
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = 32.dp),
        ) {
            if (!liveMode && scrubMs != null) {
                SeekThumbnailStrip(thumbs = thumbs, targetMs = scrubMs, durationMs = playback.durationMs)
                Spacer(Modifier.height(18.dp))
            }
            if (liveMode) {
                LiveSeekBar(playback)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (playback.isPlaying) AppIcons.Pause else AppIcons.Play,
                        contentDescription = if (playback.isPlaying) localizedStringResource(StringsR.string.player_pause) else localizedStringResource(StringsR.string.player_play),
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(
                                color = if (playback.isAtLiveEdge) AppColors.Alert else Color.White.copy(alpha = 0.45f),
                                shape = CircleShape,
                            ),
                    )
                    Spacer(Modifier.width(8.dp))
                    val liveLabel = localizedStringResource(StringsR.string.player_live_badge)
                    Text(
                        text = if (!playback.isAtLiveEdge && playback.liveOffsetMs > 0L) {
                            "$liveLabel · -${formatTime(playback.liveOffsetMs)}"
                        } else {
                            liveLabel
                        },
                        color = if (playback.isAtLiveEdge) Color.White else Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = when {
                            canZap -> localizedStringResource(StringsR.string.player_live_zap_hint)
                            !playback.isAtLiveEdge -> localizedStringResource(StringsR.string.player_live_behind_hint)
                            else -> localizedStringResource(StringsR.string.player_live_controls_hint)
                        },
                        color = Color.White.copy(alpha = 0.5f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (liveActionsOpen && canZap) {
                    Spacer(Modifier.height(14.dp))
                    LiveActionsBar(
                        isAtLiveEdge = playback.isAtLiveEdge,
                        channelCount = channelCount,
                        onOpenChannels = onOpenChannels,
                        onOpenTracks = onOpenTracks,
                        onJumpToLive = onJumpToLive,
                        onInteraction = onInteraction,
                    )
                }
            } else {
                SeekBar(playback, shownMs)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (playback.isPlaying) AppIcons.Pause else AppIcons.Play,
                        contentDescription = if (playback.isPlaying) localizedStringResource(StringsR.string.player_pause) else localizedStringResource(StringsR.string.player_play),
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = formatTime(shownMs),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = when {
                            scrubMs != null -> localizedStringResource(StringsR.string.player_ok_jump_here_back_return)
                            thumbnailsEnabled -> localizedStringResource(StringsR.string.player_ok_pause_seek_audio_subtitles)
                            else -> localizedStringResource(StringsR.string.player_ok_pause_10_s_audio_subtitles)
                        },
                        color = Color.White.copy(alpha = 0.5f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.width(24.dp))
                    Text(
                        text = if (playback.durationMs > 0) "-" + formatTime(playback.durationMs - shownMs) else "",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveSeekBar(playback: PlaybackState) {
    val fraction = when {
        playback.isAtLiveEdge -> 1f
        playback.durationMs > 0L -> (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
        else -> 1f
    }
    Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(AppShapes.Pill).background(Color.White.copy(alpha = 0.25f)))
        Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(AppShapes.Pill).background(AppColors.Accent))
    }
}

/**
 * Fraction of [durationMs] covered by [ms], or null while the duration is unknown (0 or less).
 * Without this guard an unknown duration made any position render as a full bar.
 */
internal fun seekFraction(ms: Long, durationMs: Long): Float? =
    if (durationMs > 0) (ms.toFloat() / durationMs).coerceIn(0f, 1f) else null

@Composable
private fun SeekBar(playback: PlaybackState, positionMs: Long) {
    val played = seekFraction(positionMs, playback.durationMs)
    val buffered = seekFraction(playback.bufferedMs, playback.durationMs)
    Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(AppShapes.Pill).background(Color.White.copy(alpha = 0.25f)))
        if (played != null && buffered != null) {
            Box(Modifier.fillMaxWidth(buffered).height(4.dp).clip(AppShapes.Pill).background(Color.White.copy(alpha = 0.45f)))
            Box(Modifier.fillMaxWidth(played).height(4.dp).clip(AppShapes.Pill).background(AppColors.Accent))
        }
    }
}

@Composable
private fun StatusOverlay(
    title: String,
    message: String,
    loading: Boolean,
    isLive: Boolean,
    canZap: Boolean = false,
    channelBadge: String? = null,
    logoUrl: String? = null,
) {
    Column(
        modifier = Modifier.fillMaxSize().background(AppColors.Background).padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (logoUrl != null || channelBadge != null) {
            LiveChannelIdentity(logoUrl = logoUrl, channelBadge = channelBadge)
            Spacer(Modifier.height(14.dp))
        }
        if (title.isNotBlank()) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
        }
        if (loading) {
            CircularProgressIndicator(color = AppColors.Accent, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
        }
        Text(
            text = message,
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 640.dp),
        )
        if (!loading) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = localizedStringResource(
                    when {
                        isLive && canZap -> StringsR.string.player_live_error_zap_hint
                        isLive -> StringsR.string.player_live_press_back_to_return
                        else -> StringsR.string.player_press_back_to_pick_another_source
                    },
                ),
                color = Color(0xFFB3B3B3),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

