package ai.antigem.fastai.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import ai.antigem.fastai.data.local.ThemeMode

// Fixed palette tokens for the Material schemes (the dynamic screen palette
// lives in Color.kt and follows ThemeState).
private val ColorTokensDarkBackground = androidx.compose.ui.graphics.Color(0xFF212121)
private val ColorTokensDarkSurface = androidx.compose.ui.graphics.Color(0xFF2B2B2B)
private val ColorTokensDarkSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF333333)
private val ColorTokensDarkBorder = androidx.compose.ui.graphics.Color(0xFF3B3B3B)
private val ColorTokensLightBackground = androidx.compose.ui.graphics.Color(0xFFFAFAFA)
private val ColorTokensLightSurface = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
private val ColorTokensLightSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFF0F0F0)
private val ColorTokensLightBorder = androidx.compose.ui.graphics.Color(0xFFE4E4E4)
private val TextPrimaryDarkToken = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
private val TextPrimaryLightToken = androidx.compose.ui.graphics.Color(0xFF111111)

private val DarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    secondary = NeonPurple,
    tertiary = NeonPink,
    background = ColorTokensDarkBackground,
    surface = ColorTokensDarkSurface,
    surfaceVariant = ColorTokensDarkSurfaceVariant,
    onPrimary = ColorTokensDarkBackground,
    onSecondary = TextPrimaryDarkToken,
    onTertiary = TextPrimaryDarkToken,
    onBackground = TextPrimaryDarkToken,
    onSurface = TextPrimaryDarkToken,
    outline = ColorTokensDarkBorder
)

private val LightColorScheme = lightColorScheme(
    primary = NeonPurple,
    secondary = NeonCyan,
    tertiary = NeonPink,
    background = ColorTokensLightBackground,
    surface = ColorTokensLightSurface,
    surfaceVariant = ColorTokensLightSurfaceVariant,
    onPrimary = TextPrimaryDarkToken,
    onSecondary = ColorTokensDarkBackground,
    onTertiary = ColorTokensDarkBackground,
    onBackground = TextPrimaryLightToken,
    onSurface = TextPrimaryLightToken,
    outline = ColorTokensLightBorder
)

/**
 * Unwraps a [Context] chain looking for an [Activity]. Returns null when the
 * composition lives outside an Activity — e.g. inside AvatarOverlayService,
 * where the ComposeView's context is the Service itself. The old code did a
 * hard `as Activity` cast here, which threw ClassCastException and crashed
 * the whole app the moment the floating-avatar overlay composed this theme
 * (the Live Chat crash).
 */
private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun FastAiTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    // Flip the dynamic screen palette BEFORE content composes, so every
    // screen that reads BackgroundDark/TextPrimary/etc. sees the new values
    // in this same composition pass.
    ThemeState.isLight = !darkTheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            // Only an Activity has a window to tint; in a Service overlay
            // there is none, so skip instead of crashing.
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val barColor = if (darkTheme) ColorTokensDarkBackground else ColorTokensLightBackground
            window.statusBarColor = barColor.toArgb()
            window.navigationBarColor = barColor.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content
    )
}
