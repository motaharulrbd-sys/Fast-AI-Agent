package ai.antigem.fastai.data.brand

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Loader for the user-supplied Fast AI brand logo, cropped from the
 * owner's combined brand image. The artwork itself is never modified —
 * only cropped/resized. (The four AI characters have their own artwork
 * loader in `data/character/Characters.kt`.)
 *
 * Storage: the image ships as a Base64 text asset
 * (`assets/brand/logo.jpg.b64`) because
 * the GitHub snapshot push accepts text only. The CI workflow decodes every
 * `*.b64` file before building, so the packaged APK contains the real JPEG files under assets/brand;
 * this loader reads those first and falls back
 * to decoding the `.b64` text itself if it is ever run from a tree where
 * the decode step did not happen.
 */
object BrandImages {

    const val LOGO = "logo"

    private val cache = ConcurrentHashMap<String, Bitmap>()

    fun bitmap(context: Context, which: String): Bitmap? {
        cache[which]?.let { return it }
        val decoded = runCatching { load(context, which) }.getOrNull() ?: return null
        cache[which] = decoded
        return decoded
    }

    fun logoBitmap(context: Context): Bitmap? = bitmap(context, LOGO)

    private fun load(context: Context, which: String): Bitmap? {
        val assets = context.applicationContext.assets
        // Preferred: the real JPEG the CI decode step produced.
        runCatching {
            assets.open("brand/$which.jpg").use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()?.let { return it }
        // Fallback: decode the Base64 text asset directly.
        val b64 = runCatching {
            assets.open("brand/$which.jpg.b64").bufferedReader().use { it.readText() }
        }.getOrNull() ?: return null
        val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
}

/** The high-resolution Fast AI logo (replaces the old low-res drawable). */
@Composable
fun BrandLogo(modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    val context = LocalContext.current
    val bitmap = remember { BrandImages.logoBitmap(context) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Fast AI Logo",
            contentScale = contentScale,
            modifier = modifier
        )
    }
}

/** Decodes a locally stored profile photo file (Settings → profile picture). */
@Composable
fun rememberProfilePhotoBitmap(path: String?): Bitmap? {
    return remember(path) {
        if (path.isNullOrBlank()) {
            null
        } else {
            runCatching {
                val file = File(path)
                if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
            }.getOrNull()
        }
    }
}
