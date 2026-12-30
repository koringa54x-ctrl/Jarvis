package com.example.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class VoiceOption(
    val name: String,
    val label: String,
    val isLikelyMale: Boolean,
    val isNetwork: Boolean
)

class TextToSpeechManager(context: Context) {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private val activeUtterances = ConcurrentHashMap.newKeySet<String>()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _availablePtVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availablePtVoices: StateFlow<List<VoiceOption>> = _availablePtVoices.asStateFlow()

    private var currentRate = 1.0f
    private var currentPitch = 0.92f
    private var currentVolume = 1.0f
    private var preferredVoiceName = ""

    private val ptBrLocale = Locale.forLanguageTag("pt-BR")

    private val maleHints = listOf(
        "male", "mascul", "pt-br-x-pte", "pt-br-x-ptd", "pt-br-x-ptc",
        "ricardo", "daniel", "felipe", "antonio", "eduardo",
        "carlos", "marcus", "bruno", "wavenet-b", "wavenet-d", "neural2-b"
    )

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                val engine = tts ?: return@TextToSpeech
                engine.language = ptBrLocale
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        utteranceId?.let { activeUtterances.add(it) }
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { activeUtterances.remove(it) }
                        if (activeUtterances.isEmpty()) {
                            _isSpeaking.value = false
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let { activeUtterances.remove(it) }
                        if (activeUtterances.isEmpty()) {
                            _isSpeaking.value = false
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        utteranceId?.let { activeUtterances.remove(it) }
                        if (activeUtterances.isEmpty()) {
                            _isSpeaking.value = false
                        }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        if (interrupted) {
                            activeUtterances.clear()
                            _isSpeaking.value = false
                        } else {
                            utteranceId?.let { activeUtterances.remove(it) }
                            if (activeUtterances.isEmpty()) {
                                _isSpeaking.value = false
                            }
                        }
                    }
                })
                loadPtBrVoices(engine)
                applyVoiceSettings(currentRate, currentPitch, currentVolume, preferredVoiceName)
                _isReady.value = true
            } else {
                _isReady.value = false
            }
        }
    }

    private fun loadPtBrVoices(engine: TextToSpeech) {
        val voices = try {
            engine.voices.orEmpty()
                .filter { voice ->
                    val lang = voice.locale.language.lowercase()
                    lang == "pt"
                }
                .sortedWith(
                    compareByDescending<Voice> { it.locale.country.equals("BR", ignoreCase = true) }
                        .thenByDescending { isLikelyMaleVoice(it.name) }
                        .thenBy { it.isNetworkConnectionRequired }
                        .thenBy { it.name }
                )
        } catch (_: Exception) {
            emptyList()
        }

        val options = voices.mapIndexed { index, voice ->
            val likelyMale = isLikelyMaleVoice(voice.name)
            val region = if (voice.locale.country.equals("BR", ignoreCase = true)) "BR" else voice.locale.country
            val tag = if (likelyMale) "Masculina" else "Voz"
            val mode = if (voice.isNetworkConnectionRequired) "Online" else "Local"
            VoiceOption(
                name = voice.name,
                label = "$tag ${index + 1} ($region · $mode)",
                isLikelyMale = likelyMale,
                isNetwork = voice.isNetworkConnectionRequired
            )
        }
        _availablePtVoices.value = options
    }

    private fun isLikelyMaleVoice(name: String): Boolean {
        val lower = name.lowercase()
        return maleHints.any { it in lower }
    }

    fun applyVoiceSettings(
        rate: Float,
        pitch: Float,
        volume: Float,
        voiceName: String
    ) {
        currentRate = rate.coerceIn(0.6f, 1.8f)
        currentPitch = pitch.coerceIn(0.6f, 1.4f)
        currentVolume = volume.coerceIn(0.0f, 1.0f)
        preferredVoiceName = voiceName

        val engine = tts ?: return
        if (!isInitialized) return

        engine.setSpeechRate(currentRate)
        engine.setPitch(currentPitch)

        try {
            val allVoices = engine.voices.orEmpty()
            val selected = if (preferredVoiceName.isNotBlank()) {
                allVoices.firstOrNull { it.name == preferredVoiceName }
            } else {
                // Prioritize natural pt-BR male voice when available
                allVoices
                    .filter { it.locale.language.equals("pt", ignoreCase = true) }
                    .sortedWith(
                        compareByDescending<Voice> { it.locale.country.equals("BR", ignoreCase = true) }
                            .thenByDescending { isLikelyMaleVoice(it.name) }
                            .thenBy { it.isNetworkConnectionRequired }
                    )
                    .firstOrNull()
            }
            if (selected != null) {
                engine.voice = selected
            } else {
                engine.language = ptBrLocale
            }
        } catch (_: Exception) {
            engine.language = ptBrLocale
        }
    }

    fun speak(rawText: String) {
        speakChunk(rawText, flush = true)
    }

    fun speakChunk(rawText: String, flush: Boolean) {
        val engine = tts ?: return
        if (!isInitialized) return
        val cleanText = sanitizeForSpeech(rawText)
        if (cleanText.isBlank()) return

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
        }
        val utteranceId = UUID.randomUUID().toString()
        if (flush) {
            activeUtterances.clear()
        }
        activeUtterances.add(utteranceId)
        _isSpeaking.value = true
        engine.setSpeechRate(currentRate)
        engine.setPitch(currentPitch)
        val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        engine.speak(cleanText, queueMode, params, utteranceId)
    }

    fun stop() {
        try {
            activeUtterances.clear()
            tts?.stop()
        } catch (_: Exception) {
        } finally {
            _isSpeaking.value = false
        }
    }

    fun shutdown() {
        try {
            activeUtterances.clear()
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        isInitialized = false
        _isSpeaking.value = false
    }

    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("[*_`#~>]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
