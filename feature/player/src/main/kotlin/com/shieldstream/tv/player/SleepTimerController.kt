package com.shieldstream.tv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Options for the player's sleep timer. */
sealed interface SleepTimer {
    data object Off : SleepTimer
    data class Minutes(val minutes: Int) : SleepTimer
    data object EndOfEpisode : SleepTimer
}

/**
 * Manages the player sleep timer state and countdown. Calls [onFinished] when the timer
 * expires or when the current episode ends under [SleepTimer.EndOfEpisode].
 */
internal class SleepTimerController(
    private val scope: CoroutineScope,
    private val onFinished: () -> Unit,
) {
    private val _timer = MutableStateFlow<SleepTimer>(SleepTimer.Off)
    val timer: StateFlow<SleepTimer> = _timer.asStateFlow()

    /** Remaining minutes rounded up (null when no countdown is active). */
    private val _remainingMinutes = MutableStateFlow<Int?>(null)
    val remainingMinutes: StateFlow<Int?> = _remainingMinutes.asStateFlow()

    private var job: Job? = null

    val endsWithEpisode: Boolean get() = _timer.value == SleepTimer.EndOfEpisode

    /** Cycles Off -> 15 -> 30 -> 45 -> 60 -> 90 -> EndOfEpisode -> Off. */
    fun cycle() {
        val next = when (val current = _timer.value) {
            SleepTimer.Off -> SleepTimer.Minutes(15)
            is SleepTimer.Minutes -> when (current.minutes) {
                15 -> SleepTimer.Minutes(30)
                30 -> SleepTimer.Minutes(45)
                45 -> SleepTimer.Minutes(60)
                60 -> SleepTimer.Minutes(90)
                else -> SleepTimer.EndOfEpisode
            }
            SleepTimer.EndOfEpisode -> SleepTimer.Off
        }
        set(next)
    }

    private fun set(timer: SleepTimer) {
        cancel()
        _timer.value = timer
        when (timer) {
            SleepTimer.Off, SleepTimer.EndOfEpisode -> _remainingMinutes.value = null
            is SleepTimer.Minutes -> {
                _remainingMinutes.value = timer.minutes
                job = scope.launch {
                    var remaining = timer.minutes * 60_000L
                    while (isActive && remaining > 0L) {
                        val step = minOf(remaining, STEP_MS)
                        delay(step)
                        remaining -= step
                        val minutesLeft = ((remaining + 59_999L) / 60_000L).toInt()
                        if (minutesLeft != _remainingMinutes.value) {
                            _remainingMinutes.value = minutesLeft
                        }
                    }
                    if (isActive) finish()
                }
            }
        }
    }

    fun finish() {
        if (_timer.value == SleepTimer.Off) return
        reset()
        onFinished()
    }

    fun reset() {
        cancel()
        _timer.value = SleepTimer.Off
        _remainingMinutes.value = null
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    private companion object {
        const val STEP_MS = 5_000L
    }
}
