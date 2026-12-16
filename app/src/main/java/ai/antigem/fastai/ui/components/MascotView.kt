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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Animation states of the Fast AI home mascot (v2.5). */
enum class MascotState { IDLE, LISTENING, THINKING, SPEAKING, HAPPY }

/**
 * FAST AI's own soft white plush mascot (v2.5, user request): an original
 * round, fluffy 2.5D character drawn entirely with Compose Canvas — soft
 * radial shading, belly highlight, rosy cheeks, glossy eyes and a little
 * green sprout so it reads as Fast AI's own, not a copy of anyone else's
 * avatar. It lives in the centre of the home/chat empty state and as a
 * small companion on the Live Voice screen.
 *
 * Always alive: breathing, gentle bob/sway, natural blinking and wandering
 * pupils. [MascotState.LISTENING] leans in with perked sprout + sound arcs,
 * [MascotState.THINKING] looks up with floating thought dots,
 * [MascotState.SPEAKING] moves the mouth with [speakingLevel] (real audio
 * amplitude from the live engine; a soft synthetic rhythm when no level is
 * supplied, e.g. chat streaming/TTS), [MascotState.HAPPY] bounces with
 * closed happy eyes and sparkles.
 *
 * Performance: one Canvas, a few dozen shapes, no images, no 3D engine —
 * smooth on low-end phones (Redmi 14C).
 */
@Composable
fun FastAiMascot(
    state: MascotState,
    modifier: Modifier = Modifier.size(190.dp),
    speakingLevel: Float = 0f
) {
    val transition = rememberInfiniteTransition(label = "mascot")
    // Continuous clock (seconds-ish phase) driving bob/breath/sway.
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            tween(3200, easing = LinearEasing), RepeatMode.Restart
        ),
        label = "phase"
    )
    // Faster phase for speaking mouth fallback + sparkles.
    val fastPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            tween(900, easing = LinearEasing), RepeatMode.Restart
        ),
        label = "fastPhase"
    )

    // Natural blinking: short close every ~3.4 s (double blink sometimes).
    var blink by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var cycle = 0
        while (true) {
            delay(2600L + (cycle % 3) * 450L)
            repeat(if (cycle % 4 == 3) 2 else 1) {
                blink = 1f
                delay(110)
                blink = 0f
                delay(150)
            }
            cycle++
        }
    }

    // Smooth the incoming audio level so the mouth glides, not jitters.
    var smoothLevel by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(speakingLevel) {
        smoothLevel = smoothLevel * 0.55f + speakingLevel.coerceIn(0f, 1f) * 0.45f
    }
    // Decay the level when no new audio arrives.
    var lastLevelAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(speakingLevel) {
        if (speakingLevel > 0.01f) lastLevelAt = System.currentTimeMillis()
    }
    LaunchedEffect(state) {
        while (state == MascotState.SPEAKING) {
            delay(90)
            if (System.currentTimeMillis() - lastLevelAt > 220) {
                smoothLevel *= 0.72f
            }
        }
        smoothLevel = 0f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f

        val happy = state == MascotState.HAPPY
        val thinking = state == MascotState.THINKING
        val listening = state == MascotState.LISTENING
        val speaking = state == MascotState.SPEAKING

        // --- motion -------------------------------------------------
        val breath = 1f + 0.018f * sin(phase)
        val bobAmp = when {
            happy -> h * 0.030f
            listening -> h * 0.008f
            else -> h * 0.014f
        }
        val bob = -abs(sin(phase * 0.5f)) * bobAmp -
            if (happy) abs(sin(fastPhase)) * h * 0.022f else 0f
        val sway = sin(phase * 0.5f) * w * 0.006f
        val lean = if (listening) w * 0.012f else 0f
        val squash = if (happy) 1f + 0.03f * sin(fastPhase * 2f) else breath

        // Body geometry (plush egg/blob, wider at the bottom).
        val bodyW = w * 0.66f
        val bodyH = h * 0.68f
        val bodyCx = cx + sway + lean
        val bodyBottom = h * 0.90f + bob
        val bodyTop = bodyBottom - bodyH
        val bodyCy = bodyTop + bodyH / 2f

        // --- ground shadow ------------------------------------------
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0F172A).copy(alpha = 0.20f),
                    Color.Transparent
                ),
                center = Offset(cx, h * 0.93f),
                radius = w * 0.34f
            ),
            topLeft = Offset(cx - w * 0.34f, h * 0.885f),
            size = Size(w * 0.68f, h * 0.09f)
        )

        // --- listening sound arcs ------------------------------------
        if (listening) {
            val arcAlpha = 0.35f + 0.30f * (0.5f + 0.5f * sin(fastPhase * 2f))
            for (i in 0..1) {
                val r = w * (0.40f + i * 0.07f)
                drawArc(
                    color = Color(0xFF0FB86A).copy(alpha = arcAlpha - i * 0.14f),
                    startAngle = -38f, sweepAngle = 76f, useCenter = false,
                    topLeft = Offset(bodyCx - r, bodyCy - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(width = w * 0.016f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color(0xFF0FB86A).copy(alpha = arcAlpha - i * 0.14f),
                    startAngle = 142f, sweepAngle = 76f, useCenter = false,
                    topLeft = Offset(bodyCx - r, bodyCy - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(width = w * 0.016f, cap = StrokeCap.Round)
                )
            }
        }

        translate(left = 0f, top = 0f) {
            scale(scaleX = squash, scaleY = 2f - squash, pivot = Offset(bodyCx, bodyBottom)) {
                // --- feet -------------------------------------------
                val footColor = Color(0xFFF3E9DC)
                val footStroke = Color(0xFFE3D5C2)
                for (side in listOf(-1f, 1f)) {
                    val fx = bodyCx + side * bodyW * 0.24f
                    drawOval(
                        color = footColor,
                        topLeft = Offset(fx - bodyW * 0.13f, bodyBottom - h * 0.035f),
                        size = Size(bodyW * 0.26f, h * 0.055f)
                    )
                    drawOval(
                        color = footStroke,
                        topLeft = Offset(fx - bodyW * 0.13f, bodyBottom - h * 0.035f),
                        size = Size(bodyW * 0.26f, h * 0.055f),
                        style = Stroke(width = w * 0.006f)
                    )
                }

                // --- arms (behind body edge, wave when happy) --------
                val armSwing = when {
                    happy -> sin(fastPhase * 2f) * 16f
                    speaking -> sin(fastPhase) * 5f
                    else -> sin(phase * 0.5f) * 3f
                }
                for (side in listOf(-1f, 1f)) {
                    val shoulder = Offset(
                        bodyCx + side * bodyW * 0.46f,
                        bodyTop + bodyH * 0.58f
                    )
                    rotate(
                        degrees = side * (18f + armSwing * side),
                        pivot = shoulder
                    ) {
                        drawOval(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color(0xFFFFFFFF), Color(0xFFF1E7D8)),
                                startY = shoulder.y,
                                endY = shoulder.y + bodyH * 0.34f
                            ),
                            topLeft = Offset(
                                shoulder.x - bodyW * 0.085f,
                                shoulder.y - bodyH * 0.04f
                            ),
                            size = Size(bodyW * 0.17f, bodyH * 0.36f)
                        )
                        drawOval(
                            color = Color(0xFFE7DAC6).copy(alpha = 0.8f),
                            topLeft = Offset(
                                shoulder.x - bodyW * 0.085f,
                                shoulder.y - bodyH * 0.04f
                            ),
                            size = Size(bodyW * 0.17f, bodyH * 0.36f),
                            style = Stroke(width = w * 0.006f)
                        )
                    }
                }

                // --- body: soft plush blob ---------------------------
                val bodyPath = Path().apply {
                    moveTo(bodyCx, bodyTop)
                    cubicTo(
                        bodyCx + bodyW * 0.34f, bodyTop,
                        bodyCx + bodyW * 0.50f, bodyTop + bodyH * 0.30f,
                        bodyCx + bodyW * 0.50f, bodyTop + bodyH * 0.58f
                    )
                    cubicTo(
                        bodyCx + bodyW * 0.50f, bodyTop + bodyH * 0.88f,
                        bodyCx + bodyW * 0.30f, bodyBottom,
                        bodyCx, bodyBottom
                    )
                    cubicTo(
                        bodyCx - bodyW * 0.30f, bodyBottom,
                        bodyCx - bodyW * 0.50f, bodyTop + bodyH * 0.88f,
                        bodyCx - bodyW * 0.50f, bodyTop + bodyH * 0.58f
                    )
                    cubicTo(
                        bodyCx - bodyW * 0.50f, bodyTop + bodyH * 0.30f,
                        bodyCx - bodyW * 0.34f, bodyTop,
                        bodyCx, bodyTop
                    )
                    close()
                }
                drawPath(
                    path = bodyPath,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFFFFBF3),
                            Color(0xFFF4EAD9)
                        ),
                        center = Offset(bodyCx - bodyW * 0.14f, bodyTop + bodyH * 0.26f),
                        radius = bodyW * 0.78f
                    )
                )
                drawPath(
                    path = bodyPath,
                    color = Color(0xFFE9DCC6).copy(alpha = 0.9f),
                    style = Stroke(width = w * 0.007f)
                )
                // Belly highlight
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF).copy(alpha = 0.95f),
                            Color(0xFFFFF6E8).copy(alpha = 0.0f)
                        ),
                        center = Offset(bodyCx, bodyTop + bodyH * 0.72f),
                        radius = bodyW * 0.34f
                    ),
                    topLeft = Offset(bodyCx - bodyW * 0.30f, bodyTop + bodyH * 0.50f),
                    size = Size(bodyW * 0.60f, bodyH * 0.44f)
                )
                // Top sheen
                drawOval(
                    color = Color.White.copy(alpha = 0.65f),
                    topLeft = Offset(bodyCx - bodyW * 0.30f, bodyTop + bodyH * 0.05f),
                    size = Size(bodyW * 0.34f, bodyH * 0.16f)
                )

                // --- sprout on top (Fast AI identity) ----------------
                val sproutBase = Offset(bodyCx, bodyTop + h * 0.012f)
                val sproutTilt = sin(phase * 0.5f) * 6f +
                    if (listening) -8f else 0f
                rotate(degrees = sproutTilt, pivot = sproutBase) {
                    drawLine(
                        color = Color(0xFF0A9D58),
                        start = sproutBase,
                        end = Offset(sproutBase.x, sproutBase.y - h * 0.075f),
                        strokeWidth = w * 0.014f,
                        cap = StrokeCap.Round
                    )
                    for (side in listOf(-1f, 1f)) {
                        val leafCx = sproutBase.x + side * w * 0.045f
                        val leafCy = sproutBase.y - h * 0.095f
                        rotate(degrees = side * 32f, pivot = Offset(leafCx, leafCy)) {
                            drawOval(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF34D399), Color(0xFF0FB86A)
                                    ),
                                    start = Offset(leafCx - w * 0.05f, leafCy),
                                    end = Offset(leafCx + w * 0.05f, leafCy)
                                ),
                                topLeft = Offset(leafCx - w * 0.052f, leafCy - h * 0.026f),
                                size = Size(w * 0.104f, h * 0.052f)
                            )
                        }
                    }
                }

                // --- face --------------------------------------------
                val faceCy = bodyTop + bodyH * 0.42f
                val eyeDx = bodyW * 0.185f
                val eyeR = bodyW * 0.052f
                // Pupil wander (idle) / look up (thinking) / look at user
                val pupilX = when {
                    thinking -> w * 0.010f
                    listening || speaking -> 0f
                    else -> sin(phase * 0.33f) * w * 0.010f
                }
                val pupilY = when {
                    thinking -> -h * 0.016f
                    happy -> 0f
                    else -> cos(phase * 0.27f) * h * 0.006f
                }
                val eyeOpen = when {
                    happy -> 0.12f
                    thinking -> 0.82f
                    else -> 1f - blink * 0.92f
                }

                // Rosy cheeks
                for (side in listOf(-1f, 1f)) {
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFB3C1).copy(alpha = if (happy) 0.85f else 0.55f),
                                Color.Transparent
                            ),
                            center = Offset(
                                bodyCx + side * bodyW * 0.30f,
                                faceCy + bodyH * 0.13f
                            ),
                            radius = bodyW * 0.11f
                        ),
                        topLeft = Offset(
                            bodyCx + side * bodyW * 0.30f - bodyW * 0.11f,
                            faceCy + bodyH * 0.13f - bodyW * 0.07f
                        ),
                        size = Size(bodyW * 0.22f, bodyW * 0.14f)
                    )
                }

                // Eyes
                for (side in listOf(-1f, 1f)) {
                    val ex = bodyCx + side * eyeDx
                    if (happy) {
                        // Closed happy arc eyes ^ ^
                        drawArc(
                            color = Color(0xFF2B2118),
                            startAngle = 200f, sweepAngle = 140f, useCenter = false,
                            topLeft = Offset(ex - eyeR * 1.25f, faceCy - eyeR * 0.9f),
                            size = Size(eyeR * 2.5f, eyeR * 1.9f),
                            style = Stroke(width = w * 0.014f, cap = StrokeCap.Round)
                        )
                    } else {
                        val eh = eyeR * 2.15f * eyeOpen.coerceAtLeast(0.08f)
                        drawOval(
                            color = Color(0xFF2B2118),
                            topLeft = Offset(ex - eyeR + pupilX, faceCy - eh / 2f + pupilY),
                            size = Size(eyeR * 2f, eh)
                        )
                        if (eyeOpen > 0.35f) {
                            // Glossy highlights
                            drawCircle(
                                color = Color.White,
                                radius = eyeR * 0.34f,
                                center = Offset(
                                    ex - eyeR * 0.30f + pupilX,
                                    faceCy - eh * 0.22f + pupilY
                                )
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.85f),
                                radius = eyeR * 0.16f,
                                center = Offset(
                                    ex + eyeR * 0.34f + pupilX,
                                    faceCy + eh * 0.20f + pupilY
                                )
                            )
                        }
                    }
                    // Eyebrows (raised when listening/happy, tilted thinking)
                    val browY = faceCy - eyeR * 2.05f +
                        if (listening || happy) -h * 0.010f else 0f
                    val browTilt = if (thinking) side * h * 0.008f else 0f
                    drawLine(
                        color = Color(0xFF8A6D4F).copy(alpha = 0.75f),
                        start = Offset(ex - eyeR * 0.95f, browY + browTilt),
                        end = Offset(ex + eyeR * 0.95f, browY - browTilt),
                        strokeWidth = w * 0.011f,
                        cap = StrokeCap.Round
                    )
                }

                // --- mouth -------------------------------------------
                val mouthCy = faceCy + bodyH * 0.155f
                val mouthW = bodyW * 0.16f
                when {
                    speaking -> {
                        val synthetic = 0.35f + 0.30f *
                            (0.5f + 0.5f * sin(fastPhase * 3.1f)) *
                            (0.6f + 0.4f * sin(fastPhase * 1.3f))
                        val level = maxOf(smoothLevel, synthetic * 0.55f)
                            .coerceIn(0.08f, 1f)
                        val mh = bodyH * (0.035f + 0.105f * level)
                        val mw = mouthW * (0.75f + 0.35f * level)
                        drawOval(
                            color = Color(0xFF7C3F3F),
                            topLeft = Offset(bodyCx - mw / 2f, mouthCy - mh / 2f),
                            size = Size(mw, mh)
                        )
                        // Tongue
                        drawOval(
                            color = Color(0xFFFF8FA3),
                            topLeft = Offset(
                                bodyCx - mw * 0.30f,
                                mouthCy + mh * 0.08f
                            ),
                            size = Size(mw * 0.60f, mh * 0.52f)
                        )
                        // Upper teeth hint
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.92f),
                            topLeft = Offset(bodyCx - mw * 0.34f, mouthCy - mh / 2f),
                            size = Size(mw * 0.68f, mh * 0.26f),
                            cornerRadius = CornerRadius(mw * 0.10f, mh * 0.12f)
                        )
                    }
                    happy -> {
                        drawArc(
                            color = Color(0xFF7C3F3F),
                            startAngle = 15f, sweepAngle = 150f, useCenter = false,
                            topLeft = Offset(
                                bodyCx - mouthW * 0.72f,
                                mouthCy - bodyH * 0.075f
                            ),
                            size = Size(mouthW * 1.44f, bodyH * 0.15f),
                            style = Stroke(width = w * 0.015f, cap = StrokeCap.Round)
                        )
                    }
                    thinking -> {
                        // Small thoughtful "o" shifted to one side
                        drawOval(
                            color = Color(0xFF7C3F3F),
                            topLeft = Offset(
                                bodyCx + mouthW * 0.18f,
                                mouthCy - bodyH * 0.020f
                            ),
                            size = Size(mouthW * 0.42f, bodyH * 0.042f)
                        )
                    }
                    listening -> {
                        drawArc(
                            color = Color(0xFF7C3F3F),
                            startAngle = 25f, sweepAngle = 130f, useCenter = false,
                            topLeft = Offset(
                                bodyCx - mouthW * 0.55f,
                                mouthCy - bodyH * 0.055f
                            ),
                            size = Size(mouthW * 1.10f, bodyH * 0.11f),
                            style = Stroke(width = w * 0.013f, cap = StrokeCap.Round)
                        )
                    }
                    else -> {
                        // Gentle idle smile (cat-like double curve)
                        drawArc(
                            color = Color(0xFF7C3F3F),
                            startAngle = 20f, sweepAngle = 140f, useCenter = false,
                            topLeft = Offset(
                                bodyCx - mouthW * 0.62f,
                                mouthCy - bodyH * 0.062f
                            ),
                            size = Size(mouthW * 1.24f, bodyH * 0.124f),
                            style = Stroke(width = w * 0.013f, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        // --- thinking dots ------------------------------------------
        if (thinking) {
            for (i in 0..2) {
                val t = (fastPhase / (2 * PI).toFloat() + i * 0.18f) % 1f
                val r = w * (0.012f + 0.010f * i)
                val alpha = 0.25f + 0.65f * abs(sin(t * PI.toFloat()))
                drawCircle(
                    color = Color(0xFF0FB86A).copy(alpha = alpha),
                    radius = r,
                    center = Offset(
                        bodyCx + w * (0.20f + i * 0.075f),
                        bodyTop - h * (0.045f + i * 0.045f) +
                            sin(fastPhase + i) * h * 0.006f
                    )
                )
            }
        }

        // --- happy sparkles ------------------------------------------
        if (happy) {
            val spots = listOf(
                Offset(bodyCx - w * 0.34f, bodyTop + h * 0.10f),
                Offset(bodyCx + w * 0.36f, bodyTop + h * 0.04f),
                Offset(bodyCx + w * 0.30f, bodyTop + h * 0.34f),
                Offset(bodyCx - w * 0.38f, bodyTop + h * 0.40f)
            )
            spots.forEachIndexed { i, c ->
                val tw = 0.5f + 0.5f * sin(fastPhase * 2f + i * 1.7f)
                val len = w * (0.020f + 0.022f * tw)
                val col = Color(0xFF0FB86A).copy(alpha = 0.35f + 0.55f * tw)
                drawLine(col, Offset(c.x - len, c.y), Offset(c.x + len, c.y),
                    strokeWidth = w * 0.010f, cap = StrokeCap.Round)
                drawLine(col, Offset(c.x, c.y - len), Offset(c.x, c.y + len),
                    strokeWidth = w * 0.010f, cap = StrokeCap.Round)
            }
        }
    }
}
