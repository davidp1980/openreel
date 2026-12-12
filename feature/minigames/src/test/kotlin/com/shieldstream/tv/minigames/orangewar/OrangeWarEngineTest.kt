package com.shieldstream.tv.minigames.orangewar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OrangeWarEngineTest {

    @Test
    fun `title menu starts 1P or 2P match and back exits game`() {
        var exited = false
        val engine = OrangeWarEngine(
            random = Random(1),
            onExitGame = { exited = true },
        )

        assertEquals(GameState.TITLE, engine.state)
        assertEquals(0, engine.menuIndex)

        engine.update(0.016f, FrameInput(menuDownTap = true))
        assertEquals(1, engine.menuIndex)

        engine.update(0.016f, FrameInput(menuUpTap = true))
        assertEquals(0, engine.menuIndex)

        engine.update(0.016f, FrameInput(confirmTap = true))
        assertEquals(GameState.COUNT, engine.state)
        assertEquals(GameMode.ONE_PLAYER_CPU, engine.mode)
        assertTrue(engine.players[1].cpu)

        // Advance countdown past 3 seconds
        repeat(100) {
            engine.update(0.033f, FrameInput())
        }
        assertEquals(GameState.PLAY, engine.state)

        // Back from title invokes onExitGame
        engine.returnToTitle()
        assertEquals(GameState.TITLE, engine.state)
        engine.update(0.016f, FrameInput(backTap = true))
        assertTrue(exited)
    }

    @Test
    fun `catching normal, gold, and bomb oranges updates score and fuse`() {
        val engine = playingEngine()
        val p1 = engine.players[0]

        // Normal orange (+1)
        engine.falling += FallingOrange(x = p1.x, y = 110f, vy = 10f, type = OrangeType.NORMAL)
        engine.update(0.016f, FrameInput())
        assertEquals(1, p1.score)

        // Gold orange (+5)
        engine.falling += FallingOrange(x = p1.x, y = 110f, vy = 10f, type = OrangeType.GOLD)
        engine.update(0.016f, FrameInput())
        assertEquals(6, p1.score)

        // Bomb orange sets 3s fuse
        engine.falling += FallingOrange(x = p1.x, y = 110f, vy = 10f, type = OrangeType.BOMB)
        engine.update(0.016f, FrameInput())
        assertNotNull(p1.bomb)
        assertEquals(3f, p1.bomb!!, 0.05f)
    }

    @Test
    fun `catching a second bomb while holding one explodes and hurts player`() {
        val engine = playingEngine()
        val p1 = engine.players[0]
        p1.score = 5
        p1.bomb = 2.5f

        engine.falling += FallingOrange(x = p1.x, y = 110f, vy = 10f, type = OrangeType.BOMB)
        engine.update(0.016f, FrameInput())

        assertNull(p1.bomb)
        assertEquals(2, p1.hearts)
        assertEquals(2, p1.score)
        assertTrue(p1.stun > 0f)
        assertTrue(p1.inv > 0f)
        assertTrue(engine.booms.isNotEmpty())
    }

    @Test
    fun `throwing a bomb clears player fuse and spawns thrown projectile`() {
        val engine = playingEngine()
        val p1 = engine.players[0]
        p1.bomb = 2.0f

        engine.update(0.016f, FrameInput(p1 = PlayerControl(throwTap = true)))

        assertNull(p1.bomb)
        assertEquals(1, engine.thrown.size)
        assertEquals(0, engine.thrown.first().owner)
        assertTrue(engine.thrown.first().vx > 0f)
    }

    @Test
    fun `match ends on zero hearts or timer expiration and reports recordable score`() {
        var lastOutcome: MatchOutcome? = null
        val engine = playingEngine(
            onMatchOver = {
                lastOutcome = it
                it.recordableScore > 10
            },
        )
        engine.players[0].score = 18
        engine.players[1].hearts = 1
        engine.players[1].x = 198f

        // Direct hit on player 2
        engine.thrown += ThrownBomb(x = 198f, y = 115f, vx = 0f, vy = 20f, g = 260f, owner = 0)
        engine.update(0.016f, FrameInput())

        assertEquals(GameState.OVER, engine.state)
        assertEquals(0, engine.winner)
        assertEquals(EndReason.NO_HEARTS, engine.reason)
        assertTrue(engine.isNewRecord)
        assertNotNull(lastOutcome)
        assertEquals(18, lastOutcome!!.recordableScore)

        // Time up in 2P mode picks highest score of either player for recordableScore
        var twoPlayerOutcome: MatchOutcome? = null
        val engine2P = playingEngine(
            mode = GameMode.TWO_PLAYERS,
            onMatchOver = {
                twoPlayerOutcome = it
                false
            },
        )
        engine2P.players[0].score = 7
        engine2P.players[1].score = 12
        // Advance 90s without random spawns altering scores or hearts
        repeat(3000) {
            if (engine2P.state == GameState.OVER) return@repeat
            engine2P.falling.clear()
            engine2P.update(0.033f, FrameInput())
        }
        assertEquals(GameState.OVER, engine2P.state)
        assertEquals(EndReason.TIME_UP, engine2P.reason)
        assertEquals(1, engine2P.winner)
        assertFalse(engine2P.isNewRecord)
        assertEquals(12, twoPlayerOutcome?.recordableScore)
    }

    @Test
    fun `pause menu toggles sound, resumes, or exits to title, and pauseIfPlaying pauses safely`() {
        var muted = false
        val engine = playingEngine(onToggleMute = { muted = !muted })

        engine.pauseIfPlaying()
        assertEquals(GameState.PAUSE, engine.state)
        assertEquals(0, engine.pauseMenuIndex)

        // Move down to Sound option and toggle
        engine.update(0.016f, FrameInput(menuDownTap = true))
        assertEquals(1, engine.pauseMenuIndex)
        engine.update(0.016f, FrameInput(confirmTap = true))
        assertTrue(muted)

        // Move down to Menu option and exit to title
        engine.update(0.016f, FrameInput(menuDownTap = true))
        assertEquals(2, engine.pauseMenuIndex)
        engine.update(0.016f, FrameInput(confirmTap = true))
        assertEquals(GameState.TITLE, engine.state)
    }

    private fun playingEngine(
        mode: GameMode = GameMode.ONE_PLAYER_CPU,
        onToggleMute: () -> Unit = {},
        onMatchOver: (MatchOutcome) -> Boolean = { false },
    ): OrangeWarEngine {
        val engine = OrangeWarEngine(
            random = Random(123),
            onToggleMute = onToggleMute,
            onMatchOver = onMatchOver,
        )
        engine.startMatch(mode)
        repeat(100) {
            if (engine.state == GameState.PLAY) return@repeat
            engine.update(0.033f, FrameInput())
        }
        assertEquals(GameState.PLAY, engine.state)
        engine.falling.clear()
        engine.thrown.clear()
        return engine
    }
}
