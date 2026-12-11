package com.shieldstream.tv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.shieldstream.tv.model.AppTheme

/** Immutable palette backing [AppColors] and [CalendarColors] for the active [AppTheme]. */
data class AppColorPalette(
    val background: Color,
    val backgroundRaised: Color,
    val surface: Color,
    val surfaceFocused: Color,
    val field: Color,
    val placeholder: Color,
    val accent: Color,
    val onAccent: Color,
    val highlight: Color,
    val alert: Color,
    val pillScrim: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val focusRing: Color,
    val selectedRing: Color,
    val controlSelected: Color,
    val controlIdle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textOutside: Color,
)

val DefaultColorPalette = AppColorPalette(
    background = Color.Black,
    backgroundRaised = Color(0xFF141416),
    surface = Color(0xFF1A1A1D),
    surfaceFocused = Color(0xFF2A2A2E),
    field = Color(0xFF101012),
    placeholder = Color(0xFF232327),
    accent = Color.White,
    onAccent = Color.Black,
    highlight = Color(0xFFF2B65A),
    alert = Color(0xFFE50914),
    pillScrim = Color.Black.copy(alpha = 0.62f),
    success = Color(0xFF46D369),
    warning = Color(0xFFF5B83D),
    error = Color(0xFFFF5A5F),
    focusRing = Color.White.copy(alpha = 0.88f),
    selectedRing = Color.White.copy(alpha = 0.35f),
    controlSelected = Color.White.copy(alpha = 0.22f),
    controlIdle = Color.White.copy(alpha = 0.08f),
    textPrimary = Color.White,
    textSecondary = Color.White.copy(alpha = 0.6f),
    textOutside = Color.White.copy(alpha = 0.5f),
)

val AliColorPalette = AppColorPalette(
    background = Color(0xFF1F0614),
    backgroundRaised = Color(0xFF3A0D27),
    surface = Color(0xFF471231),
    surfaceFocused = Color(0xFF731E4E),
    field = Color(0xFF2B091D),
    placeholder = Color(0xFF56173B),
    accent = Color(0xFFFF4DA6),
    onAccent = Color.White,
    highlight = Color(0xFFFF9BD2),
    alert = Color(0xFFE50914),
    pillScrim = Color(0xFF2B061B).copy(alpha = 0.74f),
    success = Color(0xFF46D369),
    warning = Color(0xFFF5B83D),
    error = Color(0xFFFF5A5F),
    focusRing = Color(0xFFFF66B8),
    selectedRing = Color(0xFFFF9BD2).copy(alpha = 0.48f),
    controlSelected = Color(0xFFFF4DA6).copy(alpha = 0.34f),
    controlIdle = Color(0xFFFF8AC8).copy(alpha = 0.16f),
    textPrimary = Color(0xFFFFF4FA),
    textSecondary = Color(0xFFFFD6EC).copy(alpha = 0.72f),
    textOutside = Color(0xFFFFB8DF).copy(alpha = 0.48f),
)

val LocalAppTheme = staticCompositionLocalOf { AppTheme.DEFAULT }
val LocalAppColors = staticCompositionLocalOf { DefaultColorPalette }

/**
 * Shared colour tokens resolved dynamically from [LocalAppColors].
 */
object AppColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.background
    val BackgroundRaised: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.backgroundRaised
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.surface
    val SurfaceFocused: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.surfaceFocused
    val Field: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.field
    val Placeholder: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.placeholder
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.accent
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.onAccent
    val Highlight: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.highlight
    val Alert: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.alert
    val PillScrim: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.pillScrim
    val Success: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.success
    val Warning: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.warning
    val Error: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.error
    val FocusRing: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.focusRing
    val ControlSelected: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.controlSelected
    val ControlIdle: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.controlIdle
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textSecondary
}

/**
 * Calendar screen roles, mapped onto [LocalAppColors] so the screen matches the active theme.
 */
object CalendarColors {
    val Canvas: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.background
    val Cell: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.surface
    val CellSelected: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.surfaceFocused
    val Text: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textSecondary
    val TextOutside: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textOutside
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.accent
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.onAccent
    val ControlSelected: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.controlSelected
    val ControlIdle: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.controlIdle
    val FocusRing: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.focusRing
    val SelectedRing: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.selectedRing
    val EpisodeDot: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textPrimary
    val WatchedDot: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.textSecondary
    val Release: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.highlight
    val Watched: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.success
}

/** Shared corner radii. Use these instead of ad-hoc `RoundedCornerShape` values. */
object AppShapes {
    /** Small labels: age ratings, media badges, "new" tags, checkboxes, skeleton text. */
    val Badge = RoundedCornerShape(4.dp)

    /** Buttons, cards, posters, list rows, keys, and text fields. */
    val Control = RoundedCornerShape(12.dp)

    /** Panels, sheets, and dialogs. */
    val Panel = RoundedCornerShape(20.dp)

    /** Chips, pills, and progress bars. */
    val Pill = RoundedCornerShape(50)
}

/** Shared spacing tokens. */
object AppSpacing {
    /** Horizontal inset from the screen edge for browse screens. */
    val ScreenEdge = 48.dp
}
