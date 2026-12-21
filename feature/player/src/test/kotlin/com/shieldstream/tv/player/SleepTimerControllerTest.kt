package com.shieldstream.tv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerControllerTest {
    @Test
    fun `cycle steps through all durations and end of episode back to off`() = runTest {
        val controller = SleepTimerController(backgroundScope) {}

        val states = mutableListOf(controller.timer.value)
        repeat(7) {
            controller.cycle()
            states += controller.timer.value
        }

        assertEquals(
            listOf(
                SleepTimer.Off,
                SleepTimer.Minutes(15),
                SleepTimer.Minutes(30),
                SleepTimer.Minutes(45),
                SleepTimer.Minutes(60),
                SleepTimer.Minutes(90),
                SleepTimer.EndOfEpisode,
                SleepTimer.Off,
            ),
            states,
        )
        assertNull(controller.remainingMinutes.value)
        assertFalse(controller.endsWithEpisode)
    }

    @Test
    fun `countdown triggers onFinished when time expires`() = runTest {
        var finishedCount = 0
        val controller = SleepTimerController(backgroundScope) { finishedCount++ }

        controller.cycle() // 15 minutes
        assertEquals(15, controller.remainingMinutes.value)

        advanceTimeBy(14 * 60_000L)
        runCurrent()
        assertEquals(0, finishedCount)
        assertEquals(1, controller.remainingMinutes.value)

        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(1, finishedCount)
        assertEquals(SleepTimer.Off, controller.timer.value)
        assertNull(controller.remainingMinutes.value)
    }

    @Test
    fun `end of episode fires when finish is called`() = runTest {
        var finishedCount = 0
        val controller = SleepTimerController(backgroundScope) { finishedCount++ }

        repeat(6) { controller.cycle() }
        assertTrue(controller.endsWithEpisode)

        controller.finish()
        assertEquals(1, finishedCount)
        assertEquals(SleepTimer.Off, controller.timer.value)
    }
}
