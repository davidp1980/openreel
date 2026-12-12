package com.shieldstream.tv.minigames.orangewar

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

internal data class OrangeWarTexts(
    val titleLine1: String,
    val titleLine2: String,
    val mode1P: String,
    val mode2P: String,
    val pressOk: String,
    val throwAtRival: String,
    val highScoreLabel: (Int) -> String,
    val pauseTitle: String,
    val resumeLabel: String,
    val soundOnLabel: String,
    val soundOffLabel: String,
    val quitToMenuLabel: String,
    val goText: String,
    val drawText: String,
    val cpuWinText: String,
    val youWinText: String,
    val p1WinText: String,
    val p2WinText: String,
    val reasonNoHearts: String,
    val reasonTimeUp: String,
    val newRecordText: String,
    val okMenuPrompt: String,
    val p1Label: String,
    val p2Label: String,
    val cpuLabel: String,
    val throwItPopup: String,
    val ouchPopup: String,
) {
    companion object {
        fun spanish() = OrangeWarTexts(
            titleLine1 = "GUERRA DE",
            titleLine2 = "NARANJAS",
            mode1P = "1 JUGADOR VS CPU",
            mode2P = "2 JUGADORES",
            pressOk = "PULSA OK / ESPACIO",
            throwAtRival = "LANZALA AL RIVAL",
            highScoreLabel = { "RECORD: $it" },
            pauseTitle = "PAUSA",
            resumeLabel = "SEGUIR",
            soundOnLabel = "SONIDO: SI",
            soundOffLabel = "SONIDO: NO",
            quitToMenuLabel = "MENU",
            goText = "YA!",
            drawText = "EMPATE",
            cpuWinText = "GANA LA CPU",
            youWinText = "HAS GANADO!",
            p1WinText = "GANA J1",
            p2WinText = "GANA J2",
            reasonNoHearts = "SIN CORAZONES",
            reasonTimeUp = "SE ACABO EL TIEMPO",
            newRecordText = "NUEVO RECORD!",
            okMenuPrompt = "OK: MENU",
            p1Label = "J1",
            p2Label = "J2",
            cpuLabel = "CPU",
            throwItPopup = "LANZALA!",
            ouchPopup = "AY!",
        )

        fun english() = OrangeWarTexts(
            titleLine1 = "ORANGE",
            titleLine2 = "WAR",
            mode1P = "1 PLAYER VS CPU",
            mode2P = "2 PLAYERS",
            pressOk = "PRESS OK / SPACE",
            throwAtRival = "THROW AT RIVAL",
            highScoreLabel = { "BEST: $it" },
            pauseTitle = "PAUSE",
            resumeLabel = "RESUME",
            soundOnLabel = "SOUND: ON",
            soundOffLabel = "SOUND: OFF",
            quitToMenuLabel = "MENU",
            goText = "GO!",
            drawText = "DRAW",
            cpuWinText = "CPU WINS",
            youWinText = "YOU WIN!",
            p1WinText = "P1 WINS",
            p2WinText = "P2 WINS",
            reasonNoHearts = "NO HEARTS LEFT",
            reasonTimeUp = "TIME IS UP",
            newRecordText = "NEW RECORD!",
            okMenuPrompt = "OK: MENU",
            p1Label = "P1",
            p2Label = "P2",
            cpuLabel = "CPU",
            throwItPopup = "THROW IT!",
            ouchPopup = "OUCH!",
        )
    }
}

internal class OrangeWarRenderer(private val sprites: OrangeWarSprites) {
    private val buffers = Array(2) {
        Bitmap.createBitmap(OrangeWarSprites.GAME_W, OrangeWarSprites.GAME_H, Bitmap.Config.ARGB_8888)
    }
    private val canvases = Array(2) { Canvas(buffers[it]) }
    private val images = Array(2) { buffers[it].asImageBitmap() }
    private val paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
    }
    private val shakeRng = Random(42)

    fun render(
        engine: OrangeWarEngine,
        texts: OrangeWarTexts,
        highScore: Int,
        muted: Boolean,
        bufferIndex: Int,
    ): ImageBitmap {
        val idx = bufferIndex and 1
        val canvas = canvases[idx]
        paint.color = 0xFF000000.toInt()
        canvas.drawRect(0f, 0f, OrangeWarEngine.W, OrangeWarEngine.H, paint)

        canvas.save()
        if (engine.shake > 0f && engine.state != GameState.PAUSE) {
            val sx = ((shakeRng.nextFloat() * 4f - 2f)).roundToInt().toFloat()
            val sy = ((shakeRng.nextFloat() * 4f - 2f)).roundToInt().toFloat()
            canvas.translate(sx, sy)
        }

        canvas.drawBitmap(sprites.bg, 0f, 0f, paint)

        if (engine.state == GameState.TITLE) {
            engine.deco.forEach { drawObj(canvas, it, engine.totalTime) }
            canvas.drawBitmap(sprites.top, 0f, 0f, paint)
            canvas.drawBitmap(sprites.body[0][0], 52f, OrangeWarEngine.GROUND - 11f, paint)
            canvas.drawBitmap(sprites.basket, 51f, OrangeWarEngine.GROUND - 15f, paint)
            canvas.drawBitmap(sprites.body[1][0], 192f, OrangeWarEngine.GROUND - 11f, paint)
            drawBomb(canvas, 198f, 110f, engine.totalTime)
            canvas.drawBitmap(sprites.basket, 191f, OrangeWarEngine.GROUND - 15f, paint)
            canvas.restore()

            paint.color = 0x8C2A1408.toInt()
            canvas.drawRect(0f, OrangeWarEngine.GROUND + 6f, OrangeWarEngine.W, OrangeWarEngine.H, paint)
            drawTitle(canvas, engine, texts, highScore)
            buffers[idx].prepareToDraw()
            return images[idx]
        }

        engine.falling.forEach { drawObj(canvas, it, engine.totalTime) }
        canvas.drawBitmap(sprites.top, 0f, 0f, paint)
        engine.players.forEach { drawPlayer(canvas, it, engine.totalTime) }
        engine.thrown.forEach { drawBomb(canvas, it.x, it.y, engine.totalTime) }

        for (b in engine.booms) {
            val k = b.t / 0.5f
            val r = (3f + b.r * min(1f, k * 2.4f)).roundToInt()
            val outerCol = when {
                k < 0.3f -> 0xFFFFFFFF.toInt()
                k < 0.55f -> 0xFFFFD23F.toInt()
                k < 0.8f -> 0xFFFF7A1F.toInt()
                else -> 0xFF5A3311.toInt()
            }
            circle(canvas, b.x, b.y, r, outerCol)
            if (k < 0.7f) {
                val innerCol = if (k < 0.35f) 0xFFFFF27A.toInt() else 0xFFFFFFFF.toInt()
                circle(canvas, b.x, b.y, max(1, r - 4), innerCol)
            }
        }

        for (p in engine.parts) {
            paint.color = p.color
            val px = p.x.roundToInt().toFloat()
            val py = p.y.roundToInt().toFloat()
            canvas.drawRect(px, py, px + 1f, py + 1f, paint)
        }
        for (p in engine.pops) {
            OrangeWarSprites.drawPixelText(
                canvas, paint, p.text, p.x, p.y - p.t * 18f, p.color, 1, 'c',
            )
        }

        canvas.restore()
        drawHud(canvas, engine, texts)

        if (engine.state == GameState.COUNT) {
            engine.players.forEachIndexed { i, p ->
                OrangeWarSprites.drawPixelText(canvas, paint, labelFor(i, engine.mode, texts), p.x, 90f, PCOL[i], 1, 'c')
            }
            OrangeWarSprites.drawPixelText(
                canvas, paint, ceil(engine.count).toInt().toString(), OrangeWarEngine.W / 2f, 52f, 0xFFFFF27A.toInt(), 4, 'c',
            )
        }

        if (engine.goT > 0f && engine.state == GameState.PLAY) {
            OrangeWarSprites.drawPixelText(
                canvas, paint, texts.goText, OrangeWarEngine.W / 2f, 52f, 0xFFFFF27A.toInt(), 4, 'c',
            )
        }

        if (engine.state == GameState.PAUSE) {
            panel(canvas, 70f, 36f, 116f, 64f)
            OrangeWarSprites.drawPixelText(canvas, paint, texts.pauseTitle, OrangeWarEngine.W / 2f, 43f, 0xFFFFF27A.toInt(), 2, 'c')
            val opts = listOf(
                texts.resumeLabel,
                if (muted) texts.soundOffLabel else texts.soundOnLabel,
                texts.quitToMenuLabel,
            )
            opts.forEachIndexed { i, label ->
                val sel = engine.pauseMenuIndex == i
                val text = (if (sel) "> " else "  ") + label
                val col = if (sel) 0xFFFFF27A.toInt() else 0xFFC9A27A.toInt()
                OrangeWarSprites.drawPixelText(canvas, paint, text, OrangeWarEngine.W / 2f, 61f + i * 11f, col, 1, 'c')
            }
        }

        if (engine.state == GameState.OVER) {
            val w = engine.winner
            val msg = when {
                w < 0 -> texts.drawText
                engine.mode == GameMode.ONE_PLAYER_CPU -> if (w == 0) texts.youWinText else texts.cpuWinText
                else -> if (w == 0) texts.p1WinText else texts.p2WinText
            }
            val reasonText = if (engine.reason == EndReason.NO_HEARTS) texts.reasonNoHearts else texts.reasonTimeUp
            val panelH = if (engine.isNewRecord) 72f else 64f
            panel(canvas, 44f, 32f, 168f, panelH)
            OrangeWarSprites.drawPixelText(
                canvas, paint, msg, OrangeWarEngine.W / 2f, 39f, if (w < 0) 0xFFFFFFFF.toInt() else PCOL[w], 2, 'c',
            )
            OrangeWarSprites.drawPixelText(canvas, paint, reasonText, OrangeWarEngine.W / 2f, 54f, 0xFFC9A27A.toInt(), 1, 'c')
            val scoreLine = "${labelFor(0, engine.mode, texts)} ${engine.players[0].score}  -  ${engine.players[1].score} ${labelFor(1, engine.mode, texts)}"
            OrangeWarSprites.drawPixelText(canvas, paint, scoreLine, OrangeWarEngine.W / 2f, 65f, 0xFFFFE9B0.toInt(), 1, 'c')
            if (engine.isNewRecord) {
                val recCol = if ((engine.totalTime * 6f).toInt() % 2 == 0) 0xFFFFE14A.toInt() else 0xFFFFFFFF.toInt()
                OrangeWarSprites.drawPixelText(canvas, paint, texts.newRecordText, OrangeWarEngine.W / 2f, 75f, recCol, 1, 'c')
            }
            if (engine.overT > 0.6f && (engine.totalTime * 2f).toInt() % 2 == 0) {
                val promptY = if (engine.isNewRecord) 89f else 82f
                OrangeWarSprites.drawPixelText(canvas, paint, texts.okMenuPrompt, OrangeWarEngine.W / 2f, promptY, 0xFFFFFFFF.toInt(), 1, 'c')
            }
        }

        buffers[idx].prepareToDraw()
        return images[idx]
    }

    private fun drawTitle(canvas: Canvas, engine: OrangeWarEngine, texts: OrangeWarTexts, highScore: Int) {
        OrangeWarSprites.drawPixelText(canvas, paint, texts.titleLine1, OrangeWarEngine.W / 2f, 22f, 0xFFFFF27A.toInt(), 2, 'c')
        OrangeWarSprites.drawPixelText(canvas, paint, texts.titleLine2, OrangeWarEngine.W / 2f, 35f, 0xFFFF9A1F.toInt(), 3, 'c')
        if (highScore > 0) {
            OrangeWarSprites.drawPixelText(
                canvas, paint, texts.highScoreLabel(highScore), OrangeWarEngine.W / 2f, 57f, 0xFFFFE14A.toInt(), 1, 'c',
            )
        }
        panel(canvas, 66f, 68f, 124f, 33f)
        val opts = listOf(texts.mode1P, texts.mode2P)
        opts.forEachIndexed { i, o ->
            val sel = engine.menuIndex == i
            val col = if (sel) 0xFFFFF27A.toInt() else 0xFFC9A27A.toInt()
            OrangeWarSprites.drawPixelText(
                canvas, paint, (if (sel) "> " else "  ") + o, OrangeWarEngine.W / 2f, 74f + i * 13f, col, 1, 'c',
            )
        }
        if ((engine.totalTime * 2f).toInt() % 2 == 0) {
            OrangeWarSprites.drawPixelText(canvas, paint, texts.pressOk, OrangeWarEngine.W / 2f, 107f, 0xFFFFFFFF.toInt(), 1, 'c')
        }
        val ly = OrangeWarEngine.GROUND + 8f
        canvas.drawBitmap(sprites.orange, 26f, ly - 1f, paint)
        OrangeWarSprites.drawPixelText(canvas, paint, "+1", 36f, ly, 0xFFFFE9B0.toInt(), 1, 'l')
        canvas.drawBitmap(sprites.gold, 78f, ly - 1f, paint)
        OrangeWarSprites.drawPixelText(canvas, paint, "+5", 88f, ly, 0xFFFFE9B0.toInt(), 1, 'l')
        drawBomb(canvas, 132f, ly + 3f, engine.totalTime)
        OrangeWarSprites.drawPixelText(canvas, paint, texts.throwAtRival, 141f, ly, 0xFFFFE9B0.toInt(), 1, 'l')
    }

    private fun drawHud(canvas: Canvas, engine: OrangeWarEngine, texts: OrangeWarTexts) {
        paint.color = 0x8C2A1408.toInt()
        canvas.drawRect(0f, OrangeWarEngine.GROUND + 6f, OrangeWarEngine.W, OrangeWarEngine.H, paint)
        val y = OrangeWarEngine.GROUND + 8f
        engine.players.forEachIndexed { i, p ->
            val leftSide = i == 0
            val cpuShift = if (engine.mode == GameMode.ONE_PLAYER_CPU) 4f else 0f
            OrangeWarSprites.drawPixelText(
                canvas,
                paint,
                labelFor(i, engine.mode, texts),
                if (leftSide) 3f else OrangeWarEngine.W - 3f,
                y,
                PCOL[i],
                1,
                if (leftSide) 'l' else 'r',
            )
            val scoreStr = p.score.toString().padStart(3, '0')
            OrangeWarSprites.drawPixelText(
                canvas,
                paint,
                scoreStr,
                if (leftSide) 16f else OrangeWarEngine.W - 16f - cpuShift,
                y,
                0xFFFFE9B0.toInt(),
                1,
                if (leftSide) 'l' else 'r',
            )
            for (h in 0 until 3) {
                val heartBmp = if (h < p.hearts) sprites.heart else sprites.heartOff
                val hx = if (leftSide) 34f + h * 7f else OrangeWarEngine.W - 39f - h * 7f - cpuShift
                canvas.drawBitmap(heartBmp, hx, y, paint)
            }
        }
        val tCol = if (engine.time < 10f && (engine.totalTime * 4f).toInt() % 2 == 0) {
            0xFFFF5A4A.toInt()
        } else {
            0xFFFFFFFF.toInt()
        }
        OrangeWarSprites.drawPixelText(
            canvas, paint, ceil(engine.time).toInt().toString(), OrangeWarEngine.W / 2f, y, tCol, 1, 'c',
        )
    }

    private fun drawPlayer(canvas: Canvas, p: OrangePlayer, totalTime: Float) {
        if (p.inv > 0f && p.stun <= 0f && (p.inv * 14f).toInt() % 2 != 0) return
        val frame = if (p.walk > 0f && (p.walk * 9f).toInt() % 2 != 0) 1 else 0
        val x = p.x.roundToInt()
        val by = (OrangeWarEngine.GROUND - 11f).roundToInt()
        canvas.drawBitmap(sprites.body[p.id][frame], (x - 6).toFloat(), by.toFloat(), paint)
        val bombTimer = p.bomb
        if (bombTimer != null) drawBomb(canvas, x.toFloat(), 110f, totalTime)
        canvas.drawBitmap(sprites.basket, (x - 7).toFloat(), (by - 4).toFloat(), paint)
        if (bombTimer != null) {
            val col = if (bombTimer < 1.5f && (totalTime * 8f).toInt() % 2 != 0) 0xFFFF3B2F.toInt() else 0xFFFFFFFF.toInt()
            OrangeWarSprites.drawPixelText(
                canvas, paint, ceil(bombTimer).toInt().toString(), x.toFloat(), 96f, col, 1, 'c',
            )
        }
        if (p.stun > 0f) {
            paint.color = 0xFFFFE14A.toInt()
            for (k in 0 until 3) {
                val a = totalTime * 7f + k * 2.09f
                val sx = (x + kotlin.math.cos(a) * 8f).roundToInt()
                val sy = (106f + kotlin.math.sin(a) * 2f).roundToInt()
                canvas.drawRect((sx - 1).toFloat(), sy.toFloat(), (sx + 2).toFloat(), (sy + 1).toFloat(), paint)
                canvas.drawRect(sx.toFloat(), (sy - 1).toFloat(), (sx + 1).toFloat(), (sy + 2).toFloat(), paint)
            }
        }
    }

    private fun drawObj(canvas: Canvas, f: FallingOrange, totalTime: Float) {
        if (f.type == OrangeType.BOMB) {
            drawBomb(canvas, f.x, f.y, totalTime)
        } else {
            val bmp = if (f.type == OrangeType.GOLD) sprites.gold else sprites.orange
            canvas.drawBitmap(bmp, (f.x.roundToInt() - 3).toFloat(), (f.y.roundToInt() - 3).toFloat(), paint)
        }
    }

    private fun drawBomb(canvas: Canvas, x: Float, y: Float, totalTime: Float) {
        val ix = x.roundToInt()
        val iy = y.roundToInt()
        canvas.drawBitmap(sprites.bomb, (ix - 3).toFloat(), (iy - 4).toFloat(), paint)
        val fl = (totalTime * 20f).toInt()
        paint.color = if (fl % 2 != 0) 0xFFFFF27A.toInt() else 0xFFFF3B2F.toInt()
        canvas.drawRect((ix + 2).toFloat(), (iy - 5).toFloat(), (ix + 3).toFloat(), (iy - 4).toFloat(), paint)
        if (fl % 3 == 0) {
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawRect((ix + 3).toFloat(), (iy - 6).toFloat(), (ix + 4).toFloat(), (iy - 5).toFloat(), paint)
        }
    }

    private fun circle(canvas: Canvas, cx: Float, cy: Float, r: Int, color: Int) {
        paint.color = color
        val icx = cx.roundToInt()
        val icy = cy.roundToInt()
        for (dy in -r..r) {
            val w = sqrt((r * r - dy * dy).toDouble()).roundToInt()
            canvas.drawRect((icx - w).toFloat(), (icy + dy).toFloat(), (icx + w + 1).toFloat(), (icy + dy + 1).toFloat(), paint)
        }
    }

    private fun panel(canvas: Canvas, x: Float, y: Float, w: Float, h: Float) {
        paint.color = 0xD12A1408.toInt()
        canvas.drawRect(x, y, x + w, y + h, paint)
        paint.color = 0xFFFFD23F.toInt()
        canvas.drawRect(x, y, x + w, y + 1f, paint)
        canvas.drawRect(x, y + h - 1f, x + w, y + h, paint)
        canvas.drawRect(x, y, x + 1f, y + h, paint)
        canvas.drawRect(x + w - 1f, y, x + w, y + h, paint)
    }

    private fun labelFor(i: Int, mode: GameMode, texts: OrangeWarTexts): String =
        if (i == 0) texts.p1Label else if (mode == GameMode.ONE_PLAYER_CPU) texts.cpuLabel else texts.p2Label

    private companion object {
        val PCOL = intArrayOf(0xFF7FB2FF.toInt(), 0xFFD79BFF.toInt())
    }
}
