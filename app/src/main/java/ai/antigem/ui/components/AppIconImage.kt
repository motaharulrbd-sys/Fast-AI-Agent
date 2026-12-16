package ai.antigem.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import ai.antigem.R

/**
 * The Fast AI logo on its black launcher background.
 * Drawn from the raster logo directly: the adaptive-icon foreground is a
 * layer-list, which painterResource cannot load (it only supports
 * VectorDrawables and raster assets) and crashed the onboarding welcome.
 * Clip the caller's modifier to the shape you want (rounded square, circle).
 */
@Composable
fun AppIconImage(contentDescription: String?, modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds().background(Color.Black)) {
        Image(
            painter = painterResource(id = R.drawable.fast_ai_logo),
            contentDescription = contentDescription,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.matchParentSize()
        )
    }
}
