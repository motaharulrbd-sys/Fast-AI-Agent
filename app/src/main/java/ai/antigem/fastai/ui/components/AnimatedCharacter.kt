package ai.antigem.fastai.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.data.character.CharacterDef
import ai.antigem.fastai.data.voice.VoiceSessionState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** One drifting/converging energy particle (deterministic per character). */
private data class ParticleSeed(
    val angle: Float,
    val radiusFrac: Float,
    val size: Float,
    val speed: Float,
    val colorPick: Int
)

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * v2.1: original, fully Canvas-drawn animated FAST AI characters —
 * beautiful boy/girl chibi characters, natural and ALIVE like a little
 * animated doll, never a static picture and never a copied artwork.
 *
 * Each character is drawn from shapes every frame: head, hair, eyes with
 * highlights, brows, blush, mouth, body, arms and outfit/accessories
 * (Zimi: long hair + bow + dress; Black Boy: hood + mask + digital
 * glasses; Dr. Jhatka: bald + round glasses + moustache + lab coat;
 * Ali Bhai: spiky hair + green hero jacket + wrist watch).
 *
 * Life: entrance portal + particle convergence + spark burst + a wave;
 * idle breathing, sway, natural blinking (double blinks too), pupil
 * wander, occasional hop; listening leans in with bigger eyes; thinking
 * tilts the head, pupils look up, orbiting dots; speaking lip-syncs the
 * mouth open/close with syllable rhythm and pauses, head nods, waveform
 * bars dance. Error/Disconnected dims the character.
 */
@Composable
fun AnimatedCharacter(
    character: CharacterDef,
    state: VoiceUiState,
    modifier: Modifier = Modifier,
    entranceKey: Any = character.id,
    showName: Boolean = true,
    compact: Boolean = false
) {
    val primary = remember(character.id) { Color(character.primaryColor) }
    val secondary = remember(character.id) { Color(character.secondaryColor) }
    val accent = remember(character.id) { Color(character.accentColor) }
    val particleColors = remember(character.id) { listOf(primary, secondary, accent, Color.White) }
    val particles = remember(character.id, compact) {
        val rnd = Random(character.id.hashCode())
        List(if (compact) 34 else 68) {
            ParticleSeed(
                angle = rnd.nextFloat() * (2f * PI.toFloat()),
                radiusFrac = 0.25f + rnd.nextFloat() * 0.95f,
                size = 1.5f + rnd.nextFloat() * 3.5f,
                speed = 0.4f + rnd.nextFloat() * 1.1f,
                colorPick = rnd.nextInt(particleColors.size)
            )
        }
    }

    val entrance = remember { Animatable(0f) }
    LaunchedEffect(entranceKey) {
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(durationMillis = 2200, easing = LinearEasing))
    }

    val infinite = rememberInfiniteTransition(label = "character")
    val rotation by infinite.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
        label = "ringRotation"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val phase by infinite.animateFloat(
        initialValue = 0f, targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val talkPhase by infinite.animateFloat(
        initialValue = 0f, targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "talkPhase"
    )

    // Natural blinking every 2.8-5.2s, occasional double blink.
    val blink = remember { Animatable(0f) }
    LaunchedEffect(character.id) {
        val rnd = Random(character.id.hashCode() * 31 + 7)
        while (true) {
            delay(2800L + rnd.nextLong(2400L))
            blink.animateTo(1f, tween(durationMillis = 70))
            blink.animateTo(0f, tween(durationMillis = 110))
            if (rnd.nextFloat() < 0.22f) {
                delay(160L)
                blink.animateTo(1f, tween(durationMillis = 70))
                blink.animateTo(0f, tween(durationMillis = 110))
            }
        }
    }

    // Occasional gesture hop so the body never sits perfectly still.
    val bounce = remember { Animatable(0f) }
    LaunchedEffect(character.id, state) {
        val rnd = Random(character.id.hashCode() * 17 + 3)
        while (true) {
            delay(
                if (state == VoiceUiState.SPEAKING) 2200L + rnd.nextLong(2600L)
                else 5200L + rnd.nextLong(4200L)
            )
            bounce.animateTo(1f, tween(durationMillis = 180))
            bounce.animateTo(0f, tween(durationMillis = 320))
        }
    }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val e = entrance.value
            val dimmed = state == VoiceUiState.ERROR || state == VoiceUiState.DISCONNECTED
            val speaking = state == VoiceUiState.SPEAKING
            val listening = state == VoiceUiState.LISTENING
            val thinking = state == VoiceUiState.PROCESSING

            val centre = Offset(w * 0.5f, h * 0.44f)
            val ringR = min(w, h) * 0.44f

            val glowStrength = when {
                dimmed -> 0.10f
                listening -> 0.50f + 0.22f * pulse
                speaking -> 0.46f + 0.26f * abs(sin(talkPhase * 2f))
                thinking -> 0.32f + 0.14f * pulse
                else -> 0.28f + 0.12f * pulse
            } * smoothstep(0f, 0.35f, e)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = glowStrength),
                        secondary.copy(alpha = glowStrength * 0.45f),
                        Color.Transparent
                    ),
                    center = centre,
                    radius = ringR * 1.55f
                ),
                radius = ringR * 1.55f,
                center = centre
            )

            // Particle streams: converge during entrance, drift when idle.
            val converge = smoothstep(0.02f, 0.45f, e)
            particles.forEach { p ->
                val driftAngle = p.angle + phase * 0.06f * p.speed
                val idleRadius = ringR * p.radiusFrac
                val startRadius = ringR * (1.9f + p.radiusFrac)
                val radius = if (e < 1f) {
                    startRadius + (idleRadius - startRadius) * converge
                } else {
                    idleRadius + sin(phase * p.speed + p.angle * 3f) * ringR * 0.03f
                }
                val angle = driftAngle + (1f - converge) * 2.2f * p.speed
                val pos = Offset(
                    centre.x + cos(angle) * radius,
                    centre.y + sin(angle) * radius * 0.92f
                )
                val twinkle = 0.45f + 0.55f * abs(sin(phase * p.speed + p.angle * 5f))
                val alpha = (if (dimmed) 0.25f else 0.9f) * twinkle * smoothstep(0f, 0.12f, e)
                drawCircle(
                    color = particleColors[p.colorPick].copy(alpha = alpha),
                    radius = p.size * (if (compact) 0.8f else 1.15f),
                    center = pos
                )
            }

            // Portal rings.
            val ringIn = smoothstep(0.15f, 0.5f, e)
            if (ringIn > 0f) {
                val flicker = if (e < 0.75f) 0.65f + 0.35f * sin(talkPhase * 7f) else 1f
                val listenScale = if (listening) 1f - 0.045f * pulse else 1f
                val ringAlpha = (if (dimmed) 0.25f else 0.95f) * ringIn * flicker
                val sweep = Brush.sweepGradient(
                    colors = listOf(primary, secondary, accent, primary),
                    center = centre
                )
                rotate(degrees = rotation, pivot = centre) {
                    drawArc(
                        brush = sweep, startAngle = 0f, sweepAngle = 300f, useCenter = false,
                        topLeft = Offset(centre.x - ringR * listenScale, centre.y - ringR * listenScale),
                        size = Size(ringR * 2f * listenScale, ringR * 2f * listenScale),
                        alpha = ringAlpha,
                        style = Stroke(width = if (compact) 3f else 5f)
                    )
                }
                rotate(degrees = -rotation * 1.6f, pivot = centre) {
                    val r2 = ringR * 0.90f * listenScale
                    drawArc(
                        brush = sweep, startAngle = 40f, sweepAngle = 200f, useCenter = false,
                        topLeft = Offset(centre.x - r2, centre.y - r2),
                        size = Size(r2 * 2f, r2 * 2f),
                        alpha = ringAlpha * 0.55f,
                        style = Stroke(width = if (compact) 2f else 3f)
                    )
                }
            }

            // --- The drawn character ---
            val reveal = smoothstep(0.30f, 0.75f, e)
            if (reveal > 0f) {
                val breathe = 1f + 0.014f * sin(phase * 0.9f)
                val poseScale = when {
                    listening -> 1.04f
                    thinking -> 0.995f
                    else -> 1f
                }
                val scale = (0.86f + 0.14f * reveal) * breathe * poseScale *
                    (1f + 0.012f * bounce.value)
                val rise = (1f - reveal) * h * 0.06f
                val nod = if (speaking) sin(talkPhase * 1.6f) * h * 0.006f else 0f
                val bobY = rise + nod - bounce.value * h * 0.014f +
                    sin(phase * 0.9f) * h * 0.004f
                val sway = sin(phase * 0.55f) * 1.6f + when {
                    speaking -> sin(talkPhase * 0.8f) * 1.8f
                    listening -> 2.2f + sin(phase * 0.7f) * 0.6f
                    thinking -> -3.2f + sin(phase * 0.45f) * 1f
                    else -> 0f
                }
                val driftX = sin(phase * 0.4f) * w * 0.005f
                val charAlpha = (if (dimmed) 0.5f else 1f) * reveal

                // Mouth openness with syllable rhythm + natural pauses.
                val mouthOpen = if (speaking) {
                    val syllable = abs(sin(talkPhase * 2.6f)) *
                        (0.55f + 0.45f * abs(sin(talkPhase * 0.9f + 1.3f)))
                    val pauseGate = smoothstep(0.08f, 0.3f, abs(sin(talkPhase * 0.45f)))
                    (0.10f + 0.90f * syllable * pauseGate).coerceIn(0f, 1f)
                } else 0f

                // Wave the right arm during entrance and now and then idle.
                val waving = e < 1f ||
                    (state == VoiceUiState.IDLE && sin(phase * 0.5f) > 0.92f)

                withTransform({
                    translate(left = driftX, top = bobY)
                    rotate(degrees = sway, pivot = Offset(centre.x, centre.y + ringR * 0.55f))
                    scale(scaleX = scale, scaleY = scale, pivot = centre)
                }) {
                    drawChibiCharacter(
                        character = character,
                        centre = centre,
                        headR = ringR * 0.54f,
                        state = state,
                        blink = blink.value,
                        mouthOpen = mouthOpen,
                        waving = waving,
                        phase = phase,
                        talkPhase = talkPhase,
                        alpha = charAlpha
                    )
                }
            }

            // Spark burst at reveal.
            val burst = smoothstep(0.68f, 0.80f, e) * (1f - smoothstep(0.80f, 1f, e))
            if (burst > 0f) {
                for (i in 0 until 26) {
                    val a = i * (2f * PI.toFloat() / 26f) + 0.3f
                    val dist = ringR * (0.55f + 0.75f * smoothstep(0.68f, 1f, e))
                    val pos = Offset(centre.x + cos(a) * dist, centre.y + sin(a) * dist)
                    drawCircle(
                        color = particleColors[i % particleColors.size].copy(alpha = burst),
                        radius = 2.5f + (i % 4),
                        center = pos
                    )
                }
                drawCircle(
                    color = Color.White.copy(alpha = burst * 0.35f),
                    radius = ringR * (0.4f + 0.9f * smoothstep(0.68f, 1f, e)),
                    center = centre,
                    style = Stroke(width = 3f)
                )
            }

            // Thinking: orbiting dots.
            if (thinking) {
                for (i in 0 until 8) {
                    val a = phase * 1.4f + i * (2f * PI.toFloat() / 8f)
                    val pos = Offset(
                        centre.x + cos(a) * ringR * 1.08f,
                        centre.y + sin(a) * ringR * 1.08f
                    )
                    drawCircle(
                        color = primary.copy(alpha = 0.35f + 0.65f * (i / 8f)),
                        radius = if (compact) 3f else 4.5f,
                        center = pos
                    )
                }
            }

            // Waveform bars while speaking / listening.
            if ((speaking || listening) && e >= 1f) {
                val bars = if (compact) 17 else 25
                val barAreaW = w * 0.62f
                val barW = barAreaW / (bars * 1.7f)
                val baseY = h - if (showName) h * 0.16f else h * 0.07f
                val maxBarH = h * 0.055f
                for (i in 0 until bars) {
                    val level = if (speaking) {
                        abs(sin(talkPhase * 2.6f + i * 0.55f)) *
                            (0.45f + 0.55f * abs(sin(talkPhase * 0.8f + i * 0.2f)))
                    } else {
                        0.25f + 0.45f * abs(sin(phase * 2f + i * 0.45f)) * pulse
                    }
                    val barH = (maxBarH * level).coerceAtLeast(3f)
                    val x = (w - barAreaW) / 2f + i * (barAreaW / bars)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(accent, primary),
                            startY = baseY - barH,
                            endY = baseY + barH
                        ),
                        topLeft = Offset(x, baseY - barH),
                        size = Size(barW, barH * 2f),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }
        }

        if (showName) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = if (compact) 6.dp else 14.dp)
                    .graphicsLayer {
                        val nameIn = smoothstep(0.68f, 0.95f, entrance.value)
                        alpha = nameIn
                        scaleX = 0.85f + 0.15f * nameIn
                        scaleY = 0.85f + 0.15f * nameIn
                        translationY = (1f - nameIn) * 24f
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = character.nameEn,
                    style = TextStyle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF111111), primary, Color(0xFF111111))
                        ),
                        fontSize = if (compact) 17.sp else 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = if (compact) 2.sp else 4.sp,
                        textAlign = TextAlign.Center
                    )
                )
                Text(
                    text = character.roleEn.uppercase(),
                    color = primary.copy(alpha = 0.95f),
                    fontSize = if (compact) 8.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Draws one original chibi character centred at [centre] with head radius
 * [headR]. All proportions derive from [headR] so it scales from the
 * compact overlay to the full live panel.
 */
private fun DrawScope.drawChibiCharacter(
    character: CharacterDef,
    centre: Offset,
    headR: Float,
    state: VoiceUiState,
    blink: Float,
    mouthOpen: Float,
    waving: Boolean,
    phase: Float,
    talkPhase: Float,
    alpha: Float
) {
    val id = character.id
    val speaking = state == VoiceUiState.SPEAKING
    val listening = state == VoiceUiState.LISTENING
    val thinking = state == VoiceUiState.PROCESSING

    // Per-character palette (original designs).
    val skin = when (id) {
        "zimi" -> Color(0xFFFFDFC8)
        "black-boy" -> Color(0xFFC68863)
        "dr-jhatka" -> Color(0xFFF2C49B)
        else -> Color(0xFFF6CFA5)
    }
    val skinShade = skin.copy(alpha = 1f).let {
        Color(it.red * 0.92f, it.green * 0.88f, it.blue * 0.86f)
    }
    val hair = when (id) {
        "zimi" -> Color(0xFF5B3A8E)
        "black-boy" -> Color(0xFF14181F)
        "dr-jhatka" -> Color(0xFFB9BEC7)
        else -> Color(0xFF2B2118)
    }
    val outfit = when (id) {
        "zimi" -> Color(0xFF0FB86A)
        "black-boy" -> Color(0xFF1B2230)
        "dr-jhatka" -> Color(0xFFF4F6F8)
        else -> Color(0xFF0E9F5A)
    }
    val outfitAccent = Color(character.primaryColor)
    val iris = when (id) {
        "zimi" -> Color(0xFF7C4DFF)
        "black-boy" -> Color(0xFF00C2FF)
        "dr-jhatka" -> Color(0xFF5D4037)
        else -> Color(0xFF1E7A34)
    }

    val headC = Offset(centre.x, centre.y - headR * 0.28f)
    val bodyTop = headC.y + headR * 0.78f
    val bodyBottom = centre.y + headR * 1.62f
    val bodyHalfW = headR * 0.78f

    fun c(color: Color) = color.copy(alpha = color.alpha * alpha)

    // Soft ground shadow.
    drawOval(
        color = c(Color.Black.copy(alpha = 0.14f)),
        topLeft = Offset(centre.x - headR * 0.85f, bodyBottom + headR * 0.10f),
        size = Size(headR * 1.7f, headR * 0.22f)
    )

    // Zimi's long hair behind the body.
    if (id == "zimi") {
        drawRoundRect(
            color = c(hair),
            topLeft = Offset(headC.x - headR * 1.02f, headC.y - headR * 0.55f),
            size = Size(headR * 2.04f, headR * 2.55f),
            cornerRadius = CornerRadius(headR * 0.95f, headR * 0.95f)
        )
    }

    // Legs + shoes.
    val legY = bodyBottom - headR * 0.06f
    listOf(-1f, 1f).forEach { side ->
        drawRoundRect(
            color = c(if (id == "zimi") skin else Color(0xFF263238)),
            topLeft = Offset(centre.x + side * headR * 0.34f - headR * 0.13f, legY),
            size = Size(headR * 0.26f, headR * 0.34f),
            cornerRadius = CornerRadius(headR * 0.12f, headR * 0.12f)
        )
        drawOval(
            color = c(if (id == "ali-bhai") Color(0xFFFFFFFF) else Color(0xFF37474F)),
            topLeft = Offset(centre.x + side * headR * 0.34f - headR * 0.19f, legY + headR * 0.28f),
            size = Size(headR * 0.38f, headR * 0.16f)
        )
    }

    // Arms (behind body edges). Right arm waves / gestures.
    val shoulderY = bodyTop + headR * 0.22f
    val armStroke = headR * 0.30f
    // Left arm: gentle sway.
    val leftHand = Offset(
        centre.x - bodyHalfW - headR * 0.34f,
        shoulderY + headR * 0.62f + sin(phase * 0.9f) * headR * 0.05f
    )
    drawLine(
        color = c(outfit), start = Offset(centre.x - bodyHalfW * 0.82f, shoulderY),
        end = leftHand, strokeWidth = armStroke, cap = StrokeCap.Round
    )
    drawCircle(color = c(skin), radius = headR * 0.16f, center = leftHand)
    // Right arm.
    val rightShoulder = Offset(centre.x + bodyHalfW * 0.82f, shoulderY)
    val rightHand = if (waving) {
        Offset(
            centre.x + bodyHalfW + headR * 0.42f + sin(talkPhase * 3.2f) * headR * 0.16f,
            shoulderY - headR * 0.78f
        )
    } else if (speaking) {
        Offset(
            centre.x + bodyHalfW + headR * 0.36f,
            shoulderY + headR * 0.30f + sin(talkPhase * 1.8f) * headR * 0.14f
        )
    } else {
        Offset(
            centre.x + bodyHalfW + headR * 0.34f,
            shoulderY + headR * 0.62f - sin(phase * 0.9f) * headR * 0.05f
        )
    }
    drawLine(
        color = c(outfit), start = rightShoulder, end = rightHand,
        strokeWidth = armStroke, cap = StrokeCap.Round
    )
    drawCircle(color = c(skin), radius = headR * 0.16f, center = rightHand)
    if (id == "ali-bhai") {
        // Hero wrist watch on the right wrist.
        val wrist = Offset(
            rightShoulder.x + (rightHand.x - rightShoulder.x) * 0.78f,
            rightShoulder.y + (rightHand.y - rightShoulder.y) * 0.78f
        )
        drawCircle(color = c(Color(0xFF10231A)), radius = headR * 0.17f, center = wrist)
        drawCircle(
            color = c(Color(0xFF39FF88).copy(alpha = 0.55f + 0.45f * abs(sin(phase)))),
            radius = headR * 0.10f, center = wrist
        )
    }

    // Body / outfit.
    val bodyPath = Path().apply {
        moveTo(centre.x - bodyHalfW * 0.72f, bodyTop)
        quadraticBezierTo(centre.x, bodyTop - headR * 0.16f, centre.x + bodyHalfW * 0.72f, bodyTop)
        lineTo(centre.x + bodyHalfW, bodyBottom)
        quadraticBezierTo(centre.x, bodyBottom + headR * 0.14f, centre.x - bodyHalfW, bodyBottom)
        close()
    }
    drawPath(path = bodyPath, color = c(outfit))
    when (id) {
        "zimi" -> {
            // Dress collar + bow + skirt band.
            drawOval(
                color = c(Color.White),
                topLeft = Offset(centre.x - headR * 0.30f, bodyTop - headR * 0.06f),
                size = Size(headR * 0.60f, headR * 0.26f)
            )
            drawCircle(color = c(Color(0xFFFF5FBF)), radius = headR * 0.11f,
                center = Offset(centre.x, bodyTop + headR * 0.16f))
            drawRoundRect(
                color = c(Color(0xFF0A8F52)),
                topLeft = Offset(centre.x - bodyHalfW * 0.96f, bodyBottom - headR * 0.30f),
                size = Size(bodyHalfW * 1.92f, headR * 0.16f),
                cornerRadius = CornerRadius(headR * 0.08f, headR * 0.08f)
            )
        }
        "black-boy" -> {
            // Hoodie pocket + neon zip line.
            drawLine(
                color = c(outfitAccent), start = Offset(centre.x, bodyTop + headR * 0.05f),
                end = Offset(centre.x, bodyBottom - headR * 0.30f),
                strokeWidth = headR * 0.045f, cap = StrokeCap.Round
            )
            drawRoundRect(
                color = c(Color(0xFF242E42)),
                topLeft = Offset(centre.x - headR * 0.42f, bodyBottom - headR * 0.52f),
                size = Size(headR * 0.84f, headR * 0.34f),
                cornerRadius = CornerRadius(headR * 0.10f, headR * 0.10f)
            )
        }
        "dr-jhatka" -> {
            // Lab coat opening, shirt and tie.
            val shirt = Path().apply {
                moveTo(centre.x - headR * 0.34f, bodyTop)
                lineTo(centre.x + headR * 0.34f, bodyTop)
                lineTo(centre.x + headR * 0.20f, bodyBottom)
                lineTo(centre.x - headR * 0.20f, bodyBottom)
                close()
            }
            drawPath(path = shirt, color = c(Color(0xFFB3E5FC)))
            drawRoundRect(
                color = c(Color(0xFFD32F2F)),
                topLeft = Offset(centre.x - headR * 0.07f, bodyTop + headR * 0.10f),
                size = Size(headR * 0.14f, headR * 0.62f),
                cornerRadius = CornerRadius(headR * 0.06f, headR * 0.06f)
            )
            drawRoundRect(
                color = c(Color(0xFFECEFF1)),
                topLeft = Offset(centre.x + headR * 0.34f, bodyTop + headR * 0.55f),
                size = Size(headR * 0.30f, headR * 0.26f),
                cornerRadius = CornerRadius(headR * 0.05f, headR * 0.05f)
            )
        }
        else -> {
            // Ali Bhai hero jacket: white chest panel + emblem.
            drawRoundRect(
                color = c(Color.White),
                topLeft = Offset(centre.x - headR * 0.36f, bodyTop + headR * 0.04f),
                size = Size(headR * 0.72f, headR * 0.95f),
                cornerRadius = CornerRadius(headR * 0.18f, headR * 0.18f)
            )
            drawCircle(color = c(Color(0xFF0E9F5A)), radius = headR * 0.17f,
                center = Offset(centre.x, bodyTop + headR * 0.42f))
            drawCircle(color = c(Color(0xFFB2FF59)), radius = headR * 0.10f,
                center = Offset(centre.x, bodyTop + headR * 0.42f))
        }
    }

    // Neck + ears + head.
    drawRoundRect(
        color = c(skinShade),
        topLeft = Offset(centre.x - headR * 0.18f, headC.y + headR * 0.62f),
        size = Size(headR * 0.36f, headR * 0.34f),
        cornerRadius = CornerRadius(headR * 0.14f, headR * 0.14f)
    )
    listOf(-1f, 1f).forEach { side ->
        drawCircle(
            color = c(skin), radius = headR * 0.17f,
            center = Offset(headC.x + side * headR * 0.97f, headC.y + headR * 0.08f)
        )
    }
    drawCircle(color = c(skin), radius = headR, center = headC)
    // Soft face shading.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.20f * alpha), Color.Transparent),
            center = Offset(headC.x - headR * 0.35f, headC.y - headR * 0.45f),
            radius = headR * 1.15f
        ),
        radius = headR, center = headC
    )

    // Hair / headwear per character.
    when (id) {
        "zimi" -> {
            // Fringe with a centre part + side locks + bow.
            val fringe = Path().apply {
                moveTo(headC.x - headR, headC.y - headR * 0.05f)
                quadraticBezierTo(
                    headC.x - headR * 0.95f, headC.y - headR * 1.08f,
                    headC.x, headC.y - headR * 1.02f
                )
                quadraticBezierTo(
                    headC.x + headR * 0.95f, headC.y - headR * 1.08f,
                    headC.x + headR, headC.y - headR * 0.05f
                )
                quadraticBezierTo(
                    headC.x + headR * 0.55f, headC.y - headR * 0.52f,
                    headC.x + headR * 0.18f, headC.y - headR * 0.34f
                )
                quadraticBezierTo(
                    headC.x, headC.y - headR * 0.58f,
                    headC.x - headR * 0.18f, headC.y - headR * 0.34f
                )
                quadraticBezierTo(
                    headC.x - headR * 0.55f, headC.y - headR * 0.52f,
                    headC.x - headR, headC.y - headR * 0.05f
                )
                close()
            }
            drawPath(path = fringe, color = c(hair))
            val bowC = Offset(headC.x + headR * 0.58f, headC.y - headR * 0.88f)
            listOf(-1f, 1f).forEach { side ->
                drawOval(
                    color = c(Color(0xFFFF5FBF)),
                    topLeft = Offset(bowC.x + side * headR * 0.20f - headR * 0.17f, bowC.y - headR * 0.13f),
                    size = Size(headR * 0.34f, headR * 0.26f)
                )
            }
            drawCircle(color = c(Color(0xFFE91E63)), radius = headR * 0.10f, center = bowC)
        }
        "black-boy" -> {
            // Hood ring around the head.
            drawArc(
                color = c(hair), startAngle = 150f, sweepAngle = 240f, useCenter = false,
                topLeft = Offset(headC.x - headR * 1.10f, headC.y - headR * 1.10f),
                size = Size(headR * 2.20f, headR * 2.20f),
                style = Stroke(width = headR * 0.34f, cap = StrokeCap.Round)
            )
            drawArc(
                color = c(outfitAccent.copy(alpha = 0.85f)), startAngle = 185f, sweepAngle = 170f,
                useCenter = false,
                topLeft = Offset(headC.x - headR * 1.10f, headC.y - headR * 1.10f),
                size = Size(headR * 2.20f, headR * 2.20f),
                style = Stroke(width = headR * 0.055f, cap = StrokeCap.Round)
            )
        }
        "dr-jhatka" -> {
            // Bald shine + grey side tufts.
            drawOval(
                color = c(Color.White.copy(alpha = 0.35f)),
                topLeft = Offset(headC.x - headR * 0.55f, headC.y - headR * 0.92f),
                size = Size(headR * 0.62f, headR * 0.30f)
            )
            listOf(-1f, 1f).forEach { side ->
                drawOval(
                    color = c(hair),
                    topLeft = Offset(headC.x + side * headR * 0.88f - headR * 0.20f, headC.y - headR * 0.42f),
                    size = Size(headR * 0.40f, headR * 0.62f)
                )
            }
        }
        else -> {
            // Ali Bhai spiky hair.
            val spikes = Path().apply {
                moveTo(headC.x - headR * 0.98f, headC.y - headR * 0.18f)
                val pts = listOf(
                    -0.92f to -0.78f, -0.62f to -0.52f, -0.48f to -1.12f,
                    -0.18f to -0.66f, 0.02f to -1.22f, 0.26f to -0.68f,
                    0.52f to -1.10f, 0.70f to -0.54f, 0.96f to -0.80f,
                    0.98f to -0.18f, 0.55f to -0.44f, 0f to -0.34f, -0.55f to -0.44f
                )
                pts.forEach { (x, y) -> lineTo(headC.x + x * headR, headC.y + y * headR) }
                close()
            }
            drawPath(path = spikes, color = c(hair))
        }
    }

    // Face geometry.
    val eyeY = headC.y + headR * 0.02f
    val eyeDX = headR * 0.38f
    val eyeW = headR * if (id == "zimi") 0.30f else 0.26f
    val eyeHBase = headR * if (listening) 0.40f else 0.36f
    val eyeH = eyeHBase * (1f - blink * 0.92f)
    // Pupil wander / thinking look-up.
    val pupilDX = when {
        thinking -> headR * 0.05f
        listening -> 0f
        else -> sin(phase * 0.35f) * headR * 0.035f
    }
    val pupilDY = if (thinking) -headR * 0.07f else 0f

    listOf(-1f, 1f).forEach { side ->
        val eyeC = Offset(headC.x + side * eyeDX, eyeY)
        if (blink > 0.75f) {
            // Closed happy lid line.
            drawArc(
                color = c(Color(0xFF33231F)), startAngle = 15f, sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(eyeC.x - eyeW / 2f, eyeC.y - eyeHBase * 0.30f),
                size = Size(eyeW, eyeHBase * 0.62f),
                style = Stroke(width = headR * 0.045f, cap = StrokeCap.Round)
            )
        } else {
            drawOval(
                color = c(Color.White),
                topLeft = Offset(eyeC.x - eyeW / 2f, eyeC.y - eyeH / 2f),
                size = Size(eyeW, eyeH)
            )
            drawCircle(
                color = c(iris), radius = eyeW * 0.34f,
                center = Offset(eyeC.x + pupilDX, eyeC.y + pupilDY)
            )
            drawCircle(
                color = c(Color(0xFF1A1210)), radius = eyeW * 0.18f,
                center = Offset(eyeC.x + pupilDX, eyeC.y + pupilDY)
            )
            drawCircle(
                color = c(Color.White), radius = eyeW * 0.09f,
                center = Offset(eyeC.x + pupilDX - eyeW * 0.10f, eyeC.y + pupilDY - eyeH * 0.16f)
            )
            drawCircle(
                color = c(Color.White.copy(alpha = 0.85f)), radius = eyeW * 0.045f,
                center = Offset(eyeC.x + pupilDX + eyeW * 0.12f, eyeC.y + pupilDY + eyeH * 0.14f)
            )
            if (id == "zimi") {
                // Eyelashes.
                for (i in 0 until 3) {
                    val lx = eyeC.x + side * (eyeW * 0.28f + i * eyeW * 0.16f)
                    drawLine(
                        color = c(Color(0xFF33231F)),
                        start = Offset(lx, eyeC.y - eyeH * 0.42f),
                        end = Offset(lx + side * headR * 0.05f, eyeC.y - eyeH * 0.62f),
                        strokeWidth = headR * 0.035f, cap = StrokeCap.Round
                    )
                }
            }
        }
        // Brows: expression by state.
        val browY = eyeY - eyeHBase * 0.72f + when {
            listening -> -headR * 0.05f
            thinking -> headR * 0.02f
            speaking -> -headR * 0.02f
            else -> 0f
        }
        val browTilt = when {
            thinking -> side * headR * 0.05f
            id == "ali-bhai" -> -side * headR * 0.03f
            else -> 0f
        }
        drawLine(
            color = c(if (id == "dr-jhatka") hair else Color(0xFF3A2A22)),
            start = Offset(eyeC.x - eyeW * 0.46f, browY + browTilt),
            end = Offset(eyeC.x + eyeW * 0.46f, browY - browTilt),
            strokeWidth = headR * if (id == "dr-jhatka") 0.075f else 0.055f,
            cap = StrokeCap.Round
        )
    }

    // Glasses.
    if (id == "black-boy" || id == "dr-jhatka") {
        val lensW = headR * if (id == "black-boy") 0.62f else 0.56f
        val lensH = headR * if (id == "black-boy") 0.44f else 0.56f
        val frame = if (id == "black-boy") Color(0xFF0B0F16) else Color(0xFF455A64)
        listOf(-1f, 1f).forEach { side ->
            val eyeC = Offset(headC.x + side * eyeDX, eyeY)
            drawRoundRect(
                color = c(
                    if (id == "black-boy") Color(0xFF00C2FF).copy(alpha = 0.16f)
                    else Color.White.copy(alpha = 0.10f)
                ),
                topLeft = Offset(eyeC.x - lensW / 2f, eyeC.y - lensH / 2f),
                size = Size(lensW, lensH),
                cornerRadius = CornerRadius(headR * 0.14f, headR * 0.14f)
            )
            drawRoundRect(
                color = c(frame),
                topLeft = Offset(eyeC.x - lensW / 2f, eyeC.y - lensH / 2f),
                size = Size(lensW, lensH),
                cornerRadius = CornerRadius(headR * 0.14f, headR * 0.14f),
                style = Stroke(width = headR * 0.055f)
            )
        }
        drawLine(
            color = c(frame),
            start = Offset(headC.x - eyeDX + lensW / 2f, eyeY - headR * 0.04f),
            end = Offset(headC.x + eyeDX - lensW / 2f, eyeY - headR * 0.04f),
            strokeWidth = headR * 0.055f, cap = StrokeCap.Round
        )
        if (id == "black-boy") {
            // Glint sweeping the digital glasses.
            val glintCycle = (phase / (2f * PI.toFloat()) * 0.5f) % 1f
            if (glintCycle < 0.18f) {
                val t = glintCycle / 0.18f
                val gx = headC.x + headR * (-0.62f + 1.24f * t)
                drawLine(
                    color = c(Color.White.copy(alpha = 0.5f * sin(t * PI.toFloat()))),
                    start = Offset(gx - headR * 0.05f, eyeY + headR * 0.16f),
                    end = Offset(gx + headR * 0.05f, eyeY - headR * 0.16f),
                    strokeWidth = headR * 0.035f, cap = StrokeCap.Round
                )
            }
        }
    }

    // Nose + blush.
    drawArc(
        color = c(skinShade), startAngle = 20f, sweepAngle = 120f, useCenter = false,
        topLeft = Offset(headC.x - headR * 0.07f, headC.y + headR * 0.16f),
        size = Size(headR * 0.14f, headR * 0.14f),
        style = Stroke(width = headR * 0.035f, cap = StrokeCap.Round)
    )
    listOf(-1f, 1f).forEach { side ->
        drawOval(
            color = c(Color(0xFFFF9E9E).copy(alpha = if (id == "zimi") 0.55f else 0.35f)),
            topLeft = Offset(headC.x + side * headR * 0.58f - headR * 0.16f, headC.y + headR * 0.30f),
            size = Size(headR * 0.32f, headR * 0.18f)
        )
    }

    // Mouth / mask / moustache.
    val mouthC = Offset(headC.x, headC.y + headR * 0.52f)
    when (id) {
        "black-boy" -> {
            // Mask over the lower face; speaking = pulsing voice lines.
            drawRoundRect(
                color = c(Color(0xFF141A26)),
                topLeft = Offset(headC.x - headR * 0.62f, headC.y + headR * 0.26f),
                size = Size(headR * 1.24f, headR * 0.62f),
                cornerRadius = CornerRadius(headR * 0.30f, headR * 0.30f)
            )
            drawRoundRect(
                color = c(outfitAccent.copy(alpha = 0.9f)),
                topLeft = Offset(headC.x - headR * 0.62f, headC.y + headR * 0.26f),
                size = Size(headR * 1.24f, headR * 0.62f),
                cornerRadius = CornerRadius(headR * 0.30f, headR * 0.30f),
                style = Stroke(width = headR * 0.035f)
            )
            for (i in -2..2) {
                val level = if (speaking) {
                    0.25f + 0.75f * abs(sin(talkPhase * 2.6f + i * 0.7f)) * mouthOpen
                } else 0.22f
                val barH = headR * 0.30f * level
                drawLine(
                    color = c(Color(0xFF00E5FF)),
                    start = Offset(headC.x + i * headR * 0.17f, mouthC.y - barH / 2f),
                    end = Offset(headC.x + i * headR * 0.17f, mouthC.y + barH / 2f),
                    strokeWidth = headR * 0.055f, cap = StrokeCap.Round
                )
            }
        }
        "dr-jhatka" -> {
            // Big friendly moustache above the mouth.
            listOf(-1f, 1f).forEach { side ->
                drawOval(
                    color = c(hair),
                    topLeft = Offset(
                        mouthC.x + side * headR * 0.24f - headR * 0.26f,
                        mouthC.y - headR * 0.24f
                    ),
                    size = Size(headR * 0.52f, headR * 0.24f)
                )
            }
            drawMouth(mouthC, headR, state, mouthOpen, alpha)
        }
        else -> drawMouth(mouthC, headR, state, mouthOpen, alpha)
    }
}

/** Lip-synced mouth: open oval with teeth/tongue while speaking, smile otherwise. */
private fun DrawScope.drawMouth(
    mouthC: Offset,
    headR: Float,
    state: VoiceUiState,
    mouthOpen: Float,
    alpha: Float
) {
    fun c(color: Color) = color.copy(alpha = color.alpha * alpha)
    when {
        state == VoiceUiState.SPEAKING -> {
            val mw = headR * (0.34f + 0.08f * mouthOpen)
            val mh = headR * 0.36f * mouthOpen.coerceAtLeast(0.12f)
            drawOval(
                color = c(Color(0xFF9E4453)),
                topLeft = Offset(mouthC.x - mw / 2f - headR * 0.02f, mouthC.y - mh / 2f - headR * 0.02f),
                size = Size(mw + headR * 0.04f, mh + headR * 0.04f)
            )
            drawOval(
                color = c(Color(0xFF4A0E18)),
                topLeft = Offset(mouthC.x - mw / 2f, mouthC.y - mh / 2f),
                size = Size(mw, mh)
            )
            if (mouthOpen > 0.4f) {
                drawOval(
                    color = c(Color(0xFFFFF6EC)),
                    topLeft = Offset(mouthC.x - mw * 0.36f, mouthC.y - mh * 0.50f),
                    size = Size(mw * 0.72f, mh * 0.34f)
                )
            }
            drawOval(
                color = c(Color(0xFFE5738A).copy(alpha = 0.9f * mouthOpen)),
                topLeft = Offset(mouthC.x - mw * 0.30f, mouthC.y + mh * 0.02f),
                size = Size(mw * 0.60f, mh * 0.46f)
            )
        }
        state == VoiceUiState.LISTENING -> {
            // Small attentive "o".
            drawOval(
                color = c(Color(0xFF9E4453)),
                topLeft = Offset(mouthC.x - headR * 0.07f, mouthC.y - headR * 0.09f),
                size = Size(headR * 0.14f, headR * 0.18f)
            )
        }
        state == VoiceUiState.PROCESSING -> {
            // Thoughtful wavy line.
            val path = Path().apply {
                moveTo(mouthC.x - headR * 0.18f, mouthC.y)
                quadraticBezierTo(
                    mouthC.x - headR * 0.06f, mouthC.y - headR * 0.06f,
                    mouthC.x, mouthC.y
                )
                quadraticBezierTo(
                    mouthC.x + headR * 0.06f, mouthC.y + headR * 0.06f,
                    mouthC.x + headR * 0.18f, mouthC.y
                )
            }
            drawPath(
                path = path, color = c(Color(0xFF9E4453)),
                style = Stroke(width = headR * 0.045f, cap = StrokeCap.Round)
            )
        }
        else -> {
            // Warm smile.
            drawArc(
                color = c(Color(0xFF9E4453)), startAngle = 15f, sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(mouthC.x - headR * 0.24f, mouthC.y - headR * 0.20f),
                size = Size(headR * 0.48f, headR * 0.40f),
                style = Stroke(width = headR * 0.055f, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Overload taking the process-wide [VoiceSessionState] singleton directly.
 */
@Composable
fun AnimatedCharacter(
    character: CharacterDef,
    state: VoiceSessionState,
    modifier: Modifier = Modifier,
    entranceKey: Any = character.id,
    showName: Boolean = true,
    compact: Boolean = false
) {
    val isSpeaking by state.isSpeaking.collectAsState()
    val isListening by state.isListening.collectAsState()
    val isActive by state.isSessionActive.collectAsState()
    val statusText by state.statusText.collectAsState()
    val uiState = when {
        isSpeaking -> VoiceUiState.SPEAKING
        isListening -> VoiceUiState.LISTENING
        statusText.contains("ভাব", ignoreCase = true) ||
            statusText.contains("process", ignoreCase = true) ||
            statusText.contains("think", ignoreCase = true) -> VoiceUiState.PROCESSING
        isActive -> VoiceUiState.IDLE
        else -> VoiceUiState.DISCONNECTED
    }
    AnimatedCharacter(
        character = character,
        state = uiState,
        modifier = modifier,
        entranceKey = entranceKey,
        showName = showName,
        compact = compact
    )
}
