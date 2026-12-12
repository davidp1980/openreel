package com.shieldstream.tv.minigames.orangewar

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldstream.tv.model.AppLanguage
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun OrangeWarScreen(
    onBack: () -> Unit,
    viewModel: OrangeWarViewModel = hiltViewModel(),
) {
    val highScore by viewModel.highScore.collectAsStateWithLifecycle()
    val latestHighScore by rememberUpdatedState(highScore)
    val latestOnBack by rememberUpdatedState(onBack)

    val texts = remember(Lang.current) {
        if (Lang.current == AppLanguage.ES) OrangeWarTexts.spanish() else OrangeWarTexts.english()
    }

    val sprites = remember { OrangeWarSprites() }
    val renderer = remember(sprites) { OrangeWarRenderer(sprites) }
    val audio = remember { OrangeWarAudio() }
    val inputState = remember { OrangeWarInputState() }
    val engine = remember(texts) {
        OrangeWarEngine(
            sfx = audio,
            throwPopupText = texts.throwItPopup,
            ouchPopupText = texts.ouchPopup,
            onToggleMute = { audio.muted = !audio.muted },
            onMatchOver = { outcome -> viewModel.recordMatchScore(outcome.recordableScore) },
            onExitGame = { latestOnBack() },
        )
    }

    val focusRequester = remember { FocusRequester() }
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var frameTick by remember { mutableIntStateOf(0) }
    var currentImage by remember { mutableIntStateOf(0) }

    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    DisposableEffect(audio, lifecycleOwner) {
        audio.start()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    inputState.clear()
                    engine.pauseIfPlaying()
                    audio.pause()
                }
                Lifecycle.Event.ON_RESUME -> audio.resume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audio.release()
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocusWithRetry()
    }

    LaunchedEffect(engine, renderer) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 1f / 60f else min(0.033f, (now - lastNanos) / 1_000_000_000f)
                lastNanos = now
                val frameInput = inputState.consumeFrameInput(engine.mode)
                engine.update(dt, frameInput)
                currentImage = frameTick
                frameTick++
            }
        }
    }

    BackHandler(enabled = true) {
        inputState.queueBackTap()
    }

    val displayedBitmap = remember(frameTick, latestHighScore) {
        renderer.render(
            engine = engine,
            texts = texts,
            highScore = latestHighScore,
            muted = audio.muted,
            bufferIndex = currentImage,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event -> inputState.onKeyEvent(event) },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val aspect = OrangeWarEngine.W / OrangeWarEngine.H
            val targetW: Int
            val targetH: Int
            if (size.width / size.height >= aspect) {
                targetH = size.height.roundToInt().coerceAtLeast(1)
                targetW = (targetH * aspect).roundToInt().coerceAtLeast(1)
            } else {
                targetW = size.width.roundToInt().coerceAtLeast(1)
                targetH = (targetW / aspect).roundToInt().coerceAtLeast(1)
            }
            val offsetX = ((size.width - targetW) / 2f).roundToInt()
            val offsetY = ((size.height - targetH) / 2f).roundToInt()

            drawImage(
                image = displayedBitmap,
                dstOffset = IntOffset(offsetX, offsetY),
                dstSize = IntSize(targetW, targetH),
                filterQuality = FilterQuality.None,
            )
        }
    }
}

private class OrangeWarInputState {
    private val heldKeys = mutableSetOf<Pair<Int, Int>>()
    private val tapKeys = mutableListOf<Pair<Int, Int>>()
    private var queuedBackTap = false
    private var primaryGamepadDeviceId: Int? = null
    private var secondaryGamepadDeviceId: Int? = null

    fun clear() {
        heldKeys.clear()
        tapKeys.clear()
        queuedBackTap = false
    }

    fun queueBackTap() {
        queuedBackTap = true
    }

    fun onKeyEvent(event: KeyEvent): Boolean {
        val native = event.nativeKeyEvent
        val code = native.keyCode
        val deviceId = native.deviceId
        if (!isHandledKey(code)) return false

        when (event.type) {
            KeyEventType.KeyDown -> {
                heldKeys += deviceId to code
                if (native.repeatCount == 0) {
                    tapKeys += deviceId to code
                }
                registerGamepadDevice(deviceId, code)
            }
            KeyEventType.KeyUp -> {
                heldKeys.removeAll { it.first == deviceId && it.second == code }
            }
        }
        return true
    }

    private fun registerGamepadDevice(deviceId: Int, code: Int) {
        if (code in WASD_AND_SPACE) return
        val first = primaryGamepadDeviceId
        if (first == null) {
            primaryGamepadDeviceId = deviceId
        } else if (first != deviceId && secondaryGamepadDeviceId == null) {
            secondaryGamepadDeviceId = deviceId
        }
    }

    fun consumeFrameInput(mode: GameMode): FrameInput {
        val taps = tapKeys.toList()
        tapKeys.clear()
        val hadBackTap = queuedBackTap
        queuedBackTap = false

        val twoPlayers = mode == GameMode.TWO_PLAYERS
        val p2Dev = secondaryGamepadDeviceId

        val anyUpTap = taps.any { (_, c) ->
            c == AndroidKeyEvent.KEYCODE_DPAD_UP || c == AndroidKeyEvent.KEYCODE_W
        }
        val anyDownTap = taps.any { (_, c) ->
            c == AndroidKeyEvent.KEYCODE_DPAD_DOWN || c == AndroidKeyEvent.KEYCODE_S
        }
        val confirmTap = taps.any { (_, c) ->
            c == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                c == AndroidKeyEvent.KEYCODE_ENTER ||
                c == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
                c == AndroidKeyEvent.KEYCODE_SPACE ||
                c == AndroidKeyEvent.KEYCODE_BUTTON_A
        }
        val pauseTap = taps.any { (_, c) ->
            c == AndroidKeyEvent.KEYCODE_P ||
                c == AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                c == AndroidKeyEvent.KEYCODE_BUTTON_START
        }
        val backTap = hadBackTap || taps.any { (_, c) ->
            c == AndroidKeyEvent.KEYCODE_BACK || c == AndroidKeyEvent.KEYCODE_ESCAPE
        }
        val muteTap = taps.any { (_, c) -> c == AndroidKeyEvent.KEYCODE_M }
        val quick1P = taps.any { (_, c) -> c == AndroidKeyEvent.KEYCODE_1 }
        val quick2P = taps.any { (_, c) -> c == AndroidKeyEvent.KEYCODE_2 }

        val p1Left = heldKeys.any { (dev, c) ->
            c == AndroidKeyEvent.KEYCODE_A ||
                ((!twoPlayers || (p2Dev != null && dev != p2Dev)) && c == AndroidKeyEvent.KEYCODE_DPAD_LEFT)
        }
        val p1Right = heldKeys.any { (dev, c) ->
            c == AndroidKeyEvent.KEYCODE_D ||
                ((!twoPlayers || (p2Dev != null && dev != p2Dev)) && c == AndroidKeyEvent.KEYCODE_DPAD_RIGHT)
        }
        val p1Throw = taps.any { (dev, c) ->
            c == AndroidKeyEvent.KEYCODE_W ||
                c == AndroidKeyEvent.KEYCODE_S ||
                c == AndroidKeyEvent.KEYCODE_SPACE ||
                ((!twoPlayers || (p2Dev != null && dev != p2Dev)) && c in ACTION_OR_UP_KEYS)
        }

        val p2Left = twoPlayers && heldKeys.any { (dev, c) ->
            (p2Dev == null || dev == p2Dev) && c == AndroidKeyEvent.KEYCODE_DPAD_LEFT
        }
        val p2Right = twoPlayers && heldKeys.any { (dev, c) ->
            (p2Dev == null || dev == p2Dev) && c == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
        }
        val p2Throw = twoPlayers && taps.any { (dev, c) ->
            (p2Dev == null || dev == p2Dev) && c in ACTION_OR_UP_KEYS
        }

        return FrameInput(
            p1 = PlayerControl(left = p1Left, right = p1Right, throwTap = p1Throw),
            p2 = PlayerControl(left = p2Left, right = p2Right, throwTap = p2Throw),
            menuUpTap = anyUpTap,
            menuDownTap = anyDownTap,
            confirmTap = confirmTap,
            pauseTap = pauseTap,
            backTap = backTap,
            muteTap = muteTap,
            quick1P = quick1P,
            quick2P = quick2P,
        )
    }

    private fun isHandledKey(code: Int): Boolean =
        code in MOVEMENT_AND_ACTION_KEYS ||
            code == AndroidKeyEvent.KEYCODE_BACK ||
            code == AndroidKeyEvent.KEYCODE_ESCAPE ||
            code == AndroidKeyEvent.KEYCODE_P ||
            code == AndroidKeyEvent.KEYCODE_M ||
            code == AndroidKeyEvent.KEYCODE_1 ||
            code == AndroidKeyEvent.KEYCODE_2 ||
            code == AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
            code == AndroidKeyEvent.KEYCODE_BUTTON_START

    private companion object {
        val WASD_AND_SPACE = setOf(
            AndroidKeyEvent.KEYCODE_A,
            AndroidKeyEvent.KEYCODE_D,
            AndroidKeyEvent.KEYCODE_W,
            AndroidKeyEvent.KEYCODE_S,
            AndroidKeyEvent.KEYCODE_SPACE,
        )
        val ACTION_OR_UP_KEYS = setOf(
            AndroidKeyEvent.KEYCODE_DPAD_UP,
            AndroidKeyEvent.KEYCODE_DPAD_DOWN,
            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
            AndroidKeyEvent.KEYCODE_ENTER,
            AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
            AndroidKeyEvent.KEYCODE_NUMPAD_0,
            AndroidKeyEvent.KEYCODE_BUTTON_A,
        )
        val MOVEMENT_AND_ACTION_KEYS = WASD_AND_SPACE + ACTION_OR_UP_KEYS + setOf(
            AndroidKeyEvent.KEYCODE_DPAD_LEFT,
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
        )
    }
}
