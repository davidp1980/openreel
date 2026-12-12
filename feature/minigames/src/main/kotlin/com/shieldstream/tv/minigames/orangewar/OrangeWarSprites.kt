package com.shieldstream.tv.minigames.orangewar

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.text.Normalizer
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal class OrangeWarSprites {
    val body: Array<Array<Bitmap>>
    val basket: Bitmap
    val orange: Bitmap
    val gold: Bitmap
    val bomb: Bitmap
    val heart: Bitmap
    val heartOff: Bitmap
    val bg: Bitmap
    val top: Bitmap
    val preview: ImageBitmap

    init {
        body = Array(2) { playerIdx ->
            val overrides = PLAYER_COLORS[playerIdx]
            Array(2) { frameIdx ->
                buildSprite(BODY_TOP + LEGS[frameIdx], overrides)
            }
        }
        basket = buildSprite(BASKET)
        orange = buildSprite(ORANGE)
        gold = buildSprite(
            ORANGE,
            mapOf('O' to PAL['Y']!!, 'o' to PAL['n']!!, 'W' to 0xFFFFFFFF.toInt()),
        )
        bomb = buildSprite(BOMB)
        heart = buildSprite(HEART)
        heartOff = buildSprite(HEART, mapOf('R' to 0xFF5A3A2A.toInt()))
        bg = buildBackground()
        top = buildTopCanopy()
        preview = buildPreview().asImageBitmap()
    }

    private fun buildSprite(rows: List<String>, overrides: Map<Char, Int> = emptyMap()): Bitmap {
        val w = rows[0].length
        val h = rows.size
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (j in 0 until h) {
            val row = rows[j]
            for (i in 0 until w) {
                val ch = row[i]
                if (ch == '.') continue
                val color = overrides[ch] ?: PAL[ch] ?: continue
                bmp.setPixel(i, j, color)
            }
        }
        return bmp
    }

    private fun buildBackground(): Bitmap {
        val bmp = Bitmap.createBitmap(GAME_W, GAME_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint().apply { isAntiAlias = false }
        var seed = 11L
        fun nextRand(): Float {
            seed = (seed * 16807L) % 2147483647L
            return seed.toFloat() / 2147483647f
        }

        val sky = intArrayOf(
            0xFF5EC2F2.toInt(),
            0xFF72CBF4.toInt(),
            0xFF88D4F6.toInt(),
            0xFFA0DDF8.toInt(),
            0xFFB8E7FA.toInt(),
            0xFFCFEFFB.toInt(),
        )
        for (i in sky.indices) {
            paint.color = sky[i]
            canvas.drawRect(0f, i * 17f, GAME_W.toFloat(), (i + 1) * 17f, paint)
        }
        paint.color = 0xFFCFEFFB.toInt()
        canvas.drawRect(0f, 100f, GAME_W.toFloat(), 130f, paint)

        val clouds = arrayOf(30 to 46, 104 to 38, 170 to 52, 232 to 40)
        for ((cx, cy) in clouds) {
            blob(canvas, paint, cx.toFloat(), cy.toFloat(), 5, 0xFFFFFFFF.toInt())
            blob(canvas, paint, (cx + 7).toFloat(), (cy + 1).toFloat(), 6, 0xFFFFFFFF.toInt())
            blob(canvas, paint, (cx - 6).toFloat(), (cy + 2).toFloat(), 4, 0xFFFFFFFF.toInt())
            paint.color = 0xFFDDF3FC.toInt()
            canvas.drawRect((cx - 10).toFloat(), (cy + 5).toFloat(), (cx + 14).toFloat(), (cy + 7).toFloat(), paint)
        }

        paint.color = 0xFF9BD46F.toInt()
        for (x in 0 until GAME_W) {
            val h = 94 + (sin(x / 23.0) * 5.0 + sin(x / 9.0) * 2.0).roundToInt()
            canvas.drawRect(x.toFloat(), h.toFloat(), (x + 1).toFloat(), GROUND_Y.toFloat(), paint)
        }
        paint.color = 0xFF7CC257.toInt()
        for (x in 0 until GAME_W) {
            val h = 106 + (sin(x / 17.0 + 2.0) * 4.0 + sin(x / 7.0) * 1.5).roundToInt()
            canvas.drawRect(x.toFloat(), h.toFloat(), (x + 1).toFloat(), GROUND_Y.toFloat(), paint)
        }

        for (i in 0 until 14) {
            val x = nextRand() * GAME_W
            val y = 100f + nextRand() * 14f
            blob(canvas, paint, x, y, 3, 0xFF5AA83E.toInt())
            paint.color = 0xFFFF9A1F.toInt()
            val ix = x.toInt().toFloat()
            val iy = (y - 1f).toInt().toFloat()
            canvas.drawRect(ix, iy, ix + 1f, iy + 1f, paint)
        }

        for (tx in intArrayOf(58, 198)) {
            paint.color = 0xFF6B3B1A.toInt()
            canvas.drawRect((tx - 5).toFloat(), 14f, (tx + 5).toFloat(), GROUND_Y.toFloat(), paint)
            paint.color = 0xFF4A2810.toInt()
            canvas.drawRect((tx - 5).toFloat(), 14f, (tx - 3).toFloat(), GROUND_Y.toFloat(), paint)
            canvas.drawRect((tx + 4).toFloat(), 14f, (tx + 5).toFloat(), GROUND_Y.toFloat(), paint)
            for (y in 26 until GROUND_Y - 2 step 7) {
                val ox = tx - 2 + (((y / 7) % 2) * 2)
                canvas.drawRect(ox.toFloat(), y.toFloat(), (ox + 2).toFloat(), (y + 1).toFloat(), paint)
            }
            paint.color = 0xFF8A5228.toInt()
            canvas.drawRect((tx - 1).toFloat(), 14f, tx.toFloat(), GROUND_Y.toFloat(), paint)
            paint.color = 0xFF4A2810.toInt()
            canvas.drawRect((tx - 8).toFloat(), (GROUND_Y - 3).toFloat(), (tx - 5).toFloat(), GROUND_Y.toFloat(), paint)
            canvas.drawRect((tx + 5).toFloat(), (GROUND_Y - 2).toFloat(), (tx + 9).toFloat(), GROUND_Y.toFloat(), paint)
        }

        // Central brick wall
        paint.color = 0xFF9A948C.toInt()
        canvas.drawRect(123f, 100f, 133f, GROUND_Y.toFloat(), paint)
        paint.color = 0xFF6B665F.toInt()
        for (y in 100 until GROUND_Y step 4) {
            canvas.drawRect(123f, y.toFloat(), 133f, (y + 1).toFloat(), paint)
            val mx = if ((y / 4) % 2 != 0) 126 else 129
            canvas.drawRect(mx.toFloat(), y.toFloat(), (mx + 1).toFloat(), (y + 4).toFloat(), paint)
        }
        paint.color = 0xFFC9C3BA.toInt()
        canvas.drawRect(121f, 97f, 135f, 100f, paint)
        paint.color = 0xFF6B665F.toInt()
        canvas.drawRect(121f, 100f, 135f, 101f, paint)

        // Grass & soil
        paint.color = 0xFF3FA83A.toInt()
        canvas.drawRect(0f, GROUND_Y.toFloat(), GAME_W.toFloat(), (GROUND_Y + 4).toFloat(), paint)
        paint.color = 0xFF5CC24A.toInt()
        for (x in 0 until GAME_W step 3) {
            val gx = x + (nextRand() * 2f).toInt()
            val gh = 1 + (nextRand() * 2f).toInt()
            canvas.drawRect(gx.toFloat(), (GROUND_Y - 1).toFloat(), (gx + 1).toFloat(), (GROUND_Y - 1 + gh).toFloat(), paint)
        }
        paint.color = 0xFF7A4A22.toInt()
        canvas.drawRect(0f, (GROUND_Y + 4).toFloat(), GAME_W.toFloat(), GAME_H.toFloat(), paint)
        for (i in 0 until 120) {
            paint.color = if (nextRand() < 0.5f) 0xFF5A3311.toInt() else 0xFF9A6232.toInt()
            val sx = (nextRand() * GAME_W).toInt()
            val sy = GROUND_Y + 4 + (nextRand() * 12f).toInt()
            canvas.drawRect(sx.toFloat(), sy.toFloat(), (sx + 1).toFloat(), (sy + 1).toFloat(), paint)
        }
        paint.color = 0xFF4A2810.toInt()
        canvas.drawRect(0f, (GROUND_Y + 5).toFloat(), GAME_W.toFloat(), (GROUND_Y + 6).toFloat(), paint)

        return bmp
    }

    private fun buildTopCanopy(): Bitmap {
        val bmp = Bitmap.createBitmap(GAME_W, GAME_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint().apply { isAntiAlias = false }
        var seed = 97L
        fun nextRand(): Float {
            seed = (seed * 16807L) % 2147483647L
            return seed.toFloat() / 2147483647f
        }
        val leaf = intArrayOf(
            0xFF1F6B22.toInt(),
            0xFF2D8A2E.toInt(),
            0xFF3FA83A.toInt(),
            0xFF5CC24A.toInt(),
        )
        for (i in 0 until 80) blob(canvas, paint, nextRand() * GAME_W, nextRand() * 12f + 2f, 6 + (nextRand() * 9f).toInt(), leaf[0])
        for (i in 0 until 80) blob(canvas, paint, nextRand() * GAME_W, nextRand() * 9f, 4 + (nextRand() * 7f).toInt(), leaf[1])
        for (i in 0 until 60) blob(canvas, paint, nextRand() * GAME_W, nextRand() * 6f - 1f, 3 + (nextRand() * 5f).toInt(), leaf[2])
        paint.color = leaf[3]
        for (i in 0 until 200) {
            val lx = (nextRand() * GAME_W).toInt()
            val ly = (nextRand() * 14f).toInt()
            canvas.drawRect(lx.toFloat(), ly.toFloat(), (lx + 1).toFloat(), (ly + 1).toFloat(), paint)
        }
        for (i in 0 until 26) {
            val ox = (nextRand() * GAME_W).toInt()
            val oy = (nextRand() * 16f + 2f).toInt()
            paint.color = 0xFFD9580F.toInt()
            canvas.drawRect(ox.toFloat(), oy.toFloat(), (ox + 3).toFloat(), (oy + 3).toFloat(), paint)
            paint.color = 0xFFFF9A1F.toInt()
            canvas.drawRect(ox.toFloat(), oy.toFloat(), (ox + 2).toFloat(), (oy + 2).toFloat(), paint)
        }
        return bmp
    }

    private fun buildPreview(): Bitmap {
        val bmp = Bitmap.createBitmap(GAME_W, GAME_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
        canvas.drawBitmap(bg, 0f, 0f, paint)
        canvas.drawBitmap(orange, 32f, 52f, paint)
        canvas.drawBitmap(gold, 86f, 70f, paint)
        canvas.drawBitmap(bomb, 168f, 56f, paint)
        canvas.drawBitmap(orange, 218f, 80f, paint)
        canvas.drawBitmap(top, 0f, 0f, paint)
        canvas.drawBitmap(body[0][0], 52f, (GROUND_Y - 11).toFloat(), paint)
        canvas.drawBitmap(basket, 51f, (GROUND_Y - 15).toFloat(), paint)
        canvas.drawBitmap(body[1][0], 192f, (GROUND_Y - 11).toFloat(), paint)
        canvas.drawBitmap(bomb, 195f, 106f, paint)
        canvas.drawBitmap(basket, 191f, (GROUND_Y - 15).toFloat(), paint)
        paint.color = 0x8C2A1408.toInt()
        canvas.drawRect(0f, (GROUND_Y + 6).toFloat(), GAME_W.toFloat(), GAME_H.toFloat(), paint)
        drawPixelText(canvas, paint, "GUERRA DE NARANJAS", GAME_W / 2f, 34f, 0xFFFFF27A.toInt(), 2, 'c')
        return bmp
    }

    private fun blob(canvas: Canvas, paint: Paint, cx: Float, cy: Float, r: Int, color: Int) {
        paint.color = color
        for (dy in -r..r) {
            val w = sqrt((r * r - dy * dy).toDouble()).toFloat()
            val left = (cx - w).roundToInt().toFloat()
            val right = (cx + w).roundToInt().toFloat()
            val top = (cy + dy).roundToInt().toFloat()
            canvas.drawRect(left, top, right, top + 1f, paint)
        }
    }

    companion object {
        const val GAME_W = 256
        const val GAME_H = 144
        const val GROUND_Y = 128

        private val PAL = mapOf(
            'B' to 0xFF5A3311.toInt(),
            'b' to 0xFFC07A32.toInt(),
            's' to 0xFFF4C28E.toInt(),
            'k' to 0xFF1A0D05.toInt(),
            'h' to 0xFF6B3B1A.toInt(),
            'd' to 0xFF3A2410.toInt(),
            'O' to 0xFFFF9A1F.toInt(),
            'o' to 0xFFD9580F.toInt(),
            'W' to 0xFFFFE9B0.toInt(),
            'g' to 0xFF5CC24A.toInt(),
            'G' to 0xFF1F6B22.toInt(),
            'r' to 0xFF7A0E0E.toInt(),
            'R' to 0xFFE0261A.toInt(),
            'f' to 0xFFD8C8A0.toInt(),
            'Y' to 0xFFFFE14A.toInt(),
            'n' to 0xFFC98A00.toInt(),
        )

        private val PLAYER_COLORS = arrayOf(
            mapOf('c' to 0xFFFFD23F.toInt(), 'p' to 0xFF2F6FD6.toInt()),
            mapOf('c' to 0xFFFF9BD2.toInt(), 'p' to 0xFF8A3FC8.toInt()),
        )

        private val BODY_TOP = listOf(
            ".s.hhhhhh.s.",
            ".shhhhhhhhs.",
            ".s.ssssss.s.",
            ".s.skssks.s.",
            ".c.ssssss.c.",
            ".ccppppppcc.",
            "..cppppppc..",
            "...pppppp...",
        )

        private val LEGS = arrayOf(
            listOf("...pp..pp...", "...pp..pp...", "..ddd..ddd.."),
            listOf("..pp....pp..", "..pp....pp..", ".ddd....ddd."),
        )

        private val BASKET = listOf(
            "BBBBBBBBBBBBBB",
            "BbBbBbBbBbBbBB",
            ".BbBbBbBbBbBb.",
            ".bBbBbBbBbBbB.",
            "..BBBBBBBBBB..",
        )

        private val ORANGE = listOf(
            "...Gg..",
            ".oOOOo.",
            "oOWWOOo",
            "oOWOOOo",
            "oOOOOOo",
            "ooOOOoo",
            ".ooooo.",
        )

        private val BOMB = listOf(
            "....f..",
            "...f...",
            ".rRRRr.",
            "rRWRRRr",
            "rkRRRkr",
            "rRkkkRr",
            "rrRRRrr",
            ".rrrrr.",
        )

        private val HEART = listOf(
            ".R.R.",
            "RRRRR",
            "RRRRR",
            ".RRR.",
            "..R..",
        )

        private val FONT: Map<Char, String> = mapOf(
            'A' to "010101111101101", 'B' to "110101110101110", 'C' to "011100100100011",
            'D' to "110101101101110", 'E' to "111100110100111", 'F' to "111100110100100",
            'G' to "011100101101011", 'H' to "101101111101101", 'I' to "111010010010111",
            'J' to "001001001101010", 'K' to "101101110101101", 'L' to "100100100100111",
            'M' to "101111101101101", 'N' to "101111111101101", 'O' to "010101101101010",
            'P' to "110101110100100", 'Q' to "010101101110011", 'R' to "110101110101101",
            'S' to "011100010001110", 'T' to "111010010010010", 'U' to "101101101101111",
            'V' to "101101101101010", 'W' to "101101111111101", 'X' to "101101010101101",
            'Y' to "101101010010010", 'Z' to "111001010100111",
            '0' to "111101101101111", '1' to "010110010010111", '2' to "110001010100111",
            '3' to "110001010001110", '4' to "101101111001001", '5' to "111100110001110",
            '6' to "011100111101111", '7' to "111001010010010", '8' to "111101111101111",
            '9' to "111101111001110",
            '!' to "010010010000010", '?' to "110001010000010", ':' to "000010000010000",
            '-' to "000000111000000", '.' to "000000000000010", '/' to "001001010100100",
            '+' to "000010111010000", '<' to "001010100010001", '>' to "100010001010100",
        )

        private val DIACRITICS = Regex("\\p{Mn}+")

        fun drawPixelText(
            canvas: Canvas,
            paint: Paint,
            raw: String,
            x: Float,
            y: Float,
            color: Int = 0xFFFFFFFF.toInt(),
            scale: Int = 1,
            align: Char = 'l',
            shadowColor: Int? = 0xFF2A1408.toInt(),
        ) {
            val clean = Normalizer.normalize(raw.uppercase(), Normalizer.Form.NFD)
                .replace(DIACRITICS, "")
            if (clean.isEmpty()) return
            val w = clean.length * 4 * scale - scale
            var dx = x
            if (align == 'c') dx -= floor(w / 2f)
            else if (align == 'r') dx -= w
            val rx = dx.roundToInt()
            val ry = y.roundToInt()

            fun drawPass(ox: Int, oy: Int, c: Int) {
                paint.color = c
                for (i in clean.indices) {
                    val glyph = FONT[clean[i]] ?: continue
                    val baseX = ox + i * 4 * scale
                    for (k in 0 until 15) {
                        if (glyph[k] == '1') {
                            val gx = (baseX + (k % 3) * scale).toFloat()
                            val gy = (oy + (k / 3) * scale).toFloat()
                            canvas.drawRect(gx, gy, gx + scale, gy + scale, paint)
                        }
                    }
                }
            }
            if (shadowColor != null) drawPass(rx + 1, ry + 1, shadowColor)
            drawPass(rx, ry, color)
        }
    }
}
