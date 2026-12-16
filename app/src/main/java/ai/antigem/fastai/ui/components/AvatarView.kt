package ai.antigem.fastai.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import ai.antigem.fastai.ui.theme.ErrorRed
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.NeonPink
import ai.antigem.fastai.ui.theme.NeonPurple
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.ui.theme.NeonPurple
import kotlin.math.abs
import kotlin.math.sin

/** UI state of the live voice session, driving character glow + motion. */
enum class VoiceUiState { IDLE, LISTENING, PROCESSING, SPEAKING, ERROR, DISCONNECTED }

fun voiceUiStateColor(state: VoiceUiState): Color = when (state) {
    VoiceUiState.IDLE -> NeonCyan
    VoiceUiState.LISTENING -> NeonCyan
    VoiceUiState.PROCESSING -> NeonPurple
    VoiceUiState.SPEAKING -> NeonPink
    VoiceUiState.ERROR -> ErrorRed
    VoiceUiState.DISCONNECTED -> TextTertiary
}

/**
 * The Fast AI floating avatar: a glowing energy orb with orbiting rings —
 * no face (the old cartoon robot face was replaced at the user's request,
 * 2026-12-10, with design #1 of the options he picked from).
 *
 * Drawn entirely with Canvas. The orb breathes gently when idle, its glow
 * and rings pulse while listening, and while speaking the core swells with
 * a talk rhythm and expanding ripple rings roll outward.
 *
 * @param isSpeaking drives the swelling core + ripple animation.
 * @param isListening drives the pulsing glow ring.
 */
@Composable
fun AvatarView(
    isSpeaking: Boolean,
    isListening: Boolean,
    modifier: Modifier = Modifier.size(120.dp)
) {
    val infinite = rememberInfiniteTransition(label = "orb")

    // Slow continuous rotation for the two orbit rings.
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "rotation"
    )
    // Breathing / pulse driver (0..1..0).
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "pulse"
    )
    // Fast phase for the speaking swell + ripples.
    val talkPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Restart),
        label = "talk"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val cx = w / 2f
        val cy = size.height / 2f
        val baseR = w * 0.30f

        // Speaking swell: the core grows/shrinks with the talk rhythm.
        val swell = if (isSpeaking) {
            1f + 0.10f * abs(sin(talkPhase.toDouble())).toFloat()
        } else {
            1f + 0.03f * pulse
        }
        val coreR = baseR * swell

        // --- Outer soft glow ---
        val glowAlpha = when {
            isSpeaking -> 0.50f
            isListening -> 0.30f + 0.25f * pulse
            else -> 0.30f + 0.08f * pulse
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    NeonCyan.copy(alpha = glowAlpha),
                    NeonPurple.copy(alpha = glowAlpha * 0.45f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = baseR * 2.1f
            ),
            radius = baseR * 2.1f,
            center = Offset(cx, cy)
        )

        // --- Speaking ripples: rings expanding outward and fading ---
        if (isSpeaking) {
            val rippleProgress = (talkPhase / (2 * Math.PI)).toFloat()
            for (i in 0..1) {
                val p = (rippleProgress + i * 0.5f) % 1f
                drawCircle(
                    color = NeonCyan.copy(alpha = 0.35f * (1f - p)),
                    radius = coreR * (1.15f + 0.55f * p),
                    center = Offset(cx, cy),
                    style = Stroke(width = w * 0.012f)
                )
            }
        }

        // --- Listening pulse ring ---
        if (isListening) {
            drawCircle(
                color = NeonCyan.copy(alpha = 0.25f + 0.35f * pulse),
                radius = coreR * (1.30f + 0.10f * pulse),
                center = Offset(cx, cy),
                style = Stroke(width = w * 0.016f)
            )
        }

        // --- Orbit rings (two tilted ellipses, rotating) ---
        val ringW = coreR * 2.45f
        val ringH = coreR * 0.92f
        rotate(degrees = rotation, pivot = Offset(cx, cy)) {
            drawOval(
                color = NeonCyan.copy(alpha = 0.75f),
                topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
                size = Size(ringW, ringH),
                style = Stroke(width = w * 0.014f)
            )
            // Orbiting satellite dot on ring 1
            drawCircle(
                color = NeonCyan,
                radius = w * 0.022f,
                center = Offset(cx + ringW / 2f, cy)
            )
        }
        rotate(degrees = -rotation * 0.7f + 55f, pivot = Offset(cx, cy)) {
            drawOval(
                color = NeonPurple.copy(alpha = 0.65f),
                topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
                size = Size(ringW, ringH),
                style = Stroke(width = w * 0.012f)
            )
            drawCircle(
                color = NeonPurple,
                radius = w * 0.018f,
                center = Offset(cx - ringW / 2f, cy)
            )
        }

        // --- Core sphere: bright cyan heart melting into violet depths ---
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE8FBFF),
                    Color(0xFF59D8F5),
                    Color(0xFF2E7FE8),
                    Color(0xFF6A3DF0),
                    Color(0xFF1B1040)
                ),
                center = Offset(cx - coreR * 0.35f, cy - coreR * 0.35f),
                radius = coreR * 1.6f
            ),
            radius = coreR,
            center = Offset(cx, cy)
        )
        // Specular highlight
        drawCircle(
            color = Color.White.copy(alpha = 0.55f),
            radius = coreR * 0.20f,
            center = Offset(cx - coreR * 0.34f, cy - coreR * 0.40f)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.18f),
            radius = coreR * 0.42f,
            center = Offset(cx - coreR * 0.30f, cy - coreR * 0.34f)
        )
    }
}
