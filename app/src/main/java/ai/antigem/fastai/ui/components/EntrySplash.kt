package ai.antigem.fastai.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.data.brand.BrandLogo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * App entry animation (~1.8s): energy particles converge into a rotating
 * portal ring, the FAST AI logo emerges with a glow settle and the metallic
 * FAST AI wordmark sweeps in. Tap anywhere to skip. [onDone] is called
 * exactly once.
 */
@Composable
fun EntrySplash(onDone: () -> Unit) {
    var finished by remember { mutableStateOf(false) }
    fun finish() {
        if (!finished) {
            finished = true
            onDone()
        }
    }

    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 1800, easing = LinearEasing))
        delay(120)
        finish()
    }

    val infinite = rememberInfiniteTransition(label = "splash")
    val rotation by infinite.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "splashRotation"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "splashPulse"
    )

    val particleColors = listOf(
        Color(0xFF00C2FF), Color(0xFFB026FF), Color(0xFFFF2B7A), Color.White
    )
    val particles = remember {
        val rnd = Random(42)
        List(64) {
            Triple(
                rnd.nextFloat() * (2f * PI.toFloat()),
                0.5f + rnd.nextFloat() * 1.3f,
                1.5f + rnd.nextFloat() * 3.5f
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF050914), Color(0xFF0B1026), Color(0xFF050914))
                )
            )
            .clickable { finish() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = progress.value
            val centre = Offset(size.width * 0.5f, size.height * 0.44f)
            val ringR = min(size.width, size.height) * 0.34f
            val converge = (p / 0.45f).coerceIn(0f, 1f)
            val eased = converge * converge * (3f - 2f * converge)

            // Converging particle streams.
            particles.forEachIndexed { i, (angle, radiusFrac, dotSize) ->
                val startR = ringR * (1.8f + radiusFrac)
                val endR = ringR * (0.95f + radiusFrac * 0.25f)
                val radius = startR + (endR - startR) * eased
                val a = angle + (1f - eased) * 2.4f + rotation * 0.01f
                val pos = Offset(
                    centre.x + cos(a) * radius,
                    centre.y + sin(a) * radius * 0.92f
                )
                drawCircle(
                    color = particleColors[i % particleColors.size]
                        .copy(alpha = 0.25f + 0.75f * eased),
                    radius = dotSize,
                    center = pos
                )
            }

            // Portal glow + rotating conic rings.
            val glowIn = ((p - 0.25f) / 0.4f).coerceIn(0f, 1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF00C2FF).copy(alpha = 0.40f * glowIn + 0.10f * pulse),
                        Color(0xFFB026FF).copy(alpha = 0.22f * glowIn),
                        Color.Transparent
                    ),
                    center = centre,
                    radius = ringR * 1.5f
                ),
                radius = ringR * 1.5f,
                center = centre
            )
            if (glowIn > 0f) {
                val sweep = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFF00C2FF), Color(0xFFB026FF),
                        Color(0xFFFF2B7A), Color(0xFF00C2FF)
                    ),
                    center = centre
                )
                val flicker = if (p < 0.7f) 0.7f + 0.3f * abs(sin(rotation * 0.6f)) else 1f
                rotate(degrees = rotation, pivot = centre) {
                    drawArc(
                        brush = sweep,
                        startAngle = 0f,
                        sweepAngle = 310f,
                        useCenter = false,
                        topLeft = Offset(centre.x - ringR, centre.y - ringR),
                        size = Size(ringR * 2f, ringR * 2f),
                        alpha = glowIn * flicker,
                        style = Stroke(width = 5f)
                    )
                }
                rotate(degrees = -rotation * 1.7f, pivot = centre) {
                    val r2 = ringR * 0.88f
                    drawArc(
                        brush = sweep,
                        startAngle = 60f,
                        sweepAngle = 210f,
                        useCenter = false,
                        topLeft = Offset(centre.x - r2, centre.y - r2),
                        size = Size(r2 * 2f, r2 * 2f),
                        alpha = glowIn * 0.55f,
                        style = Stroke(width = 3f)
                    )
                }
            }

            // Spark burst as the logo lands.
            val burst = ((p - 0.62f) / 0.15f).coerceIn(0f, 1f) *
                (1f - ((p - 0.8f) / 0.2f).coerceIn(0f, 1f))
            if (burst > 0f) {
                for (i in 0 until 24) {
                    val a = i * (2f * PI.toFloat() / 24f)
                    val dist = ringR * (0.6f + 0.7f * ((p - 0.62f) / 0.38f).coerceIn(0f, 1f))
                    drawCircle(
                        color = particleColors[i % particleColors.size].copy(alpha = burst),
                        radius = 2.5f + (i % 4),
                        center = Offset(centre.x + cos(a) * dist, centre.y + sin(a) * dist)
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Logo emerges through the portal.
            Box(
                modifier = Modifier
                    .size(168.dp)
                    .graphicsLayer {
                        val p = progress.value
                        val logoIn = ((p - 0.35f) / 0.4f).coerceIn(0f, 1f)
                        val eased = logoIn * logoIn * (3f - 2f * logoIn)
                        alpha = eased
                        val s = 0.55f + 0.45f * eased
                        scaleX = s
                        scaleY = s
                        translationY = (1f - eased) * 40f
                    },
                contentAlignment = Alignment.Center
            ) {
                BrandLogo(modifier = Modifier.fillMaxSize())
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "FAST AI",
                style = TextStyle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White, Color(0xFFC7D2E0),
                            Color(0xFF00C2FF), Color.White
                        )
                    ),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 8.sp
                ),
                modifier = Modifier.graphicsLayer {
                    val p = progress.value
                    val textIn = ((p - 0.6f) / 0.35f).coerceIn(0f, 1f)
                    alpha = textIn
                    translationY = (1f - textIn) * 26f
                    val s = 0.88f + 0.12f * textIn
                    scaleX = s
                    scaleY = s
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "তোমার AI সহকারী",
                color = Color(0xFF94A3B8),
                fontSize = 14.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = ((progress.value - 0.78f) / 0.22f).coerceIn(0f, 1f)
                }
            )
        }
    }
}
