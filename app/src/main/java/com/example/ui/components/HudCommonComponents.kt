package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.GeminiConnectionState
import com.example.ui.theme.CyanBorderSubtle
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SlateDim
import com.example.ui.theme.StatusErrorCoral
import com.example.ui.theme.StatusOnlineGreen
import com.example.ui.theme.StatusSpeakingTeal
import com.example.ui.theme.StatusThinkingAmber
import com.example.ui.theme.SurfaceGlass
import com.example.ui.theme.VoidBlack
import com.example.ui.viewmodel.AssistantStatus

@Composable
fun HudBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(VoidBlack, DeepNavy, VoidBlack)
                )
            )
    ) {
        Image(
            painter = painterResource(id = R.drawable.bg_hud_mesh_1798553058416),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.38f)
        )
        content()
    }
}

@Composable
fun HudGlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = CyanBorderSubtle,
    backgroundColor: Color = SurfaceGlass,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        content()
    }
}

@Composable
fun StatusBadgePill(
    status: AssistantStatus,
    modifier: Modifier = Modifier
) {
    val labelRes = when (status) {
        AssistantStatus.ONLINE -> R.string.status_online
        AssistantStatus.LISTENING -> R.string.status_listening
        AssistantStatus.THINKING -> R.string.status_thinking
        AssistantStatus.SPEAKING -> R.string.status_speaking
        AssistantStatus.OFFLINE -> R.string.status_offline
        AssistantStatus.ERROR -> R.string.status_error
        AssistantStatus.MIC_MUTED -> R.string.status_mic_muted
    }
    val targetColor = when (status) {
        AssistantStatus.ONLINE -> ElectricCyan
        AssistantStatus.LISTENING -> ElectricCyan
        AssistantStatus.THINKING -> StatusThinkingAmber
        AssistantStatus.SPEAKING -> StatusSpeakingTeal
        AssistantStatus.OFFLINE -> SlateDim
        AssistantStatus.ERROR -> StatusErrorCoral
        AssistantStatus.MIC_MUTED -> SlateDim
    }
    val dotColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(250),
        label = "status_dot_color"
    )

    val pulse = rememberInfiniteTransition(label = "status_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = if (status == AssistantStatus.ONLINE || status == AssistantStatus.MIC_MUTED) 0.7f else 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (status == AssistantStatus.THINKING) 500 else 1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = dotColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = dotColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun GeminiConnectionChip(
    state: GeminiConnectionState,
    modifier: Modifier = Modifier
) {
    val labelRes = when (state) {
        GeminiConnectionState.ONLINE -> R.string.gemini_connected
        GeminiConnectionState.CONNECTING -> R.string.gemini_connecting
        GeminiConnectionState.OFFLINE -> R.string.gemini_offline
        GeminiConnectionState.ERROR -> R.string.gemini_error
    }
    val color = when (state) {
        GeminiConnectionState.ONLINE -> StatusOnlineGreen
        GeminiConnectionState.CONNECTING -> StatusThinkingAmber
        GeminiConnectionState.OFFLINE -> SlateDim
        GeminiConnectionState.ERROR -> StatusErrorCoral
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = DeepNavy.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1
            )
        }
    }
}
