package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.GeminiConnectionChip
import com.example.ui.components.HudGlassCard
import com.example.ui.components.JarvisCoreOrb
import com.example.ui.components.StatusBadgePill
import com.example.ui.theme.CyanBorderStrong
import com.example.ui.theme.CyanBorderSubtle
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorContainerDark
import com.example.ui.theme.MistCyan
import com.example.ui.theme.SlateDim
import com.example.ui.theme.StatusErrorCoral
import com.example.ui.theme.StatusSpeakingTeal
import com.example.ui.theme.StatusThinkingAmber
import com.example.ui.theme.SurfaceNavy
import com.example.ui.viewmodel.AssistantStatus
import com.example.ui.viewmodel.JarvisUiState
import com.example.util.TimeZoneHelper
import kotlinx.coroutines.delay
import java.util.Calendar

@Composable
fun CoreHomeScreen(
    uiState: JarvisUiState,
    onMicCoreClick: () -> Unit,
    onLaunchVoiceDialog: () -> Unit,
    onToggleMicEnabled: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSpeakLatest: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenAppsPicker: () -> Unit,
    onRetryLast: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    // Live ticking clock updated every second
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val timeZoneId = uiState.preferences.timeZoneId
    val timeText = remember(nowMillis / 1000L, timeZoneId) {
        TimeZoneHelper.format("HH:mm:ss", nowMillis, timeZoneId)
    }
    val dateText = remember(nowMillis / 60_000L, timeZoneId) {
        val formatted = TimeZoneHelper.format("EEEE, d 'de' MMMM", nowMillis, timeZoneId)
            .replaceFirstChar { it.uppercase() }
        "$formatted · ${TimeZoneHelper.shortLabel(timeZoneId)}"
    }
    val greetingText = remember(nowMillis / 60_000L, uiState.preferences.userName, timeZoneId) {
        val hour = Calendar.getInstance(TimeZoneHelper.resolve(timeZoneId))
            .apply { timeInMillis = nowMillis }
            .get(Calendar.HOUR_OF_DAY)
        val prefix = when (hour) {
            in 5..11 -> "Bom dia"
            in 12..17 -> "Boa tarde"
            else -> "Boa noite"
        }
        "$prefix, ${uiState.preferences.userName}"
    }

    fun submitInput() {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty()) {
            onSendMessage(trimmed)
            inputText = ""
            focusManager.clearFocus()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp)
        ) {
            // Top HUD bar: Assistant name + Gemini badge + Settings gear
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.preferences.assistantName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = ElectricCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GeminiConnectionChip(
                            state = uiState.geminiState,
                            modifier = Modifier.testTag("gemini_status_chip")
                        )
                        Text(
                            text = "v${com.example.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateDim
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.testTag("home_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = stringResource(R.string.nav_history),
                            tint = MistCyan
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.settings_desc),
                            tint = ElectricCyan
                        )
                    }
                }
            }

            // Scrollable central stage
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                // Greeting + Live clock & date
                Text(
                    text = greetingText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("hud_clock_text")
                )
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistCyan,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Animated Central Reactor Core
                JarvisCoreOrb(
                    status = uiState.assistantStatus,
                    rmsLevel = uiState.rmsLevel,
                    micEnabled = uiState.micEnabled,
                    onCoreClick = onMicCoreClick,
                    orbSize = 232.dp
                )

                Spacer(modifier = Modifier.height(10.dp))

                StatusBadgePill(
                    status = uiState.assistantStatus,
                    modifier = Modifier.testTag("assistant_status_pill")
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Dedicated Stop Speaking control when active
                AnimatedVisibility(
                    visible = uiState.isSpeaking,
                    enter = fadeIn() + slideInVertically(),
                    exit = fadeOut() + slideOutVertically()
                ) {
                    FilledTonalButton(
                        onClick = onStopSpeaking,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = StatusSpeakingTeal.copy(alpha = 0.2f),
                            contentColor = StatusSpeakingTeal
                        ),
                        border = BorderStroke(1.dp, StatusSpeakingTeal.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .padding(bottom = 10.dp)
                            .testTag("stop_speaking_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.StopCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.stop_speaking),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                // Error banner (red) or soft voice notice (calm amber)
                AnimatedVisibility(visible = uiState.errorMessage != null) {
                    uiState.errorMessage?.let { err ->
                        val isSoft = uiState.isSoftVoiceNotice
                        val accentColor = if (isSoft) StatusThinkingAmber else StatusErrorCoral
                        val bgColor = if (isSoft) SurfaceNavy.copy(alpha = 0.88f) else ErrorContainerDark.copy(alpha = 0.85f)
                        HudGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("error_banner"),
                            borderColor = accentColor.copy(alpha = 0.55f),
                            backgroundColor = bgColor
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(
                                        imageVector = if (isSoft) Icons.Rounded.MicOff else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = onDismissError,
                                        modifier = Modifier.testTag("dismiss_error_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.action_ok),
                                            tint = MistCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    if (isSoft) {
                                        TextButton(
                                            onClick = {
                                                onDismissError()
                                                onLaunchVoiceDialog()
                                            },
                                            modifier = Modifier.testTag("fallback_voice_dialog_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Mic,
                                                contentDescription = null,
                                                tint = ElectricCyan,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Usar diálogo do Google",
                                                color = ElectricCyan
                                            )
                                        }
                                    } else if (uiState.lastUserPrompt != null) {
                                        TextButton(
                                            onClick = onRetryLast,
                                            modifier = Modifier.testTag("retry_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                tint = ElectricCyan,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.action_retry),
                                                color = ElectricCyan
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Live transcript OR preparing mic OR thinking OR streaming Gemini response OR latest reply card
                val displayedLabel = when {
                    uiState.isPreparingMic -> "MICROFONE"
                    uiState.isListening -> stringResource(R.string.transcript_label)
                    uiState.isThinking -> "PROCESSANDO"
                    else -> stringResource(R.string.latest_response_label)
                }
                val displayedText = when {
                    uiState.isPreparingMic -> "Ativando microfone... aguarde um instante para falar."
                    uiState.isListening -> uiState.partialTranscript.ifBlank { "Pode falar agora em português brasileiro..." }
                    uiState.streamingReply.isNotBlank() -> uiState.streamingReply
                    uiState.isThinking -> "Analisando sua solicitação e consultando o Gemini..."
                    uiState.latestReply.isNotBlank() -> uiState.latestReply
                    else -> stringResource(R.string.greeting_subtitle)
                }
                val cardBorder = if (uiState.isListening || uiState.isPreparingMic || uiState.isThinking || uiState.streamingReply.isNotBlank()) {
                    CyanBorderStrong
                } else {
                    CyanBorderSubtle
                }

                HudGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("response_card"),
                    borderColor = cardBorder
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = displayedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan
                                )
                                if (!uiState.isListening && !uiState.latestReplyBadge.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = ElectricCyan.copy(alpha = 0.14f),
                                        border = BorderStroke(0.8.dp, ElectricCyan.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = uiState.latestReplyBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricCyan,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (!uiState.isListening && uiState.latestReply.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        if (uiState.isSpeaking) onStopSpeaking() else onSpeakLatest(uiState.latestReply)
                                    },
                                    modifier = Modifier.testTag("speak_latest_button")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isSpeaking) Icons.Rounded.StopCircle else Icons.Rounded.VolumeUp,
                                        contentDescription = stringResource(R.string.history_speak_desc),
                                        tint = if (uiState.isSpeaking) StatusSpeakingTeal else MistCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = displayedText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = if (uiState.isListening) FontWeight.Medium else FontWeight.Normal
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Quick authorized command chips
                Text(
                    text = stringResource(R.string.quick_commands_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateDim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, bottom = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickCommandChip(
                        label = stringResource(R.string.chip_apps),
                        icon = Icons.Rounded.Apps,
                        onClick = onOpenAppsPicker,
                        tag = "chip_apps"
                    )
                    QuickCommandChip(
                        label = stringResource(R.string.chip_time),
                        icon = Icons.Rounded.Schedule,
                        onClick = { onSendMessage("Que horas são?") },
                        tag = "chip_time"
                    )
                    QuickCommandChip(
                        label = stringResource(R.string.chip_youtube),
                        icon = Icons.Rounded.PlayCircle,
                        onClick = { onSendMessage("Abrir YouTube") },
                        tag = "chip_youtube"
                    )
                    QuickCommandChip(
                        label = stringResource(R.string.chip_reminder),
                        icon = Icons.Rounded.NotificationsActive,
                        onClick = { inputText = "Criar lembrete " },
                        tag = "chip_reminder"
                    )
                    QuickCommandChip(
                        label = stringResource(R.string.chip_search),
                        icon = Icons.Rounded.Search,
                        onClick = { onSendMessage("Pesquisar notícias de tecnologia") },
                        tag = "chip_search"
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Bottom Message Input Dock with Mic Toggle & Send
            HudGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                borderColor = CyanBorderSubtle
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleMicEnabled,
                        modifier = Modifier.testTag("mic_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.micEnabled) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                            contentDescription = stringResource(
                                if (uiState.micEnabled) R.string.mic_toggle_on else R.string.mic_toggle_off
                            ),
                            tint = if (uiState.micEnabled) ElectricCyan else StatusErrorCoral
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.input_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan.copy(alpha = 0.6f),
                            unfocusedBorderColor = CyanBorderSubtle.copy(alpha = 0.35f),
                            cursorColor = ElectricCyan,
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                            focusedContainerColor = SurfaceNavy.copy(alpha = 0.65f),
                            unfocusedContainerColor = SurfaceNavy.copy(alpha = 0.4f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitInput() }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("message_input_field")
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    FilledIconButton(
                        onClick = {
                            if (uiState.isSpeaking && inputText.isBlank()) {
                                onStopSpeaking()
                            } else {
                                submitInput()
                            }
                        },
                        enabled = inputText.isNotBlank() || uiState.isSpeaking,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (uiState.isSpeaking && inputText.isBlank()) StatusSpeakingTeal else ElectricCyan,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            disabledContainerColor = SurfaceNavy,
                            disabledContentColor = SlateDim
                        ),
                        modifier = Modifier.testTag("send_message_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isSpeaking && inputText.isBlank()) {
                                Icons.Rounded.StopCircle
                            } else {
                                Icons.AutoMirrored.Rounded.Send
                            },
                            contentDescription = stringResource(
                                if (uiState.isSpeaking && inputText.isBlank()) R.string.stop_speaking_desc else R.string.send_message_desc
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickCommandChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    tag: String
) {
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElectricCyan,
                modifier = Modifier.size(16.dp)
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = SurfaceNavy.copy(alpha = 0.8f),
            labelColor = MaterialTheme.colorScheme.onBackground
        ),
        border = BorderStroke(1.dp, CyanBorderSubtle),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.testTag(tag)
    )
}
