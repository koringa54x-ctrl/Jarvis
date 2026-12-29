package com.example.domain.automation

/**
 * Modular contracts prepared for future automations and keyword activation ("wake word").
 *
 * Android note: continuous background microphone capture requires a visible Foreground Service
 * with foregroundServiceType="microphone", explicit user opt-in, and battery/privacy controls.
 * Keeping these interfaces decoupled allows plugging in an on-device detector (e.g. Porcupine,
 * Vosk, or VoiceInteractionService) without changing the UI or ViewModel layers.
 */
enum class WakeWordEngineState {
    DISABLED,
    STANDBY_READY,
    LISTENING_FOR_KEYWORD,
    KEYWORD_DETECTED,
    UNSUPPORTED
}

interface WakeWordEngine {
    val keyword: String
    val state: WakeWordEngineState
    suspend fun startStandby(): Boolean
    suspend fun stopStandby()
}

data class AutomationRule(
    val id: String,
    val triggerPhrase: String,
    val description: String,
    val requiresUserConfirmation: Boolean = true,
    val isEnabled: Boolean = false
)

/**
 * Placeholder engine documenting the readiness state until an offline wake-word SDK is bundled.
 */
class StubWakeWordEngine(
    override val keyword: String = "Fabricio"
) : WakeWordEngine {
    override var state: WakeWordEngineState = WakeWordEngineState.DISABLED
        private set

    override suspend fun startStandby(): Boolean {
        state = WakeWordEngineState.UNSUPPORTED
        return false
    }

    override suspend fun stopStandby() {
        state = WakeWordEngineState.DISABLED
    }
}
