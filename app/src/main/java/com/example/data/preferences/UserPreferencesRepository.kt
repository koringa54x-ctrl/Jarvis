package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.jarvisDataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_preferences")

data class JarvisPreferences(
    val userName: String = "Senhor",
    val assistantName: String = "F.A.B.R.I.C.I.O.",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 0.92f,
    val speechVolume: Float = 1.0f,
    val autoSpeakEnabled: Boolean = true,
    val handsFreeVoiceEnabled: Boolean = true,
    val selectedVoiceName: String = "",
    val confirmActionsEnabled: Boolean = false,
    val micConsentAccepted: Boolean = false,
    val wakeWordPrepared: Boolean = false,
    val timeZoneId: String = "America/Sao_Paulo"
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val USER_NAME = stringPreferencesKey("user_name")
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val SPEECH_VOLUME = floatPreferencesKey("speech_volume")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_enabled")
        val HANDS_FREE_VOICE = booleanPreferencesKey("hands_free_voice_enabled")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice_name")
        val CONFIRM_ACTIONS = booleanPreferencesKey("confirm_actions_enabled")
        val MIC_CONSENT = booleanPreferencesKey("mic_consent_accepted")
        val WAKE_WORD_PREPARED = booleanPreferencesKey("wake_word_prepared")
        val TIME_ZONE_ID = stringPreferencesKey("time_zone_id")
    }

    val preferencesFlow: Flow<JarvisPreferences> = context.jarvisDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            JarvisPreferences(
                userName = prefs[Keys.USER_NAME]?.takeIf { it.isNotBlank() } ?: "Senhor",
                assistantName = prefs[Keys.ASSISTANT_NAME]?.takeIf { it.isNotBlank() } ?: "F.A.B.R.I.C.I.O.",
                speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.8f),
                speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 0.92f).coerceIn(0.6f, 1.4f),
                speechVolume = (prefs[Keys.SPEECH_VOLUME] ?: 1.0f).coerceIn(0.0f, 1.0f),
                autoSpeakEnabled = prefs[Keys.AUTO_SPEAK] ?: true,
                handsFreeVoiceEnabled = prefs[Keys.HANDS_FREE_VOICE] ?: true,
                selectedVoiceName = prefs[Keys.SELECTED_VOICE] ?: "",
                confirmActionsEnabled = prefs[Keys.CONFIRM_ACTIONS] ?: false,
                micConsentAccepted = prefs[Keys.MIC_CONSENT] ?: false,
                wakeWordPrepared = prefs[Keys.WAKE_WORD_PREPARED] ?: false,
                timeZoneId = prefs[Keys.TIME_ZONE_ID]?.takeIf { it.isNotBlank() } ?: "America/Sao_Paulo"
            )
        }

    suspend fun updateIdentity(userName: String, assistantName: String) {
        context.jarvisDataStore.edit { prefs ->
            val safeUser = userName.trim().take(40).ifEmpty { "Senhor" }
            val safeAssistant = assistantName.trim().take(32).ifEmpty { "F.A.B.R.I.C.I.O." }
            prefs[Keys.USER_NAME] = safeUser
            prefs[Keys.ASSISTANT_NAME] = safeAssistant
        }
    }

    suspend fun updateSpeechRate(rate: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun updateSpeechPitch(pitch: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.6f, 1.4f) }
    }

    suspend fun updateSpeechVolume(volume: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_VOLUME] = volume.coerceIn(0.0f, 1.0f) }
    }

    suspend fun updateAutoSpeak(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun updateHandsFreeVoice(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.HANDS_FREE_VOICE] = enabled }
    }

    suspend fun updateSelectedVoice(voiceName: String) {
        context.jarvisDataStore.edit { it[Keys.SELECTED_VOICE] = voiceName }
    }

    suspend fun updateConfirmActions(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.CONFIRM_ACTIONS] = enabled }
    }

    suspend fun acceptMicConsent() {
        context.jarvisDataStore.edit { it[Keys.MIC_CONSENT] = true }
    }

    suspend fun updateWakeWordPrepared(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.WAKE_WORD_PREPARED] = enabled }
    }

    suspend fun updateTimeZone(timeZoneId: String) {
        context.jarvisDataStore.edit { it[Keys.TIME_ZONE_ID] = timeZoneId.ifBlank { "America/Sao_Paulo" } }
    }
}
