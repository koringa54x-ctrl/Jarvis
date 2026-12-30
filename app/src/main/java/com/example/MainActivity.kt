package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.firebase.configureAppCheck
import com.example.service.WakeWordServiceController
import com.example.ui.components.HudBackground
import com.example.ui.components.InstalledAppsSheet
import com.example.ui.screens.CoreHomeScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.RemindersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JarvisTheme
import com.example.ui.theme.MistCyan
import com.example.ui.theme.SlateDim
import com.example.ui.theme.SurfaceNavy
import com.example.ui.viewmodel.JarvisViewModel

object JarvisRoutes {
    const val CORE = "core"
    const val HISTORY = "history"
    const val REMINDERS = "reminders"
    const val SETTINGS = "settings"
}

private data class BottomNavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    private val wakeTriggerState = mutableStateOf<Pair<Long, String?>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)
        handleWakeIntent(intent)

        // STEP 2: Enable dark edge-to-edge system bars
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            JarvisTheme {
                JarvisAppRoot(
                    wakeTrigger = wakeTriggerState.value,
                    onWakeTriggerConsumed = { wakeTriggerState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWakeIntent(intent)
    }

    private fun handleWakeIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(WakeWordServiceController.EXTRA_WAKE_TRIGGERED, false) == true) {
            val command = intent.getStringExtra(WakeWordServiceController.EXTRA_WAKE_COMMAND)
            wakeTriggerState.value = System.currentTimeMillis() to command
            intent.removeExtra(WakeWordServiceController.EXTRA_WAKE_TRIGGERED)
            intent.removeExtra(WakeWordServiceController.EXTRA_WAKE_COMMAND)
        }
    }
}

@Composable
private fun JarvisAppRoot(
    wakeTrigger: Pair<Long, String?>? = null,
    onWakeTriggerConsumed: () -> Unit = {},
    viewModel: JarvisViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isWakeRunning by WakeWordServiceController.isRunning.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingStartWakeService by remember { mutableStateOf(false) }
    var showMicConsentDialog by remember { mutableStateOf(false) }

    // Pause background wake listener while foreground mic is active so both never collide
    LaunchedEffect(uiState.isListening, uiState.isPreparingMic) {
        WakeWordServiceController.setForegroundMicActive(
            uiState.isListening || uiState.isPreparingMic
        )
    }

    // Auto-resume background sentinel if user previously turned it ON and mic is granted
    LaunchedEffect(uiState.preferences.wakeWordPrepared, hasMicPermission) {
        if (uiState.preferences.wakeWordPrepared && hasMicPermission && !isWakeRunning) {
            WakeWordServiceController.start(context)
        }
    }

    // Handle wake trigger arriving from "Olá Fabrício" / "Jarvis" Foreground Service
    LaunchedEffect(wakeTrigger) {
        val trigger = wakeTrigger ?: return@LaunchedEffect
        navController.navigate(JarvisRoutes.CORE) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        val cmd = trigger.second
        if (!cmd.isNullOrBlank()) {
            viewModel.handleUserPrompt(cmd, fromVoice = true)
        } else {
            viewModel.startHandsFreeGreetingAndListen("Estou ouvindo!")
        }
        onWakeTriggerConsumed()
    }

    val micDeniedMsg = stringResource(R.string.mic_denied_message)
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.startListening()
        } else {
            viewModel.speakText(micDeniedMsg)
        }
    }

    val voiceDialogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                viewModel.handleUserPrompt(spoken, fromVoice = true)
            }
        }
    }

    fun launchGoogleVoiceDialog() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale seu comando em português...")
        }
        runCatching { voiceDialogLauncher.launch(intent) }
    }

    val wakePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] ?: hasMicPermission
        hasMicPermission = micGranted
        if (micGranted && pendingStartWakeService) {
            pendingStartWakeService = false
            val started = WakeWordServiceController.start(context)
            viewModel.updateWakeWordPrepared(started)
        } else {
            pendingStartWakeService = false
            viewModel.updateWakeWordPrepared(false)
        }
    }

    fun setWakeServiceEnabled(enabled: Boolean) {
        if (!enabled) {
            WakeWordServiceController.stop(context)
            viewModel.updateWakeWordPrepared(false)
            return
        }
        val needed = mutableListOf<String>()
        if (!hasMicPermission) needed.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) {
            val started = WakeWordServiceController.start(context)
            viewModel.updateWakeWordPrepared(started)
        } else {
            pendingStartWakeService = true
            wakePermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    fun triggerMicAction() {
        when {
            uiState.isListening || uiState.isPreparingMic -> viewModel.stopListening()
            uiState.isSpeaking -> viewModel.stopSpeaking()
            hasMicPermission -> viewModel.startListening()
            !uiState.preferences.micConsentAccepted -> showMicConsentDialog = true
            else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val tabs = remember {
        listOf(
            BottomNavTab(
                route = JarvisRoutes.CORE,
                labelRes = R.string.nav_core,
                selectedIcon = Icons.Rounded.RadioButtonChecked,
                unselectedIcon = Icons.Outlined.RadioButtonChecked,
                testTag = "nav_tab_core"
            ),
            BottomNavTab(
                route = JarvisRoutes.HISTORY,
                labelRes = R.string.nav_history,
                selectedIcon = Icons.Rounded.History,
                unselectedIcon = Icons.Outlined.History,
                testTag = "nav_tab_history"
            ),
            BottomNavTab(
                route = JarvisRoutes.REMINDERS,
                labelRes = R.string.nav_reminders,
                selectedIcon = Icons.Rounded.Notifications,
                unselectedIcon = Icons.Outlined.Notifications,
                testTag = "nav_tab_reminders"
            )
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showBottomBar = currentDestination?.route != JarvisRoutes.SETTINGS

    HudBackground {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar(
                        containerColor = DeepNavy.copy(alpha = 0.94f),
                        contentColor = ElectricCyan
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = SlateDim,
                                    unselectedTextColor = SlateDim
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = JarvisRoutes.CORE,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(JarvisRoutes.CORE) {
                    CoreHomeScreen(
                        uiState = uiState,
                        onMicCoreClick = { triggerMicAction() },
                        onLaunchVoiceDialog = { launchGoogleVoiceDialog() },
                        onToggleMicEnabled = { viewModel.toggleMicEnabled() },
                        onStopSpeaking = { viewModel.stopSpeaking() },
                        onSpeakLatest = { text -> viewModel.speakText(text) },
                        onSendMessage = { msg -> viewModel.handleUserPrompt(msg, fromVoice = false) },
                        onOpenSettings = {
                            navController.navigate(JarvisRoutes.SETTINGS) {
                                launchSingleTop = true
                            }
                        },
                        onOpenHistory = {
                            navController.navigate(JarvisRoutes.HISTORY) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenAppsPicker = { viewModel.openAppsPicker() },
                        onRetryLast = { viewModel.retryLastPrompt() },
                        onDismissError = { viewModel.dismissError() }
                    )
                }

                composable(JarvisRoutes.HISTORY) {
                    HistoryScreen(
                        messages = uiState.messages,
                        assistantName = uiState.preferences.assistantName,
                        timeZoneId = uiState.preferences.timeZoneId,
                        onCopyText = { viewModel.copyToClipboard(it) },
                        onSpeakText = { viewModel.speakText(it) },
                        onClearHistory = { viewModel.clearHistory() }
                    )
                }

                composable(JarvisRoutes.REMINDERS) {
                    RemindersScreen(
                        reminders = uiState.reminders,
                        timeZoneId = uiState.preferences.timeZoneId,
                        onAddReminder = { title, note -> viewModel.addManualReminder(title, note) },
                        onToggleReminder = { viewModel.toggleReminder(it) },
                        onDeleteReminder = { viewModel.deleteReminder(it) },
                        onOpenAlarm = { viewModel.openAlarmForReminder(it) }
                    )
                }

                composable(JarvisRoutes.SETTINGS) {
                    SettingsScreen(
                        uiState = uiState,
                        hasMicPermission = hasMicPermission,
                        isWakeServiceRunning = isWakeRunning,
                        onBack = { navController.popBackStack() },
                        onSaveIdentity = { user, assistant -> viewModel.updateIdentity(user, assistant) },
                        onTimeZoneSelected = { tz -> viewModel.updateTimeZone(tz) },
                        onSpeechRateChange = { viewModel.updateSpeechRate(it) },
                        onSpeechPitchChange = { viewModel.updateSpeechPitch(it) },
                        onSpeechVolumeChange = { viewModel.updateSpeechVolume(it) },
                        onAutoSpeakChange = { viewModel.updateAutoSpeak(it) },
                        onHandsFreeVoiceChange = { viewModel.updateHandsFreeVoice(it) },
                        onVoiceSelected = { viewModel.updateSelectedVoice(it) },
                        onApplyMalePreset = { viewModel.applyDeepMalePreset() },
                        onConfirmActionsChange = { viewModel.updateConfirmActions(it) },
                        onWakeWordPreparedChange = { enabled -> setWakeServiceEnabled(enabled) },
                        onTestVoice = { sample -> viewModel.testVoice(sample) },
                        onStopSpeaking = { viewModel.stopSpeaking() }
                    )
                }
            }
        }
    }

    // Searchable installed apps picker (opens ANY launchable app on the device)
    if (uiState.showAppsSheet) {
        InstalledAppsSheet(
            apps = uiState.installedApps,
            onAppSelected = { app -> viewModel.launchInstalledApp(app) },
            onDismiss = { viewModel.dismissAppsPicker() }
        )
    }

    // Explicit microphone consent dialog shown before first permission request
    if (showMicConsentDialog) {
        AlertDialog(
            onDismissRequest = { showMicConsentDialog = false },
            containerColor = SurfaceNavy,
            title = {
                Text(
                    text = stringResource(R.string.mic_consent_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = ElectricCyan
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.mic_consent_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistCyan
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMicConsentDialog = false
                        viewModel.acceptMicConsent()
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("mic_consent_allow_button")
                ) {
                    Text(stringResource(R.string.mic_consent_allow))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicConsentDialog = false }) {
                    Text(stringResource(R.string.mic_consent_cancel), color = MistCyan)
                }
            }
        )
    }

    // Explicit confirmation gate for authorized external device commands
    uiState.pendingAction?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissPendingAction() },
            containerColor = SurfaceNavy,
            title = {
                Text(
                    text = pending.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = ElectricCyan
                )
            },
            text = {
                Text(
                    text = pending.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistCyan
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmPendingAction() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("confirm_device_action_button")
                ) {
                    Text(stringResource(R.string.confirm_action_allow))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissPendingAction() }) {
                    Text(stringResource(R.string.confirm_action_cancel), color = MistCyan)
                }
            }
        )
    }
}
