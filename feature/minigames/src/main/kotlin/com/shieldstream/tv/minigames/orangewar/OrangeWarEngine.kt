package com.shieldstream.tv.minigames.orangewar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class GameState { TITLE, COUNT, PLAY, PAUSE, OVER }
enum class GameMode { ONE_PLAYER_CPU, TWO_PLAYERS }
enum class OrangeType { NORMAL, GOLD, BOMB }
enum class EndReason { NO_HEARTS, TIME_UP }

data class PlayerControl(
    val left: Boolean = false,
    val right: Boolean = false,
    val throwTap: Boolean = false,
)

data class FrameInput(
    val p1: PlayerControl = PlayerControl(),
    val p2: PlayerControl = PlayerControl(),
    val menuUpTap: Boolean = false,
    val menuDownTap: Boolean = false,
    val confirmTap: Boolean = false,
    val pauseTap: Boolean = false,
    val backTap: Boolean = false,
    val muteTap: Boolean = false,
    val quick1P: Boolean = false,
    val quick2P: Boolean = false,
)

data class MatchOutcome(
    val mode: GameMode,
    val winner: Int,
    val p1Score: Int,
    val p2Score: Int,
    val recordableScore: Int,
)

interface OrangeWarSfx {
    fun playCatch()
    fun playGold()
    fun playPick()
    fun playThrow()
    fun playBoom()
    fun playHurt()
    fun playTick()
    fun playSplat()
    fun playSel()
    fun playGo()
    fun playWin()
    fun playLose()
    fun playMusicNote(freqHz: Float, durationSec: Float, square: Boolean, volume: Float)

    object NoOp : OrangeWarSfx {
        override fun playCatch() = Unit
        override fun playGold() = Unit
        override fun playPick() = Unit
        override fun playThrow() = Unit
        override fun playBoom() = Unit
        override fun playHurt() = Unit
        override fun playTick() = Unit
        override fun playSplat() = Unit
        override fun playSel() = Unit
        override fun playGo() = Unit
        override fun playWin() = Unit
        override fun playLose() = Unit
        override fun playMusicNote(freqHz: Float, durationSec: Float, square: Boolean, volume: Float) = Unit
    }
}

data class OrangePlayer(
    val id: Int,
    var x: Float,
    var vx: Float = 0f,
    var score: Int = 0,
    var hearts: Int = 3,
    var bomb: Float? = null,
    var stun: Float = 0f,
    var inv: Float = 0f,
    var walk: Float = 0f,
    var cpu: Boolean = false,
    var aiTimer: Float = 0f,
    var aiTarget: Float? = null,
    var aiThrowTimer: Float = 0f,
)

data class FallingOrange(
    val x: Float,
    var y: Float,
    var vy: Float,
    val type: OrangeType,
    var dead: Boolean = false,
)

data class ThrownBomb(
    var x: Float,
    var y: Float,
    val vx: Float,
    var vy: Float,
    val g: Float,
    val owner: Int,
    var dead: Boolean = false,
)

data class Particle(
    var x: Float,
    var y: Float,
    val vx: Float,
    var vy: Float,
    var life: Float,
    val color: Int,
    val g: Float,
)

data class BoomEffect(
    val x: Float,
    val y: Float,
    val r: Float,
    var t: Float = 0f,
)

data class ScorePopup(
    val x: Float,
    val y: Float,
    val text: String,
    val color: Int,
    var t: Float = 0f,
)

class OrangeWarEngine(
    private val random: Random = Random.Default,
    private val sfx: OrangeWarSfx = OrangeWarSfx.NoOp,
    private val throwPopupText: String = "LANZALA!",
    private val ouchPopupText: String = "AY!",
    private val onToggleMute: () -> Unit = {},
    private val onMatchOver: (MatchOutcome) -> Boolean = { false },
    private val onExitGame: () -> Unit = {},
) {
    var state: GameState = GameState.TITLE
        private set
    var mode: GameMode = GameMode.ONE_PLAYER_CPU
        private set
    var menuIndex: Int = 0
        private set
    var pauseMenuIndex: Int = 0
        private set

    val players = Array(2) { makePlayer(it) }
    val falling = mutableListOf<FallingOrange>()
    val thrown = mutableListOf<ThrownBomb>()
    val parts = mutableListOf<Particle>()
    val booms = mutableListOf<BoomEffect>()
    val pops = mutableListOf<ScorePopup>()
    val deco = mutableListOf<FallingOrange>()

    var time: Float = MATCH_SECONDS
        private set
    var elapsed: Float = 0f
        private set
    var shake: Float = 0f
        private set
    var count: Float = 0f
        private set
    var goT: Float = 0f
        private set
    var winner: Int = -1
        private set
    var reason: EndReason = EndReason.TIME_UP
        private set
    var overT: Float = 0f
        private set
    var isNewRecord: Boolean = false
        private set
    var totalTime: Float = 0f
        private set

    private var spawnT: Float = 0f
    private var musicStep: Int = 0
    private var musicStepT: Float = 0f

    fun startMatch(selectedMode: GameMode) {
        mode = selectedMode
        menuIndex = if (selectedMode == GameMode.ONE_PLAYER_CPU) 0 else 1
        players[0] = makePlayer(0)
        players[1] = makePlayer(1).apply { cpu = selectedMode == GameMode.ONE_PLAYER_CPU }
        falling.clear()
        thrown.clear()
        parts.clear()
        booms.clear()
        pops.clear()
        time = MATCH_SECONDS
        elapsed = 0f
        spawnT = 0.6f
        shake = 0f
        count = 3f
        goT = 0f
        winner = -1
        overT = 0f
        isNewRecord = false
        pauseMenuIndex = 0
        musicStep = 0
        musicStepT = 0f
        state = GameState.COUNT
        sfx.playSel()
    }

    fun pauseIfPlaying() {
        if (state == GameState.PLAY || state == GameState.COUNT) {
            pauseMenuIndex = 0
            state = GameState.PAUSE
        }
    }

    fun returnToTitle() {
        state = GameState.TITLE
        pauseMenuIndex = 0
        sfx.playSel()
    }

    fun update(dt: Float, input: FrameInput) {
        totalTime += dt
        if (input.muteTap) onToggleMute()

        when (state) {
            GameState.TITLE -> updateTitle(dt, input)
            GameState.OVER -> updateOver(dt, input)
            GameState.PAUSE -> updatePause(input)
            GameState.COUNT -> updateCountdown(dt, input)
            GameState.PLAY -> updatePlay(dt, input)
        }
    }

    private fun updateTitle(dt: Float, input: FrameInput) {
        if (input.backTap) {
            sfx.playSel()
            onExitGame()
            return
        }
        if (input.menuUpTap) {
            if (menuIndex != 0) sfx.playSel()
            menuIndex = 0
        }
        if (input.menuDownTap) {
            if (menuIndex != 1) sfx.playSel()
            menuIndex = 1
        }
        when {
            input.quick1P -> {
                startMatch(GameMode.ONE_PLAYER_CPU)
                return
            }
            input.quick2P -> {
                startMatch(GameMode.TWO_PLAYERS)
                return
            }
            input.confirmTap -> {
                startMatch(if (menuIndex == 0) GameMode.ONE_PLAYER_CPU else GameMode.TWO_PLAYERS)
                return
            }
        }
        deco.forEach { it.vy += 60f * dt; it.y += it.vy * dt }
        deco.removeAll { it.y >= GROUND }
        if (random.nextFloat() < dt * 2.5f) {
            val r = random.nextFloat()
            val type = when {
                r < 0.2f -> OrangeType.BOMB
                r < 0.3f -> OrangeType.GOLD
                else -> OrangeType.NORMAL
            }
            deco += FallingOrange(x = rand(6f, 250f), y = 18f, vy = 0f, type = type)
        }
    }

    private fun updateOver(dt: Float, input: FrameInput) {
        overT += dt
        updFx(dt)
        if (overT > 0.6f && (input.confirmTap || input.backTap)) {
            returnToTitle()
        }
    }

    private fun updatePause(input: FrameInput) {
        if (input.pauseTap || input.backTap) {
            state = GameState.PLAY
            sfx.playSel()
            return
        }
        if (input.menuUpTap) {
            pauseMenuIndex = (pauseMenuIndex + PAUSE_OPTIONS_COUNT - 1) % PAUSE_OPTIONS_COUNT
            sfx.playSel()
        }
        if (input.menuDownTap) {
            pauseMenuIndex = (pauseMenuIndex + 1) % PAUSE_OPTIONS_COUNT
            sfx.playSel()
        }
        if (input.confirmTap) {
            when (pauseMenuIndex) {
                0 -> {
                    state = GameState.PLAY
                    sfx.playSel()
                }
                1 -> {
                    onToggleMute()
                    sfx.playSel()
                }
                else -> returnToTitle()
            }
        }
    }

    private fun updateCountdown(dt: Float, input: FrameInput) {
        if (input.pauseTap || input.backTap) {
            pauseMenuIndex = 0
            state = GameState.PAUSE
            sfx.playSel()
            return
        }
        val before = ceil(count).toInt()
        count -= dt
        updFx(dt)
        if (count <= 0f) {
            state = GameState.PLAY
            goT = 0.8f
            sfx.playGo()
        } else if (ceil(count).toInt() != before) {
            sfx.playSel()
        }
    }

    private fun updatePlay(dt: Float, input: FrameInput) {
        if (input.pauseTap || input.backTap) {
            pauseMenuIndex = 0
            state = GameState.PAUSE
            sfx.playSel()
            return
        }

        goT = max(0f, goT - dt)
        elapsed += dt
        time -= dt
        stepMusic(dt)
        spawnOranges(dt)

        updPlayer(players[0], 0, dt, input.p1)
        updPlayer(players[1], 1, dt, input.p2)
        updFalling(dt)
        updThrown(dt)
        updFx(dt)

        val deadCount = players.count { it.hearts <= 0 }
        if (deadCount > 0) {
            val w = if (deadCount == 2) -1 else players.first { it.hearts > 0 }.id
            finish(w, EndReason.NO_HEARTS)
        } else if (time <= 0f) {
            time = 0f
            val a = players[0].score
            val b = players[1].score
            val w = when {
                a > b -> 0
                b > a -> 1
                else -> -1
            }
            finish(w, EndReason.TIME_UP)
        }
    }

    private fun updPlayer(p: OrangePlayer, index: Int, dt: Float, humanCtrl: PlayerControl) {
        val opponent = players[1 - index]
        p.inv = max(0f, p.inv - dt)
        p.aiTimer -= dt
        p.aiThrowTimer -= dt

        var ctrl = if (p.cpu) aiCtrl(p) else humanCtrl
        if (p.stun > 0f) {
            p.stun -= dt
            ctrl = PlayerControl()
        }

        val dir = (if (ctrl.right) 1f else 0f) - (if (ctrl.left) 1f else 0f)
        p.vx = dir * if (p.cpu) 80f else 96f
        val (minX, maxX) = sideBounds(index)
        p.x = (p.x + p.vx * dt).coerceIn(minX, maxX)
        p.walk = if (p.vx != 0f) p.walk + dt else 0f

        val bombTimer = p.bomb
        if (bombTimer != null) {
            val before = ceil(bombTimer).toInt()
            val remaining = bombTimer - dt
            p.bomb = remaining
            when {
                ctrl.throwTap -> throwBomb(p, opponent)
                remaining <= 0f -> {
                    p.bomb = null
                    explode(p.x, 112f, 12f)
                }
                ceil(remaining).toInt() != before -> sfx.playTick()
            }
        }
    }

    private fun updFalling(dt: Float) {
        val gv = grav()
        for (f in falling) {
            f.vy += gv * dt
            f.y += f.vy * dt
            val p = players[if (f.x < 128f) 0 else 1]
            if (p.stun <= 0f && f.y > 107f && f.y < 118f && abs(f.x - p.x) <= 8f) {
                f.dead = true
                when (f.type) {
                    OrangeType.NORMAL -> {
                        p.score += 1
                        pop(f.x, 104f, "+1", 0xFFFFFFFF.toInt())
                        sfx.playCatch()
                        burst(f.x, 110f, 4, ORANGE_PARTICLE_COLORS, 30f, 30f)
                    }
                    OrangeType.GOLD -> {
                        p.score += 5
                        pop(f.x, 104f, "+5", 0xFFFFE14A.toInt())
                        sfx.playGold()
                        burst(f.x, 110f, 10, GOLD_PARTICLE_COLORS, 50f, 40f)
                    }
                    OrangeType.BOMB -> {
                        if (p.bomb == null) {
                            p.bomb = 3f
                            sfx.playPick()
                            pop(f.x, 100f, throwPopupText, 0xFFFF5A4A.toInt())
                            if (p.cpu) p.aiThrowTimer = rand(0.35f, 1.4f)
                        } else {
                            explode(p.x, 112f, 12f)
                        }
                    }
                }
            } else if (f.y >= GROUND - 3f) {
                f.dead = true
                if (f.type == OrangeType.BOMB) {
                    explode(f.x, GROUND - 3f, 12f)
                } else {
                    sfx.playSplat()
                    val cols = if (f.type == OrangeType.GOLD) GOLD_SPLAT_COLORS else ORANGE_SPLAT_COLORS
                    burst(f.x, GROUND - 2f, 8, cols, 45f, 40f)
                }
            }
        }
        falling.removeAll { it.dead }
    }

    private fun updThrown(dt: Float) {
        for (b in thrown) {
            b.vy += b.g * dt
            b.x += b.vx * dt
            b.y += b.vy * dt
            val opponent = players[1 - b.owner]
            when {
                abs(b.x - opponent.x) < 8f && b.y > 111f && b.y < GROUND -> {
                    b.dead = true
                    explode(b.x, b.y, 14f)
                }
                b.x > 121f && b.x < 135f && b.y > 97f -> {
                    b.dead = true
                    explode(b.x, b.y, 8f)
                }
                b.y >= GROUND - 3f -> {
                    b.dead = true
                    explode(b.x, GROUND - 3f, 14f)
                }
                random.nextFloat() < 0.5f -> {
                    parts += Particle(
                        x = b.x,
                        y = b.y - 4f,
                        vx = rand(-8f, 8f),
                        vy = rand(-10f, 0f),
                        life = 0.35f,
                        color = SMOKE_COLORS[random.nextInt(SMOKE_COLORS.size)],
                        g = 0f,
                    )
                }
            }
        }
        thrown.removeAll { it.dead }
    }

    private fun updFx(dt: Float) {
        shake = max(0f, shake - dt)
        for (p in parts) {
            p.vy += p.g * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.life -= dt
        }
        parts.removeAll { it.life <= 0f }
        for (b in booms) b.t += dt
        booms.removeAll { it.t >= 0.5f }
        for (p in pops) p.t += dt
        pops.removeAll { it.t >= 0.9f }
    }

    private fun spawnOranges(dt: Float) {
        spawnT -= dt
        if (spawnT > 0f) return
        spawnT = max(0.42f, 1.05f - elapsed * 0.007f) * rand(0.8f, 1.2f)
        val x = rand(12f, 112f).toInt().toFloat()
        val r = random.nextFloat()
        val bp = min(0.30f, 0.16f + elapsed * 0.0016f)
        val type = when {
            r < bp -> OrangeType.BOMB
            r < bp + 0.08f -> OrangeType.GOLD
            else -> OrangeType.NORMAL
        }
        val vy = rand(0f, 14f)
        val y = rand(16f, 22f)
        falling += FallingOrange(x = x, y = y, vy = vy, type = type)
        falling += FallingOrange(x = W - x, y = y, vy = vy, type = type)
        if (random.nextFloat() < 0.6f) {
            for (lx in floatArrayOf(x, W - x)) {
                parts += Particle(
                    x = lx + rand(-4f, 4f),
                    y = y,
                    vx = rand(-10f, 10f),
                    vy = rand(0f, 10f),
                    life = 1.2f,
                    color = 0xFF3FA83A.toInt(),
                    g = 30f,
                )
            }
        }
    }

    private fun throwBomb(p: OrangePlayer, o: OrangePlayer) {
        val (a, b) = sideBounds(o.id)
        val tx = (o.x + o.vx * 0.35f + rand(-6f, 6f)).coerceIn(a, b)
        val sx = p.x
        val sy = 106f
        val ty = 118f
        val dx = tx - sx
        val t = 0.75f + abs(dx) / 300f
        val gg = 260f
        thrown += ThrownBomb(
            x = sx,
            y = sy,
            vx = dx / t,
            vy = (ty - sy - 0.5f * gg * t * t) / t,
            g = gg,
            owner = p.id,
        )
        p.bomb = null
        sfx.playThrow()
    }

    private fun explode(x: Float, y: Float, r: Float) {
        booms += BoomEffect(x, y, r)
        shake = max(shake, 0.35f)
        sfx.playBoom()
        burst(x, y, 22, BOOM_PARTICLE_COLORS, 120f, 50f)
        for (p in players) {
            if (abs(p.x - x) < r + 6f && abs(120f - y) < r + 10f) {
                hurt(p)
            }
        }
    }

    private fun hurt(p: OrangePlayer) {
        if (p.inv > 0f || p.hearts <= 0) return
        p.hearts -= 1
        p.stun = 1.2f
        p.inv = 2.4f
        p.bomb = null
        val lost = min(3, p.score)
        p.score -= lost
        pop(p.x, 98f, if (lost > 0) "-$lost" else ouchPopupText, 0xFFFF5A4A.toInt())
        sfx.playHurt()
    }

    private fun finish(w: Int, why: EndReason) {
        state = GameState.OVER
        winner = w
        reason = why
        overT = 0f
        val humanWon = mode == GameMode.TWO_PLAYERS || w == 0
        if (w >= 0 && humanWon) sfx.playWin() else sfx.playLose()
        val p1Score = players[0].score
        val p2Score = players[1].score
        val recordable = if (mode == GameMode.ONE_PLAYER_CPU) p1Score else max(p1Score, p2Score)
        isNewRecord = onMatchOver(
            MatchOutcome(
                mode = mode,
                winner = w,
                p1Score = p1Score,
                p2Score = p2Score,
                recordableScore = recordable,
            ),
        )
    }

    private fun landX(b: ThrownBomb, targetY: Float): Float {
        val g = b.g
        val dy = targetY - b.y
        val disc = max(0f, b.vy * b.vy + 2f * g * dy)
        val t = (-b.vy + sqrt(disc)) / g
        return b.x + b.vx * t
    }

    private fun aiPick(p: OrangePlayer): Float {
        val (a, b) = sideBounds(p.id)
        val gv = grav()
        for (bm in thrown) {
            if (bm.owner == p.id) continue
            val lx = landX(bm, 118f)
            if (abs(lx - p.x) < 26f) {
                var tx = lx + if (p.x < lx) -36f else 36f
                if (tx < a || tx > b) tx = lx + if (p.x < lx) 36f else -36f
                return tx.coerceIn(a, b)
            }
        }
        var best: Float? = null
        var bestValue = 0f
        for (f in falling) {
            if ((if (f.x < 128f) 0 else 1) != p.id) continue
            val dy = 113f - f.y
            if (dy < 0f) continue
            val t = (-f.vy + sqrt(f.vy * f.vy + 2f * gv * dy)) / gv
            if (abs(f.x - p.x) / 80f > t + 0.05f) continue
            var v = when (f.type) {
                OrangeType.GOLD -> 5f
                OrangeType.NORMAL -> 1f
                OrangeType.BOMB -> if (p.bomb == null) 2.5f else -1f
            }
            if (v <= 0f || random.nextFloat() < 0.12f) continue
            v /= (t + 0.4f)
            if (v > bestValue) {
                bestValue = v
                best = f.x
            }
        }
        var target = best ?: p.aiTarget ?: ((a + b) / 2f)
        if (p.bomb != null) {
            for (f in falling) {
                if (f.type == OrangeType.BOMB &&
                    (if (f.x < 128f) 0 else 1) == p.id &&
                    f.y < 113f &&
                    abs(f.x - target) < 11f
                ) {
                    target = (f.x + if (target < f.x) -18f else 18f).coerceIn(a, b)
                }
            }
        }
        return target
    }

    private fun aiCtrl(p: OrangePlayer): PlayerControl {
        val bomb = p.bomb
        if (bomb != null && (p.aiThrowTimer <= 0f || bomb < 0.8f)) {
            return PlayerControl(throwTap = true)
        }
        if (p.aiTimer <= 0f) {
            p.aiTimer = rand(0.08f, 0.2f)
            p.aiTarget = aiPick(p)
        }
        val d = (p.aiTarget ?: p.x) - p.x
        return PlayerControl(left = d < -2f, right = d > 2f)
    }

    private fun stepMusic(dt: Float) {
        musicStepT -= dt
        if (musicStepT > 0f) return
        musicStepT += 0.15f
        val l = LEAD[musicStep % LEAD.size]
        if (l > 0) sfx.playMusicNote(midiToHz(l), 0.12f, square = true, volume = 0.018f)
        if (musicStep % 2 == 0) {
            val b = BASS[(musicStep / 2) % BASS.size]
            sfx.playMusicNote(midiToHz(b), 0.25f, square = false, volume = 0.05f)
        }
        musicStep++
    }

    private fun grav(): Float = min(135f, 72f + elapsed * 0.65f)

    private fun pop(x: Float, y: Float, text: String, color: Int) {
        pops += ScorePopup(x, y, text, color)
    }

    private fun burst(x: Float, y: Float, n: Int, colors: IntArray, speed: Float = 60f, up: Float = 40f) {
        for (i in 0 until n) {
            val a = random.nextFloat() * (2f * PI.toFloat())
            val s = rand(speed * 0.3f, speed)
            parts += Particle(
                x = x,
                y = y,
                vx = cos(a) * s,
                vy = sin(a) * s - up,
                life = rand(0.3f, 0.8f),
                color = colors[random.nextInt(colors.size)],
                g = 220f,
            )
        }
    }

    private fun rand(minVal: Float, maxVal: Float): Float =
        minVal + random.nextFloat() * (maxVal - minVal)

    private fun makePlayer(id: Int) = OrangePlayer(id = id, x = if (id == 0) 58f else 198f)

    private fun sideBounds(id: Int): Pair<Float, Float> = if (id == 0) 8f to 116f else 140f to 248f

    companion object {
        const val W = 256f
        const val H = 144f
        const val GROUND = 128f
        const val MATCH_SECONDS = 90f
        const val PAUSE_OPTIONS_COUNT = 3

        private val LEAD = intArrayOf(
            76, 0, 79, 81, 79, 0, 76, 74, 72, 0, 74, 76, 79, 0, 76, 0,
            76, 0, 79, 81, 84, 0, 81, 79, 76, 0, 74, 72, 74, 0, 0, 0,
        )
        private val BASS = intArrayOf(48, 48, 55, 55, 45, 45, 52, 52, 41, 41, 48, 48, 43, 43, 50, 50)

        private val ORANGE_PARTICLE_COLORS = intArrayOf(0xFFFF9A1F.toInt(), 0xFFFFE9B0.toInt())
        private val GOLD_PARTICLE_COLORS = intArrayOf(0xFFFFE14A.toInt(), 0xFFFFFFFF.toInt())
        private val ORANGE_SPLAT_COLORS = intArrayOf(0xFFFF9A1F.toInt(), 0xFFD9580F.toInt())
        private val GOLD_SPLAT_COLORS = intArrayOf(0xFFFFE14A.toInt(), 0xFFC98A00.toInt())
        private val SMOKE_COLORS = intArrayOf(0xFFCCCCCC.toInt(), 0xFF888888.toInt(), 0xFFFFD23F.toInt())
        private val BOOM_PARTICLE_COLORS = intArrayOf(
            0xFFFFF27A.toInt(),
            0xFFFFD23F.toInt(),
            0xFFFF9A1F.toInt(),
            0xFFE0261A.toInt(),
            0xFF3A2410.toInt(),
        )

        fun midiToHz(midi: Int): Float = 440f * 2f.pow((midi - 69) / 12f)
    }
}
