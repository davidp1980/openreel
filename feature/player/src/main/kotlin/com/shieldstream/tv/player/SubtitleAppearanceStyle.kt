package com.shieldstream.tv.player

import android.graphics.Color
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitleColor

@OptIn(UnstableApi::class)
internal fun SubtitleView.applySubtitleAppearance(appearance: SubtitleAppearance) {
    val normalized = appearance.normalized()
    setStyle(
        CaptionStyleCompat(
            normalized.textColor.argb.toInt(),
            normalized.backgroundColor.argb.toInt(),
            Color.TRANSPARENT,
            if (normalized.outlineColor == SubtitleColor.TRANSPARENT) {
                CaptionStyleCompat.EDGE_TYPE_NONE
            } else {
                CaptionStyleCompat.EDGE_TYPE_OUTLINE
            },
            normalized.outlineColor.argb.toInt(),
            null,
        ),
    )
    setFractionalTextSize(normalized.sizePercent * BASE_SUBTITLE_SIZE_FRACTION / 100f)
    setBottomPaddingFraction(normalized.verticalPositionPercent / 100f)
    setApplyEmbeddedStyles(normalized.applyEmbeddedStyles)
    setApplyEmbeddedFontSizes(false)
}

/**
 * Media3 draws subtitles inside the video frame by default, so widescreen movies never push them
 * into the black bars. When [fullScreen] is true, reparents [PlayerView.subtitleView] to the root
 * frame so subtitles can sit inside the letterbox area.
 */
@OptIn(UnstableApi::class)
internal fun PlayerView.placeSubtitles(fullScreen: Boolean) {
    val subtitles = subtitleView ?: return
    val contentFrame = findViewById<ViewGroup>(androidx.media3.ui.R.id.exo_content_frame) ?: return
    val target: ViewGroup = if (fullScreen) this else contentFrame
    if (subtitles.parent === target) return
    (subtitles.parent as? ViewGroup)?.removeView(subtitles)
    val params = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    if (fullScreen) {
        addView(subtitles, indexOfChild(contentFrame) + 1, params)
    } else {
        contentFrame.addView(subtitles, params)
    }
}

private const val BASE_SUBTITLE_SIZE_FRACTION = 0.0533f
