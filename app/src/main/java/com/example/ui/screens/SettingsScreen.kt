package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.util.AppUpdateChecker
import com.example.util.UpdateCheckResult
import kotlinx.coroutines.launch
import com.example.ui.components.HudGlassCard
import com.example.ui.theme.CyanBorderSubtle
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MistCyan
import com.example.ui.theme.SlateDim
import com.example.ui.theme.StatusOnlineGreen
import com.example.ui.theme.StatusSpeakingTeal
import com.example.ui.theme.StatusThinkingAmber
import com.example.ui.theme.SurfaceNavy
import com.example.ui.viewmodel.JarvisUiState
import com.example.util.TimeZoneHelper
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: JarvisUiState,
    hasMicPermission: Boolean,
    isWakeServiceRunning: Boolean,
    onBack: () -> Unit,
    onSaveIdentity: (String, String) -> Unit,
    onTimeZoneSelected: (String) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onSpeechVolumeChange: (Float) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onHandsFreeVoiceChange: (Boolean) -> Unit,
    onVoiceSelected: (String) -> Unit,
    onApplyMalePreset: () -> Unit,
    onConfirmActionsChange: (Boolean) -> Unit,
    onWakeWordPreparedChange: (Boolean) -> Unit,
    onTestVoice: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val prefs = uiState.preferences
    val scope = rememberCoroutineScope()

    var userNameInput by rememberSaveable(prefs.userName) { mutableStateOf(prefs.userName) }
    var assistantNameInput by rememberSaveable(prefs.assistantName) { mutableStateOf(prefs.assistantName) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }

    val voiceSample = stringResource(R.string.settings_voice_sample, prefs.userName)

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_desc),
                        tint = ElectricCyan
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = ElectricCyan
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Identity Section
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_identity),
                    icon = Icons.Rounded.PersonOutline
                ) {
                    OutlinedTextField(
                        value = userNameInput,
                        onValueChange = { userNameInput = it },
                        label = { Text(stringResource(R.string.settings_user_name)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = CyanBorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_user_name_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = assistantNameInput,
                        onValueChange = { assistantNameInput = it },
                        label = { Text(stringResource(R.string.settings_assistant_name)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = CyanBorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_assistant_name_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onSaveIdentity(userNameInput, assistantNameInput) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("save_identity_button")
                    ) {
                        Text(stringResource(R.string.settings_save_identity))
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.settings_timezone_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TimeZoneHelper.options.forEach { option ->
                            FilterChip(
                                selected = prefs.timeZoneId == option.id,
                                onClick = { onTimeZoneSelected(option.id) },
                                label = { Text(option.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = ElectricCyan
                                )
                            )
                        }
                    }
                }

                // 2. Voice & Audio Controls (PT-BR)
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_voice),
                    icon = Icons.Rounded.RecordVoiceOver
                ) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_auto_speak),
                        subtitle = stringResource(R.string.settings_auto_speak_desc),
                        checked = prefs.autoSpeakEnabled,
                        onCheckedChange = onAutoSpeakChange,
                        tag = "auto_speak_switch"
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_hands_free),
                        subtitle = stringResource(R.string.settings_hands_free_desc),
                        checked = prefs.handsFreeVoiceEnabled,
                        onCheckedChange = onHandsFreeVoiceChange,
                        tag = "hands_free_voice_switch"
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    LabeledSlider(
                        label = stringResource(R.string.settings_speech_rate),
                        valueLabel = "${((prefs.speechRate * 10f).roundToInt() / 10f)}x",
                        value = prefs.speechRate,
                        valueRange = 0.6f..1.8f,
                        onValueChange = onSpeechRateChange
                    )

                    LabeledSlider(
                        label = stringResource(R.string.settings_speech_pitch),
                        valueLabel = "${((prefs.speechPitch * 100f).roundToInt())}%",
                        value = prefs.speechPitch,
                        valueRange = 0.6f..1.4f,
                        onValueChange = onSpeechPitchChange
                    )

                    LabeledSlider(
                        label = stringResource(R.string.settings_speech_volume),
                        valueLabel = "${(prefs.speechVolume * 100f).roundToInt()}%",
                        value = prefs.speechVolume,
                        valueRange = 0.0f..1.0f,
                        onValueChange = onSpeechVolumeChange
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(R.string.settings_voice_select),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = prefs.selectedVoiceName.isBlank(),
                            onClick = { onVoiceSelected("") },
                            label = { Text(stringResource(R.string.settings_voice_auto)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                selectedLabelColor = ElectricCyan
                            )
                        )
                        uiState.availableVoices.take(8).forEach { voice ->
                            FilterChip(
                                selected = prefs.selectedVoiceName == voice.name,
                                onClick = { onVoiceSelected(voice.name) },
                                label = { Text(voice.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = ElectricCyan
                                )
                            )
                        }
                    }

                    if (uiState.availableVoices.none { it.isLikelyMale }) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.settings_voice_hint_none),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StatusThinkingAmber
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onApplyMalePreset,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = SurfaceNavy,
                                contentColor = ElectricCyan
                            ),
                            border = BorderStroke(1.dp, CyanBorderSubtle),
                            modifier = Modifier.testTag("male_voice_preset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_voice_male_preset))
                        }

                        TextButton(
                            onClick = {
                                val ttsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(ttsIntent) }
                            },
                            modifier = Modifier.testTag("download_tts_voices_button")
                        ) {
                            Text(
                                text = stringResource(R.string.settings_voice_download),
                                color = MistCyan
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { onTestVoice(voiceSample) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ElectricCyan.copy(alpha = 0.18f),
                                contentColor = ElectricCyan
                            ),
                            border = BorderStroke(1.dp, CyanBorderSubtle),
                            modifier = Modifier.testTag("test_voice_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_voice_test))
                        }

                        if (uiState.isSpeaking) {
                            FilledTonalButton(
                                onClick = onStopSpeaking,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = StatusSpeakingTeal.copy(alpha = 0.18f),
                                    contentColor = StatusSpeakingTeal
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.StopCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.stop_speaking))
                            }
                        }
                    }
                }

                // 3. Security & Permissions
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_security),
                    icon = Icons.Rounded.Security
                ) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_confirm_actions),
                        subtitle = stringResource(R.string.settings_confirm_actions_desc),
                        checked = prefs.confirmActionsEnabled,
                        onCheckedChange = onConfirmActionsChange,
                        tag = "confirm_actions_switch"
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(
                                if (hasMicPermission) R.string.settings_mic_status_granted
                                else R.string.settings_mic_status_denied
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (hasMicPermission) StatusOnlineGreen else StatusThinkingAmber
                        )
                        TextButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.action_open_settings),
                                color = ElectricCyan
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.settings_security_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MistCyan
                    )
                }

                // 4. Modo Sentinela ("Olá Fabrício")
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_automation),
                    icon = Icons.Rounded.Hearing
                ) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_wake_word_title),
                        subtitle = stringResource(R.string.settings_wake_word_desc),
                        checked = isWakeServiceRunning,
                        onCheckedChange = onWakeWordPreparedChange,
                        tag = "wake_word_switch"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            if (isWakeServiceRunning) R.string.settings_wake_status_on
                            else R.string.settings_wake_status_off
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isWakeServiceRunning) StatusOnlineGreen else SlateDim
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = {
                            val batteryIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(batteryIntent) }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = SurfaceNavy,
                            contentColor = ElectricCyan
                        ),
                        border = BorderStroke(1.dp, CyanBorderSubtle),
                        modifier = Modifier.testTag("wake_battery_settings_button")
                    ) {
                        Text(stringResource(R.string.settings_wake_battery_button))
                    }
                }

                // 5. In-app update check (opens browser for safe installation)
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_install),
                    icon = Icons.Rounded.InstallMobile
                ) {
                    Text(
                        text = stringResource(
                            R.string.settings_version_label,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.settings_install_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MistCyan
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    when (val result = updateResult) {
                        is UpdateCheckResult.Available -> {
                            Text(
                                text = result.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusOnlineGreen
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        is UpdateCheckResult.Unavailable -> {
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusThinkingAmber
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        is UpdateCheckResult.Error -> {
                            Text(
                                text = result.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusThinkingAmber
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        null -> Unit
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (!isCheckingUpdate) {
                                    isCheckingUpdate = true
                                    scope.launch {
                                        updateResult = AppUpdateChecker.checkLatestRelease()
                                        isCheckingUpdate = false
                                    }
                                }
                            },
                            enabled = !isCheckingUpdate,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = SurfaceNavy,
                                contentColor = ElectricCyan
                            ),
                            border = BorderStroke(1.dp, CyanBorderSubtle),
                            modifier = Modifier.testTag("check_update_button")
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = ElectricCyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (isCheckingUpdate) R.string.settings_checking_update
                                    else R.string.settings_check_update
                                )
                            )
                        }

                        val targetUrl = when (val result = updateResult) {
                            is UpdateCheckResult.Available -> result.downloadUrl
                            is UpdateCheckResult.Unavailable -> result.releasePageUrl
                            is UpdateCheckResult.Error -> result.releasePageUrl
                            null -> AppUpdateChecker.LATEST_RELEASE_PAGE_URL
                        }
                        Button(
                            onClick = {
                                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(viewIntent) }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("download_update_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (updateResult is UpdateCheckResult.Available) {
                                        R.string.settings_download_update
                                    } else {
                                        R.string.settings_open_releases
                                    }
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    HudGlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = ElectricCyan
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MistCyan
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = ElectricCyan,
                uncheckedThumbColor = SlateDim,
                uncheckedTrackColor = SurfaceNavy
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = ElectricCyan
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = ElectricCyan,
                activeTrackColor = ElectricCyan,
                inactiveTrackColor = SurfaceNavy
            )
        )
    }
}
