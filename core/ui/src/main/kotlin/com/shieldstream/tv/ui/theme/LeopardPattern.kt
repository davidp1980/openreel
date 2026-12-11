package com.shieldstream.tv.ui.theme

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shieldstream.tv.model.AppTheme
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class LeopardTilePalette(
    val base: Int,
    val inner: Int,
    val innerHighlight: Int,
    val ring: Int,
    val spot: Int,
)

internal object LeopardPalettes {
    val Background = LeopardTilePalette(
        base = 0xFF210614.toInt(),
        inner = 0xFF5E163D.toInt(),
        innerHighlight = 0xFF7A1F50.toInt(),
        ring = 0xFF0E0209.toInt(),
        spot = 0xFF14030C.toInt(),
    )

    val Accent = LeopardTilePalette(
        base = 0xFFFF5CAD.toInt(),
        inner = 0xFFFFA6D6.toInt(),
        innerHighlight = 0xFFFFC2E3.toInt(),
        ring = 0xFF420625.toInt(),
        spot = 0xFF570932.toInt(),
    )
}

private data class RosetteSpec(
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
    val angle: Float,
    val phase: Float,
    val gapA: Float,
    val gapB: Float,
)

private data class SpotSpec(
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
    val angle: Float,
)

private val Rosettes = listOf(
    RosetteSpec(0.12f, 0.11f, 0.082f, 0.064f, 0.35f, 0.2f, 0.7f, 3.8f),
    RosetteSpec(0.39f, 0.14f, 0.078f, 0.068f, -0.45f, 1.3f, 2.1f, 5.1f),
    RosetteSpec(0.66f, 0.09f, 0.088f, 0.062f, 0.75f, 2.5f, 1.2f, 4.3f),
    RosetteSpec(0.90f, 0.18f, 0.076f, 0.066f, -0.20f, 3.1f, 0.4f, 3.4f),
    RosetteSpec(0.24f, 0.36f, 0.086f, 0.067f, -0.60f, 0.9f, 1.8f, 4.9f),
    RosetteSpec(0.53f, 0.34f, 0.074f, 0.063f, 0.50f, 2.1f, 0.2f, 3.3f),
    RosetteSpec(0.80f, 0.41f, 0.084f, 0.069f, -0.30f, 4.0f, 2.5f, 5.5f),
    RosetteSpec(0.08f, 0.60f, 0.079f, 0.062f, 0.85f, 1.7f, 1.0f, 4.1f),
    RosetteSpec(0.36f, 0.63f, 0.085f, 0.065f, -0.15f, 3.6f, 2.3f, 5.3f),
    RosetteSpec(0.65f, 0.59f, 0.080f, 0.070f, 0.40f, 0.5f, 0.8f, 3.9f),
    RosetteSpec(0.92f, 0.67f, 0.077f, 0.060f, -0.75f, 2.9f, 1.6f, 4.7f),
    RosetteSpec(0.18f, 0.86f, 0.083f, 0.066f, 0.25f, 4.3f, 2.8f, 5.8f),
    RosetteSpec(0.49f, 0.88f, 0.087f, 0.064f, -0.50f, 1.1f, 0.5f, 3.6f),
    RosetteSpec(0.77f, 0.86f, 0.075f, 0.067f, 0.65f, 3.4f, 1.9f, 4.8f),
)

private val SmallSpots = listOf(
    SpotSpec(0.26f, 0.05f, 0.028f, 0.021f, 0.3f),
    SpotSpec(0.53f, 0.22f, 0.025f, 0.020f, -0.5f),
    SpotSpec(0.79f, 0.25f, 0.029f, 0.022f, 0.8f),
    SpotSpec(0.06f, 0.35f, 0.024f, 0.019f, -0.2f),
    SpotSpec(0.40f, 0.48f, 0.030f, 0.021f, 0.4f),
    SpotSpec(0.68f, 0.46f, 0.026f, 0.020f, -0.7f),
    SpotSpec(0.22f, 0.54f, 0.025f, 0.019f, 0.6f),
    SpotSpec(0.51f, 0.72f, 0.028f, 0.022f, -0.3f),
    SpotSpec(0.81f, 0.72f, 0.024f, 0.019f, 0.2f),
    SpotSpec(0.04f, 0.80f, 0.027f, 0.020f, -0.6f),
    SpotSpec(0.33f, 0.79f, 0.025f, 0.021f, 0.9f),
    SpotSpec(0.63f, 0.97f, 0.029f, 0.020f, -0.4f),
)

/**
 * Generates an opaque [size]×[size] ARGB pixel buffer containing a seamless, anti-aliased
 * pink leopard rosette pattern suitable for repeated tiling.
 */
internal fun generateLeopardTilePixels(size: Int, palette: LeopardTilePalette): IntArray {
    require(size > 0)
    val pixels = IntArray(size * size)
    val baseR = (palette.base ushr 16) and 0xFF
    val baseG = (palette.base ushr 8) and 0xFF
    val baseB = palette.base and 0xFF

    val inR = (palette.inner ushr 16) and 0xFF
    val inG = (palette.inner ushr 8) and 0xFF
    val inB = palette.inner and 0xFF

    val hiR = (palette.innerHighlight ushr 16) and 0xFF
    val hiG = (palette.innerHighlight ushr 8) and 0xFF
    val hiB = palette.innerHighlight and 0xFF

    val ringR = (palette.ring ushr 16) and 0xFF
    val ringG = (palette.ring ushr 8) and 0xFF
    val ringB = palette.ring and 0xFF

    val spotR = (palette.spot ushr 16) and 0xFF
    val spotG = (palette.spot ushr 8) and 0xFF
    val spotB = palette.spot and 0xFF

    val feather = 1.6f / size
    val invSize = 1f / size

    for (py in 0 until size) {
        val ny = (py + 0.5f) * invSize
        val rowOffset = py * size
        for (px in 0 until size) {
            val nx = (px + 0.5f) * invSize
            var r = baseR.toFloat()
            var g = baseG.toFloat()
            var b = baseB.toFloat()

            for (rosette in Rosettes) {
                val dx = wrappedDelta(nx, rosette.cx)
                val dy = wrappedDelta(ny, rosette.cy)
                val bound = maxOf(rosette.rx, rosette.ry) * 1.45f
                if (dx < -bound || dx > bound || dy < -bound || dy > bound) continue

                val cosA = cos(rosette.angle)
                val sinA = sin(rosette.angle)
                val u = dx * cosA + dy * sinA
                val v = -dx * sinA + dy * cosA
                val ellip = sqrt((u / rosette.rx) * (u / rosette.rx) + (v / rosette.ry) * (v / rosette.ry))
                if (ellip > 1.38f) continue

                val theta = atan2(v, u)
                val wobble = 0.085f * sin(3f * theta + rosette.phase) + 0.055f * cos(2f * theta - rosette.phase)
                val rw = ellip + wobble
                val aa = feather / maxOf(rosette.rx, rosette.ry)

                val innerAlpha = smoothStep(0.76f + aa, 0.76f - aa, rw)
                if (innerAlpha > 0f) {
                    val hiBlend = (0.5f + 0.5f * cos(theta + rosette.phase)).coerceIn(0f, 1f) * 0.45f
                    val centerR = inR * (1f - hiBlend) + hiR * hiBlend
                    val centerG = inG * (1f - hiBlend) + hiG * hiBlend
                    val centerB = inB * (1f - hiBlend) + hiB * hiBlend
                    r = r * (1f - innerAlpha) + centerR * innerAlpha
                    g = g * (1f - innerAlpha) + centerG * innerAlpha
                    b = b * (1f - innerAlpha) + centerB * innerAlpha
                }

                val outerBand = smoothStep(0.66f - aa, 0.66f + aa, rw) *
                    smoothStep(1.12f + aa, 1.12f - aa, rw)
                if (outerBand > 0f) {
                    val gapFactor = angleGapFactor(theta, rosette.gapA) * angleGapFactor(theta, rosette.gapB)
                    val ringAlpha = outerBand * gapFactor
                    if (ringAlpha > 0f) {
                        r = r * (1f - ringAlpha) + ringR * ringAlpha
                        g = g * (1f - ringAlpha) + ringG * ringAlpha
                        b = b * (1f - ringAlpha) + ringB * ringAlpha
                    }
                }
            }

            for (spot in SmallSpots) {
                val dx = wrappedDelta(nx, spot.cx)
                val dy = wrappedDelta(ny, spot.cy)
                val bound = maxOf(spot.rx, spot.ry) * 1.4f
                if (dx < -bound || dx > bound || dy < -bound || dy > bound) continue

                val cosA = cos(spot.angle)
                val sinA = sin(spot.angle)
                val u = dx * cosA + dy * sinA
                val v = -dx * sinA + dy * cosA
                val ellip = sqrt((u / spot.rx) * (u / spot.rx) + (v / spot.ry) * (v / spot.ry))
                val aa = feather / maxOf(spot.rx, spot.ry)
                val spotAlpha = smoothStep(1.0f + aa, 1.0f - aa, ellip)
                if (spotAlpha > 0f) {
                    r = r * (1f - spotAlpha) + spotR * spotAlpha
                    g = g * (1f - spotAlpha) + spotG * spotAlpha
                    b = b * (1f - spotAlpha) + spotB * spotAlpha
                }
            }

            pixels[rowOffset + px] = (0xFF shl 24) or
                ((r + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                ((g + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                (b + 0.5f).toInt().coerceIn(0, 255)
        }
    }
    return pixels
}

private fun wrappedDelta(a: Float, b: Float): Float {
    var d = a - b
    if (d > 0.5f) d -= 1f
    if (d < -0.5f) d += 1f
    return d
}

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val span = edge1 - edge0
    if (span == 0f) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun angleGapFactor(theta: Float, gapCenter: Float): Float {
    var diff = (theta - gapCenter) % (2f * Math.PI.toFloat())
    if (diff < -Math.PI.toFloat()) diff += 2f * Math.PI.toFloat()
    if (diff > Math.PI.toFloat()) diff -= 2f * Math.PI.toFloat()
    val dist = kotlin.math.abs(diff)
    return smoothStep(0.24f, 0.56f, dist)
}

object LeopardTiles {
    const val BACKGROUND_SIZE = 160
    const val SOFT_BACKGROUND_SIZE = 96
    const val ACCENT_SIZE = 96

    val backgroundPixels160: IntArray by lazy {
        generateLeopardTilePixels(BACKGROUND_SIZE, LeopardPalettes.Background)
    }

    val backgroundPixels96: IntArray by lazy {
        generateLeopardTilePixels(SOFT_BACKGROUND_SIZE, LeopardPalettes.Background)
    }

    val accentPixels96: IntArray by lazy {
        generateLeopardTilePixels(ACCENT_SIZE, LeopardPalettes.Accent)
    }

    val backgroundImageBitmap: ImageBitmap by lazy {
        pixelsToImageBitmap(backgroundPixels160, BACKGROUND_SIZE)
    }

    val accentImageBitmap: ImageBitmap by lazy {
        pixelsToImageBitmap(accentPixels96, ACCENT_SIZE)
    }

    val backgroundBrush: Brush by lazy {
        ShaderBrush(ImageShader(backgroundImageBitmap, TileMode.Repeated, TileMode.Repeated))
    }

    val accentBrush: Brush by lazy {
        ShaderBrush(ImageShader(accentImageBitmap, TileMode.Repeated, TileMode.Repeated))
    }

    private fun pixelsToImageBitmap(pixels: IntArray, size: Int): ImageBitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        bitmap.setHasAlpha(false)
        return bitmap.asImageBitmap()
    }
}

@Composable
@ReadOnlyComposable
fun isAliTheme(): Boolean = LocalAppTheme.current == AppTheme.ALI

@Composable
fun Modifier.themedScreenBackground(raised: Boolean = false): Modifier = when {
    isAliTheme() -> background(LeopardTiles.backgroundBrush)
    raised -> background(Brush.verticalGradient(listOf(AppColors.BackgroundRaised, AppColors.Background)))
    else -> background(AppColors.Background)
}

@Composable
fun Modifier.leopardFocusBorder(
    focused: Boolean,
    shape: Shape,
    defaultWidth: Dp = 2.dp,
    aliWidth: Dp = 3.dp,
): Modifier {
    if (!focused) return this
    return if (isAliTheme()) {
        border(aliWidth, LeopardTiles.accentBrush, shape)
    } else if (defaultWidth > 0.dp) {
        border(defaultWidth, AppColors.FocusRing, shape)
    } else {
        this
    }
}

@Composable
@ReadOnlyComposable
fun leopardAccentBrushOrNull(): Brush? = if (isAliTheme()) LeopardTiles.accentBrush else null
