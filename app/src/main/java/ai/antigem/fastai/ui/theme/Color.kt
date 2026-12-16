package ai.antigem.fastai.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Effective-dark flag for the palette below. The app's screens reference the
 * palette colors directly (not via MaterialTheme), so the Light/Dark/System
 * appearance setting works by flipping this flag: [FastAiTheme] sets it
 * during composition — before its content composes — and every palette
 * property is a computed getter that reads it. Changing the theme mode
 * recomposes the whole tree through FastAiApp's state, so all screens pick
 * up the new palette in the same pass.
 */
object ThemeState {
    @Volatile
    var isLight: Boolean = false
}

// --- v2.4 Minimal Professional palette (user-approved plan 2026-12-12):
// no neon glow, clean white/dark, green accent #0FB86A.
// Light BG #FFFFFF, Light Card #F5F7F6, Dark BG #111827,
// Dark Card #1F2937, Primary #0FB86A, Secondary #6B7280. ---
private val BackgroundDarkColor = Color(0xFF111827)
private val SurfaceDarkColor = Color(0xFF1F2937)
private val CardBorderDarkColor = Color(0xFF374151)
private val SurfaceVariantDarkColor = Color(0xFF273449)
private val TextPrimaryDarkColor = Color(0xFFF9FAFB)
private val TextSecondaryDarkColor = Color(0xFF9CA3AF)
private val TextTertiaryDarkColor = Color(0xFF6B7280)

private val BackgroundLightColor = Color(0xFFFFFFFF)
private val SurfaceLightColor = Color(0xFFF5F7F6)
private val CardBorderLightColor = Color(0xFFE4E4E4)
private val SurfaceVariantLightColor = Color(0xFFEDF1EF)
private val TextPrimaryLightColor = Color(0xFF111111)
private val TextSecondaryLightColor = Color(0xFF6B7280)
private val TextTertiaryLightColor = Color(0xFF9CA3AF)

val BackgroundDark: Color get() = if (ThemeState.isLight) BackgroundLightColor else BackgroundDarkColor
val SurfaceDark: Color get() = if (ThemeState.isLight) SurfaceLightColor else SurfaceDarkColor
val CardBorder: Color get() = if (ThemeState.isLight) CardBorderLightColor else CardBorderDarkColor
val SurfaceVariantDark: Color get() = if (ThemeState.isLight) SurfaceVariantLightColor else SurfaceVariantDarkColor

// Accent family (names kept for call-site compatibility): the prototype's
// single green accent replaces the old neon cyan/purple/pink everywhere.
val NeonCyan = Color(0xFF0FB86A)
val NeonPurple = Color(0xFF0A9D58)
val NeonPink = Color(0xFF34D399)
val AccentGreen = Color(0xFF0FB86A)

val TextPrimary: Color get() = if (ThemeState.isLight) TextPrimaryLightColor else TextPrimaryDarkColor
val TextSecondary: Color get() = if (ThemeState.isLight) TextSecondaryLightColor else TextSecondaryDarkColor
val TextTertiary: Color get() = if (ThemeState.isLight) TextTertiaryLightColor else TextTertiaryDarkColor

val ErrorRed = Color(0xFFEF4444)
val SuccessGreen = Color(0xFF10B981)

val FastAiGradient = Brush.horizontalGradient(
    colors = listOf(NeonCyan, NeonPurple, NeonPink)
)

val CyanPurpleGradient = Brush.horizontalGradient(
    colors = listOf(NeonCyan, NeonPurple)
)

val PurplePinkGradient = Brush.horizontalGradient(
    colors = listOf(NeonPurple, NeonPink)
)

val CardGlassGradient: Brush
    get() = Brush.verticalGradient(
        colors = listOf(
            SurfaceDark.copy(alpha = 0.95f),
            BackgroundDark.copy(alpha = 0.90f)
        )
    )
