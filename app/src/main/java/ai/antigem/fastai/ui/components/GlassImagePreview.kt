package ai.antigem.fastai.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.ui.theme.ThemeState

/**
 * v2.5.1 keyboard/inset fix.
 *
 * The root Scaffold in FastAiApp pads its content above the system
 * navigation bar. Screens that own a bottom input bar need that space
 * back: when the keyboard is open the IME inset is measured from the
 * very bottom of the screen (it already covers the navigation-bar
 * area), so keeping the root bottom padding as well left a floating
 * gap between the input bar and the keyboard.
 *
 * This modifier measures the content taller by exactly the
 * navigation-bar inset and reports the original height, so the
 * content extends into the root's bottom padding area. Pair it with
 * `windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))`
 * on the bottom section: keyboard closed -> input sits above the
 * navigation bar; keyboard open -> input sits directly on top of the
 * keyboard, following the IME animation, with no gap.
 */
@Composable
fun Modifier.extendBelowNavigationBar(): Modifier {
    val extra = WindowInsets.navigationBars.getBottom(
        androidx.compose.ui.platform.LocalDensity.current
    )
    return this.layout { measurable, constraints ->
    val placeable = measurable.measure(
        constraints.copy(
            maxHeight = if (constraints.hasBoundedHeight) {
                constraints.maxHeight + extra
            } else {
                constraints.maxHeight
            }
        )
    )
    layout(placeable.width, minOf(placeable.height, constraints.maxHeight)) {
        placeable.placeRelative(0, 0)
    }
    }
}

/**
 * v2.5.1 glassmorphism image preview bar (user request 2026-12-13).
 *
 * Frosted-glass container for the selected-picture thumbnails:
 * translucent gradient surface, bright rim border, soft shadow and a
 * top sheen line. True backdrop blur is simulated (a real backdrop
 * blur would need a render-effect layer over scrolling content and
 * costs frames on low-end phones like the Redmi 14C); the layered
 * translucency reads as frosted glass in both light and dark themes.
 * Each thumbnail keeps a clean circular ✕ remove badge. No text is
 * shown — exactly as the user asked.
 */
@Composable
fun GlassImagePreviewBar(
    thumbnails: List<ImageBitmap?>,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {}
) {
    val isLight = ThemeState.isLight
    val shape = RoundedCornerShape(22.dp)
    val glassBrush = if (isLight) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.72f),
                Color.White.copy(alpha = 0.42f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.16f),
                Color.White.copy(alpha = 0.07f)
            )
        )
    }
    val rimColor = if (isLight) {
        Color.White.copy(alpha = 0.85f)
    } else {
        Color.White.copy(alpha = 0.30f)
    }
    val thumbBorder = if (isLight) {
        Color.White.copy(alpha = 0.90f)
    } else {
        Color.White.copy(alpha = 0.45f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isLight) 10.dp else 14.dp,
                shape = shape,
                clip = false
            )
            .clip(shape)
            .background(glassBrush)
            .border(1.dp, rimColor, shape)
            .testTag("glass_image_preview")
    ) {
        // Frosted sheen: a soft diagonal highlight across the top.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isLight) 0.35f else 0.12f),
                            Color.Transparent
                        )
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            thumbnails.forEachIndexed { index, thumb ->
                Box {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb,
                            contentDescription = "Attached photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(60.dp)
                                .shadow(4.dp, RoundedCornerShape(16.dp), clip = false)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, thumbBorder, RoundedCornerShape(16.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(1.dp, thumbBorder, RoundedCornerShape(16.dp))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(22.dp)
                            .shadow(3.dp, CircleShape, clip = false)
                            .clip(CircleShape)
                            .background(Color(0xFF1F2937).copy(alpha = 0.82f))
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.65f),
                                CircleShape
                            )
                            .clickable { onRemove(index) }
                            .testTag("glass_preview_remove_$index"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕",
                            fontSize = 11.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            trailing()
        }
    }
}
