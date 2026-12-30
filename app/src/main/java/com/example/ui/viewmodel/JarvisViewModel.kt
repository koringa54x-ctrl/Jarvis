package com.example.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamResult
import com.example.data.ai.GeminiAssistantService
import com.example.data.ai.GeminiConnectionState
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisRepository
import com.example.data.local.ReminderEntity
import com.example.data.preferences.JarvisPreferences
import com.example.data.preferences.UserPreferencesRepository
import com.example.domain.automation.StubWakeWordEngine
import com.example.domain.automation.WakeWordEngine
import com.example.domain.commands.CommandOutcome
import com.example.domain.commands.CommandProcessor
import com.example.domain.commands.InstalledAppInfo
import com.example.domain.commands.PendingDeviceAction
import com.example.util.NetworkMonitor
import com.example.voice.SpeechRecognizerManager
import com.example.voice.TextToSpeechManager
import com.example.voice.VoiceOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "JarvisViewModel"

enum class AssistantStatus {
    ONLINE,
    LISTENING,
    THINKING,
    SPEAKING,
    OFFLINE,
    ERROR,
    MIC_MUTED
}

data class JarvisUiState(
    val assistantStatus: AssistantStatus = AssistantStatus.ONLINE,
    val geminiState: GeminiConnectionState = GeminiConnectionState.ONLINE,
    val isNetworkOnline: Boolean = true,
    val micEnabled: Boolean = true,
    val isPreparingMic: Boolean = false,
    val isListening: Boolean = false,
    val isThinking: Boolean = false,
    val isSpeaking: Boolean = false,
    val rmsLevel: Float = 0f,
    val partialTranscript: String = "",
    val streamingReply: String = "",
    val latestReply: String = "",
    val latestReplyBadge: String? = null,
    val errorMessage: String? = null,
    val isSoftVoiceNotice: Boolean = false,
    val pendingAction: PendingDeviceAction? = null,
    val lastUserPrompt: String? = null,
    val preferences: JarvisPreferences = JarvisPreferences(),
    val messages: List<ChatMessageEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val availableVoices: List<VoiceOption> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val showAppsSheet: Boolean = false,
    val ttsReady: Boolean = false,
    val speechAvailable: Boolean = true
)

private data class TransientState(
    val isThinking: Boolean = false,
    val micEnabled: Boolean = true,
    val streamingReply: String = "",
    val latestReply: String = "",
    val latestReplyBadge: String? = null,
    val errorMessage: String? = null,
    val isSoftVoiceNotice: Boolean = false,
    val pendingAction: PendingDeviceAction? = null,
    val lastUserPrompt: String? = null,
    val aiErrorState: Boolean = false,
    val showAppsSheet: Boolean = false
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val db = JarvisDatabase.getInstance(application)
    private val repository = JarvisRepository(db.chatMessageDao(), db.reminderDao())
    private val prefsRepo = UserPreferencesRepository(application)
    private val aiService = GeminiAssistantService()
    private val commandProcessor = CommandProcessor(application)
    private val networkMonitor = NetworkMonitor(application)
    private val ttsManager = TextToSpeechManager(application)

    // Modular contract prepared for future offline wake-word activation
    val wakeWordEngine: WakeWordEngine = StubWakeWordEngine()

    private val speechManager = SpeechRecognizerManager(
        context = application,
        onFinalResult = { spokenText ->
            consecutiveSilentTurns = 0
            handleUserPrompt(spokenText, fromVoice = true)
        },
        onError = { errorText, isSoft ->
            if (isSoft) {
                consecutiveSilentTurns++
            }
            pendingAutoListenAfterSpeech = false
            _transient.value = _transient.value.copy(
                errorMessage = errorText,
                isSoftVoiceNotice = isSoft
            )
        }
    )

    private val _transient = MutableStateFlow(TransientState())
    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private var activeAiJob: Job? = null
    private var pendingAutoListenAfterSpeech = false
    private var wasSpeaking = false
    private var consecutiveSilentTurns = 0

    private val voiceAndNetworkFlow = combine(
        speechManager.state,
        ttsManager.isSpeaking,
        ttsManager.availablePtVoices,
        ttsManager.isReady,
        networkMonitor.isOnline
    ) { speech, speaking, voices, ttsReady, online ->
        VoiceNetworkSnapshot(speech, speaking, voices, ttsReady, online)
    }

    val uiState: StateFlow<JarvisUiState> = combine(
        _transient,
        prefsRepo.preferencesFlow,
        repository.messages,
        repository.reminders,
        voiceAndNetworkFlow,
        _installedApps
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val tr = values[0] as TransientState
        val prefs = values[1] as JarvisPreferences
        @Suppress("UNCHECKED_CAST")
        val msgs = values[2] as List<ChatMessageEntity>
        @Suppress("UNCHECKED_CAST")
        val rems = values[3] as List<ReminderEntity>
        val vn = values[4] as VoiceNetworkSnapshot
        @Suppress("UNCHECKED_CAST")
        val apps = values[5] as List<InstalledAppInfo>

        val latestModelMsg = msgs.lastOrNull { it.role == "model" }
        val resolvedLatestReply = tr.latestReply.ifBlank { latestModelMsg?.text.orEmpty() }
        val resolvedBadge = if (tr.latestReply.isNotBlank()) tr.latestReplyBadge else latestModelMsg?.commandBadge

        val geminiState = when {
            !vn.isNetworkOnline -> GeminiConnectionState.OFFLINE
            tr.isThinking -> GeminiConnectionState.CONNECTING
            tr.aiErrorState -> GeminiConnectionState.ERROR
            else -> GeminiConnectionState.ONLINE
        }

        val status = when {
            vn.speech.isListening -> AssistantStatus.LISTENING
            tr.isThinking -> AssistantStatus.THINKING
            vn.isSpeaking -> AssistantStatus.SPEAKING
            !tr.micEnabled -> AssistantStatus.MIC_MUTED
            tr.errorMessage != null && !tr.isSoftVoiceNotice -> AssistantStatus.ERROR
            !vn.isNetworkOnline -> AssistantStatus.OFFLINE
            else -> AssistantStatus.ONLINE
        }

        JarvisUiState(
            assistantStatus = status,
            geminiState = geminiState,
            isNetworkOnline = vn.isNetworkOnline,
            micEnabled = tr.micEnabled,
            isPreparingMic = vn.speech.isPreparing,
            isListening = vn.speech.isListening,
            isThinking = tr.isThinking,
            isSpeaking = vn.isSpeaking,
            rmsLevel = vn.speech.rmsLevel,
            partialTranscript = vn.speech.partialText,
            streamingReply = tr.streamingReply,
            latestReply = resolvedLatestReply,
            latestReplyBadge = resolvedBadge,
            errorMessage = tr.errorMessage,
            isSoftVoiceNotice = tr.isSoftVoiceNotice,
            pendingAction = tr.pendingAction,
            lastUserPrompt = tr.lastUserPrompt,
            preferences = prefs,
            messages = msgs,
            reminders = rems,
            availableVoices = vn.voices,
            installedApps = apps,
            showAppsSheet = tr.showAppsSheet,
            ttsReady = vn.ttsReady,
            speechAvailable = vn.speech.isAvailable
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JarvisUiState()
    )

    init {
        viewModelScope.launch {
            prefsRepo.preferencesFlow.collect { prefs ->
                ttsManager.applyVoiceSettings(
                    rate = prefs.speechRate,
                    pitch = prefs.speechPitch,
                    volume = prefs.speechVolume,
                    voiceName = prefs.selectedVoiceName
                )
            }
        }
        viewModelScope.launch {
            // Observe TTS completion to reopen mic automatically during hands-free voice turns
            ttsManager.isSpeaking.collect { speaking ->
                if (wasSpeaking && !speaking && pendingAutoListenAfterSpeech) {
                    pendingAutoListenAfterSpeech = false
                    if (!_transient.value.isThinking &&
                        _transient.value.micEnabled &&
                        consecutiveSilentTurns < 2
                    ) {
                        delay(450L)
                        if (!ttsManager.isSpeaking.value &&
                            !_transient.value.isThinking &&
                            _transient.value.micEnabled
                        ) {
                            speechManager.startListening()
                        }
                    }
                }
                wasSpeaking = speaking
            }
        }
        refreshInstalledApps()
    }

    fun startListening() {
        pendingAutoListenAfterSpeech = false
        ttsManager.stop()
        _transient.value = _transient.value.copy(
            micEnabled = true,
            errorMessage = null,
            isSoftVoiceNotice = false
        )
        speechManager.startListening()
    }

    fun startHandsFreeGreetingAndListen(greeting: String) {
        consecutiveSilentTurns = 0
        _transient.value = _transient.value.copy(
            micEnabled = true,
            errorMessage = null,
            isSoftVoiceNotice = false
        )
        if (uiState.value.ttsReady) {
            pendingAutoListenAfterSpeech = true
            ttsManager.speak(greeting)
        } else {
            speechManager.startListening()
        }
    }

    fun stopListening() {
        pendingAutoListenAfterSpeech = false
        speechManager.stopListening()
    }

    fun toggleMicEnabled() {
        val nextEnabled = !_transient.value.micEnabled
        if (!nextEnabled) {
            pendingAutoListenAfterSpeech = false
            speechManager.cancelListening()
        }
        _transient.value = _transient.value.copy(
            micEnabled = nextEnabled,
            errorMessage = null,
            isSoftVoiceNotice = false
        )
    }

    fun stopSpeaking() {
        pendingAutoListenAfterSpeech = false
        ttsManager.stop()
    }

    fun speakText(text: String) {
        ttsManager.speak(text)
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                commandProcessor.listInstalledApps()
            }
            _installedApps.value = apps
        }
    }

    fun openAppsPicker() {
        refreshInstalledApps()
        _transient.value = _transient.value.copy(showAppsSheet = true)
    }

    fun dismissAppsPicker() {
        _transient.value = _transient.value.copy(showAppsSheet = false)
    }

    fun launchInstalledApp(app: InstalledAppInfo) {
        _transient.value = _transient.value.copy(showAppsSheet = false)
        val result = commandProcessor.launchAppByPackage(app.packageName)
        result.onSuccess {
            val msg = "Abrindo ${app.label}."
            _transient.value = _transient.value.copy(
                latestReply = msg,
                latestReplyBadge = "Aplicativo",
                errorMessage = null
            )
            if (uiState.value.preferences.autoSpeakEnabled) {
                ttsManager.speak(msg)
            }
        }.onFailure { err ->
            _transient.value = _transient.value.copy(
                errorMessage = "Não foi possível abrir ${app.label}: ${err.localizedMessage ?: "tente novamente."}"
            )
        }
    }

    fun dismissError() {
        _transient.value = _transient.value.copy(
            errorMessage = null,
            isSoftVoiceNotice = false,
            aiErrorState = false
        )
    }

    fun retryLastPrompt() {
        val last = _transient.value.lastUserPrompt ?: return
        handleUserPrompt(last, fromVoice = false)
    }

    fun handleUserPrompt(rawText: String, fromVoice: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        ttsManager.stop()
        if (!fromVoice) {
            speechManager.cancelListening()
        }
        activeAiJob?.cancel()

        _transient.value = _transient.value.copy(
            errorMessage = null,
            isSoftVoiceNotice = false,
            aiErrorState = false,
            lastUserPrompt = text
        )

        val currentPrefs = uiState.value.preferences

        activeAiJob = viewModelScope.launch {
            try {
                repository.addMessage(role = "user", text = text)

                when (val outcome = commandProcessor.process(text, currentPrefs.userName, currentPrefs.timeZoneId)) {
                    is CommandOutcome.InstantReply -> {
                        repository.addMessage(
                            role = "model",
                            text = outcome.text,
                            commandBadge = outcome.badge
                        )
                        _transient.value = _transient.value.copy(
                            isThinking = false,
                            streamingReply = "",
                            latestReply = outcome.text,
                            latestReplyBadge = outcome.badge
                        )
                        if (currentPrefs.autoSpeakEnabled) {
                            ttsManager.speak(outcome.text)
                        }
                        if (outcome.pendingAction != null) {
                            if (currentPrefs.confirmActionsEnabled) {
                                _transient.value = _transient.value.copy(pendingAction = outcome.pendingAction)
                            } else {
                                executePendingActionInternal(outcome.pendingAction)
                            }
                        }
                    }

                    is CommandOutcome.CreateReminder -> {
                        repository.addReminder(
                            title = outcome.title,
                            triggerAtMillis = outcome.triggerAtMillis
                        )
                        repository.addMessage(
                            role = "model",
                            text = outcome.replyText,
                            commandBadge = "Lembrete"
                        )
                        _transient.value = _transient.value.copy(
                            isThinking = false,
                            streamingReply = "",
                            latestReply = outcome.replyText,
                            latestReplyBadge = "Lembrete"
                        )
                        if (currentPrefs.autoSpeakEnabled) {
                            ttsManager.speak(outcome.replyText)
                        }
                    }

                    is CommandOutcome.OpenAppsPicker -> {
                        val reply = "Abrindo a lista com todos os aplicativos do seu celular."
                        repository.addMessage(
                            role = "model",
                            text = reply,
                            commandBadge = "Apps"
                        )
                        _transient.value = _transient.value.copy(
                            isThinking = false,
                            streamingReply = "",
                            latestReply = reply,
                            latestReplyBadge = "Apps"
                        )
                        openAppsPicker()
                        if (currentPrefs.autoSpeakEnabled) {
                            ttsManager.speak(reply)
                        }
                    }

                    CommandOutcome.DelegateToGemini -> {
                        if (!uiState.value.isNetworkOnline) {
                            val offlineMsg = "Estou sem conexão com a internet para consultar o Gemini agora. Comandos locais como horário, data, lembretes e abertura de apps continuam disponíveis."
                            _transient.value = _transient.value.copy(
                                isThinking = false,
                                streamingReply = "",
                                latestReply = offlineMsg,
                                latestReplyBadge = "Offline",
                                errorMessage = offlineMsg,
                                aiErrorState = true
                            )
                            if (currentPrefs.autoSpeakEnabled) {
                                ttsManager.speak(offlineMsg)
                            }
                            return@launch
                        }

                        _transient.value = _transient.value.copy(
                            isThinking = true,
                            streamingReply = "",
                            latestReplyBadge = "Gemini"
                        )

                        val recentHistory = repository.getRecentMessages(limit = 10)
                            .dropLast(1) // exclude the prompt just inserted

                        var spokenCursor = 0
                        var lastPartialLength = 0
                        var firstSpokenChunk = true
                        val sentenceEndRegex = Regex("[.!?\\n]+(?:\\s|$)")

                        val result = aiService.streamReply(
                            userPrompt = text,
                            recentHistory = recentHistory,
                            assistantName = currentPrefs.assistantName,
                            userName = currentPrefs.userName,
                            timeZoneId = currentPrefs.timeZoneId,
                            onPartialText = { partial ->
                                if (partial.length < lastPartialLength) {
                                    // Fallback model restarted stream from scratch
                                    spokenCursor = 0
                                    firstSpokenChunk = true
                                }
                                lastPartialLength = partial.length
                                _transient.value = _transient.value.copy(
                                    isThinking = true,
                                    streamingReply = partial
                                )
                                if (currentPrefs.autoSpeakEnabled && partial.length > spokenCursor) {
                                    val unspoken = partial.substring(spokenCursor)
                                    val match = sentenceEndRegex.findAll(unspoken).lastOrNull()
                                    if (match != null) {
                                        val endIdx = match.range.last + 1
                                        val chunkToSpeak = unspoken.substring(0, endIdx).trim()
                                        if (chunkToSpeak.length >= 6) {
                                            ttsManager.speakChunk(chunkToSpeak, flush = firstSpokenChunk)
                                            firstSpokenChunk = false
                                            spokenCursor += endIdx
                                        }
                                    }
                                }
                            }
                        )

                        when (result) {
                            is AiStreamResult.Success -> {
                                repository.addMessage(
                                    role = "model",
                                    text = result.fullText,
                                    commandBadge = if (result.usedFallback) "Gemini Pro" else "Gemini"
                                )
                                _transient.value = _transient.value.copy(
                                    isThinking = false,
                                    streamingReply = "",
                                    latestReply = result.fullText,
                                    latestReplyBadge = if (result.usedFallback) "Gemini Pro" else "Gemini",
                                    aiErrorState = false,
                                    errorMessage = null
                                )
                                if (currentPrefs.autoSpeakEnabled) {
                                    pendingAutoListenAfterSpeech = fromVoice && currentPrefs.handsFreeVoiceEnabled
                                    val remaining = if (spokenCursor < result.fullText.length) {
                                        result.fullText.substring(spokenCursor).trim()
                                    } else {
                                        ""
                                    }
                                    if (remaining.isNotEmpty()) {
                                        ttsManager.speakChunk(remaining, flush = firstSpokenChunk)
                                    } else if (firstSpokenChunk) {
                                        ttsManager.speak(result.fullText)
                                    }
                                }
                            }

                            is AiStreamResult.Error -> {
                                if (!firstSpokenChunk) {
                                    ttsManager.stop()
                                }
                                _transient.value = _transient.value.copy(
                                    isThinking = false,
                                    streamingReply = "",
                                    errorMessage = result.userMessage,
                                    aiErrorState = result.isNetworkOrConfig
                                )
                                if (fromVoice && currentPrefs.autoSpeakEnabled) {
                                    ttsManager.speak(result.userMessage)
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error handling user prompt", e)
                val detail = e.localizedMessage?.take(160).orEmpty()
                _transient.value = _transient.value.copy(
                    isThinking = false,
                    streamingReply = "",
                    errorMessage = if (detail.isNotBlank()) {
                        "Erro interno (${e.javaClass.simpleName}): $detail"
                    } else {
                        "Erro interno (${e.javaClass.simpleName}). Tente novamente."
                    }
                )
            }
        }
    }

    fun confirmPendingAction() {
        val action = _transient.value.pendingAction ?: return
        _transient.value = _transient.value.copy(pendingAction = null)
        executePendingActionInternal(action)
    }

    fun dismissPendingAction() {
        _transient.value = _transient.value.copy(pendingAction = null)
    }

    private fun executePendingActionInternal(action: PendingDeviceAction) {
        val result = commandProcessor.executeAction(action)
        result.onFailure { err ->
            _transient.value = _transient.value.copy(
                errorMessage = "Não foi possível abrir o recurso solicitado: ${err.localizedMessage ?: "aplicativo não encontrado."}"
            )
        }
    }

    fun acceptMicConsent() {
        viewModelScope.launch { prefsRepo.acceptMicConsent() }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _transient.value = _transient.value.copy(
                latestReply = "",
                latestReplyBadge = null,
                streamingReply = ""
            )
        }
    }

    fun copyToClipboard(text: String) {
        val clipboard = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("JARVIS AI", text))
    }

    fun addManualReminder(title: String, note: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.addReminder(title = title, note = note)
        }
    }

    fun toggleReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            repository.toggleReminder(reminder)
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch {
            repository.deleteReminder(id)
        }
    }

    fun openAlarmForReminder(reminder: ReminderEntity) {
        val opened = commandProcessor.openSystemAlarm(reminder.title, reminder.triggerAtMillis)
        if (!opened) {
            _transient.value = _transient.value.copy(
                errorMessage = "Nenhum aplicativo de alarme compatível foi encontrado neste dispositivo."
            )
        }
    }

    fun updateIdentity(userName: String, assistantName: String) {
        viewModelScope.launch { prefsRepo.updateIdentity(userName, assistantName) }
    }

    fun updateSpeechRate(rate: Float) {
        val prefs = uiState.value.preferences
        ttsManager.applyVoiceSettings(rate, prefs.speechPitch, prefs.speechVolume, prefs.selectedVoiceName)
        viewModelScope.launch { prefsRepo.updateSpeechRate(rate) }
    }

    fun updateSpeechPitch(pitch: Float) {
        val prefs = uiState.value.preferences
        ttsManager.applyVoiceSettings(prefs.speechRate, pitch, prefs.speechVolume, prefs.selectedVoiceName)
        viewModelScope.launch { prefsRepo.updateSpeechPitch(pitch) }
    }

    fun updateSpeechVolume(volume: Float) {
        val prefs = uiState.value.preferences
        ttsManager.applyVoiceSettings(prefs.speechRate, prefs.speechPitch, volume, prefs.selectedVoiceName)
        viewModelScope.launch { prefsRepo.updateSpeechVolume(volume) }
    }

    fun updateAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateAutoSpeak(enabled) }
    }

    fun updateHandsFreeVoice(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateHandsFreeVoice(enabled) }
    }

    fun updateSelectedVoice(voiceName: String) {
        val prefs = uiState.value.preferences
        ttsManager.applyVoiceSettings(prefs.speechRate, prefs.speechPitch, prefs.speechVolume, voiceName)
        viewModelScope.launch { prefsRepo.updateSelectedVoice(voiceName) }
    }

    fun applyDeepMalePreset() {
        val bestMale = uiState.value.availableVoices.firstOrNull { it.isLikelyMale }?.name.orEmpty()
        val prefs = uiState.value.preferences
        ttsManager.applyVoiceSettings(0.98f, 0.76f, prefs.speechVolume, bestMale)
        viewModelScope.launch {
            prefsRepo.updateSpeechRate(0.98f)
            prefsRepo.updateSpeechPitch(0.76f)
            prefsRepo.updateSelectedVoice(bestMale)
        }
    }

    fun updateConfirmActions(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateConfirmActions(enabled) }
    }

    fun updateWakeWordPrepared(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateWakeWordPrepared(enabled) }
    }

    fun updateTimeZone(timeZoneId: String) {
        viewModelScope.launch { prefsRepo.updateTimeZone(timeZoneId) }
    }

    fun testVoice(sampleText: String) {
        ttsManager.stop()
        ttsManager.speak(sampleText)
    }

    override fun onCleared() {
        super.onCleared()
        activeAiJob?.cancel()
        speechManager.destroy()
        ttsManager.shutdown()
    }
}

private data class VoiceNetworkSnapshot(
    val speech: com.example.voice.SpeechRecognitionState,
    val isSpeaking: Boolean,
    val voices: List<VoiceOption>,
    val ttsReady: Boolean,
    val isNetworkOnline: Boolean
)
