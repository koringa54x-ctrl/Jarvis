package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.BrightAqua
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SlateDim
import com.example.ui.theme.StatusErrorCoral
import com.example.ui.theme.StatusSpeakingTeal
import com.example.ui.theme.StatusThinkingAmber
import com.example.ui.theme.VoidBlack
import com.example.ui.viewmodel.AssistantStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisCoreOrb(
    status: AssistantStatus,
    rmsLevel: Float,
    micEnabled: Boolean,
    onCoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 248.dp
) {
    val targetAccent = when (status) {
        AssistantStatus.LISTENING -> BrightAqua
        AssistantStatus.THINKING -> StatusThinkingAmber
        AssistantStatus.SPEAKING -> StatusSpeakingTeal
        AssistantStatus.ERROR -> StatusErrorCoral
        AssistantStatus.OFFLINE -> SlateDim
        AssistantStatus.MIC_MUTED -> SlateDim
        AssistantStatus.ONLINE -> ElectricCyan
    }

    val accent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 360),
        label = "core_accent"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = when (status) {
            AssistantStatus.LISTENING -> rmsLevel.coerceIn(0.12f, 1.0f)
            AssistantStatus.SPEAKING -> 0.52f
            AssistantStatus.THINKING -> 0.30f
            else -> 0.08f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 280f),
        label = "rms_smooth"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_core_anim")
    val slowRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "slow_rotation"
    )
    val counterRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "counter_rotation"
    )
    val fastRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fast_rotation"
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_phase"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Box(
        modifier = modifier.size(orbSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.28f + 0.14f * pulsePhase + 0.12f * smoothedRms),
                        accent.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            // Expanding live sound wave rings when listening or speaking
            if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                for (i in 0..2) {
                    val progress = ((wavePhase / (2f * PI).toFloat()) + i / 3f) % 1f
                    val ringRadius = maxRadius * (0.40f + progress * 0.56f * (0.82f + 0.18f * smoothedRms))
                    val ringAlpha = (1f - progress) * (0.38f + 0.28f * smoothedRms)
                    drawCircle(
                        color = accent.copy(alpha = ringAlpha),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = (2.2f + (1f - progress) * 2.5f).dp.toPx())
                    )
                }
            }

            // Outer precision tick ring
            val tickRadius = maxRadius * 0.87f
            rotate(degrees = slowRotation * 0.5f, pivot = center) {
                for (i in 0 until 48) {
                    val angleRad = Math.toRadians((i * 7.5).toDouble())
                    val isMajor = i % 6 == 0
                    val isMid = i % 3 == 0
                    val tickLen = when {
                        isMajor -> maxRadius * 0.07f
                        isMid -> maxRadius * 0.045f
                        else -> maxRadius * 0.025f
                    }
                    val start = Offset(
                        center.x + (tickRadius - tickLen) * cos(angleRad).toFloat(),
                        center.y + (tickRadius - tickLen) * sin(angleRad).toFloat()
                    )
                    val end = Offset(
                        center.x + tickRadius * cos(angleRad).toFloat(),
                        center.y + tickRadius * sin(angleRad).toFloat()
                    )
                    drawLine(
                        color = accent.copy(alpha = if (isMajor) 0.72f else 0.28f),
                        start = start,
                        end = end,
                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Outer segmented holographic arc ring
            val outerArcRadius = maxRadius * 0.78f
            rotate(degrees = slowRotation, pivot = center) {
                val arcSize = Size(outerArcRadius * 2f, outerArcRadius * 2f)
                val topLeft = Offset(center.x - outerArcRadius, center.y - outerArcRadius)
                listOf(0f to 62f, 90f to 48f, 178f to 74f, 275f to 52f).forEach { (start, sweep) ->
                    drawArc(
                        color = accent.copy(alpha = 0.55f),
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Middle counter-rotating dual arc ring
            val midArcRadius = maxRadius * 0.66f
            rotate(
                degrees = if (status == AssistantStatus.THINKING) fastRotation else counterRotation,
                pivot = center
            ) {
                val arcSize = Size(midArcRadius * 2f, midArcRadius * 2f)
                val topLeft = Offset(center.x - midArcRadius, center.y - midArcRadius)
                listOf(20f to 110f, 165f to 85f, 280f to 55f).forEach { (start, sweep) ->
                    drawArc(
                        color = accent.copy(alpha = if (status == AssistantStatus.THINKING) 0.9f else 0.68f),
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Radial audio equalizer bars around core
            val eqBaseRadius = maxRadius * 0.50f
            val barCount = 32
            for (i in 0 until barCount) {
                val angle = (i.toFloat() / barCount) * (2f * PI).toFloat()
                val harmonic = (sin(wavePhase * 2f + i * 0.65f) * 0.5f + 0.5f)
                val barMagnitude = when (status) {
                    AssistantStatus.LISTENING -> 0.04f + smoothedRms * 0.14f * (0.45f + 0.55f * harmonic)
                    AssistantStatus.SPEAKING -> 0.03f + 0.11f * (0.35f + 0.65f * harmonic)
                    AssistantStatus.THINKING -> 0.025f + 0.06f * harmonic
                    else -> 0.018f + 0.02f * pulsePhase
                }
                val innerR = eqBaseRadius
                val outerR = eqBaseRadius + maxRadius * barMagnitude
                drawLine(
                    color = accent.copy(
                        alpha = when (status) {
                            AssistantStatus.LISTENING, AssistantStatus.SPEAKING -> 0.55f + 0.35f * harmonic
                            else -> 0.35f
                        }
                    ),
                    start = Offset(center.x + innerR * cos(angle), center.y + innerR * sin(angle)),
                    end = Offset(center.x + outerR * cos(angle), center.y + outerR * sin(angle)),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Subtle inner dark containment ring
            drawCircle(
                color = VoidBlack.copy(alpha = 0.72f),
                radius = maxRadius * 0.43f,
                center = center
            )
            drawCircle(
                color = accent.copy(alpha = 0.8f),
                radius = maxRadius * 0.43f,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )
        }

        // Interactive central button inside the holographic core
        val centerButtonSize = (orbSize * 0.37f).coerceAtLeast(80.dp)
        val contentDescription = when {
            status == AssistantStatus.LISTENING -> stringResource(R.string.mic_stop_desc)
            status == AssistantStatus.SPEAKING -> stringResource(R.string.stop_speaking_desc)
            !micEnabled -> stringResource(R.string.mic_toggle_off)
            else -> stringResource(R.string.mic_start_desc)
        }
        val icon = when {
            status == AssistantStatus.LISTENING -> Icons.Rounded.GraphicEq
            status == AssistantStatus.THINKING -> Icons.Rounded.Psychology
            status == AssistantStatus.SPEAKING -> Icons.Rounded.Stop
            !micEnabled -> Icons.Rounded.MicOff
            else -> Icons.Rounded.Mic
        }

        Box(
            modifier = Modifier
                .size(centerButtonSize)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.36f + 0.14f * pulsePhase),
                            DeepNavy.copy(alpha = 0.96f)
                        )
                    )
                )
                .border(
                    width = 1.8.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(accent, accent.copy(alpha = 0.35f))
                    ),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true, color = accent),
                    onClick = onCoreClick
                )
                .testTag("core_mic_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(38.dp)
            )
        }
    }
}
