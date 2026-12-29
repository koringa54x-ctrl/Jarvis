package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "SpeechRecognizerMgr"
private const val READY_WATCHDOG_MS = 7_000L

data class SpeechRecognitionState(
    val isAvailable: Boolean = true,
    val isPreparing: Boolean = false,
    val isListening: Boolean = false,
    val partialText: String = "",
    val rmsLevel: Float = 0f,
    val errorMessage: String? = null
)

class SpeechRecognizerManager(
    private val context: Context,
    private val onFinalResult: (String) -> Unit,
    private val onError: (message: String, isSoftVoiceNotice: Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var lastPartialText: String = ""
    private var hasDeliveredResult = false
    private var watchdogRunnable: Runnable? = null

    private val _state = MutableStateFlow(
        SpeechRecognitionState(isAvailable = SpeechRecognizer.isRecognitionAvailable(context))
    )
    val state: StateFlow<SpeechRecognitionState> = _state.asStateFlow()

    init {
        // Pre-warm the recognizer on the main thread so the first tap responds faster
        mainHandler.post {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                runCatching { createFreshRecognizer() }
            }
        }
    }

    private fun createFreshRecognizer(): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = _state.value.copy(
                isAvailable = false,
                isPreparing = false,
                isListening = false,
                errorMessage = "O reconhecimento de voz não está disponível neste dispositivo."
            )
            return null
        }
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(createListener())
        }
        return speechRecognizer
    }

    private fun cancelWatchdog() {
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
    }

    private fun scheduleReadyWatchdog() {
        cancelWatchdog()
        val task = Runnable {
            if (_state.value.isPreparing && !_state.value.isListening) {
                Log.w(TAG, "SpeechRecognizer did not become ready within ${READY_WATCHDOG_MS}ms")
                runCatching { speechRecognizer?.cancel() }
                _state.value = _state.value.copy(
                    isPreparing = false,
                    isListening = false,
                    rmsLevel = 0f,
                    errorMessage = "O microfone demorou para responder. Verifique se há internet e um app de voz do Google ativo, ou digite sua mensagem."
                )
                onError("O microfone demorou para responder. Verifique o serviço de voz do Google ou digite sua mensagem abaixo.", true)
            }
        }
        watchdogRunnable = task
        mainHandler.postDelayed(task, READY_WATCHDOG_MS)
    }

    fun startListening() {
        mainHandler.post {
            hasDeliveredResult = false
            lastPartialText = ""

            val recognizer = speechRecognizer ?: createFreshRecognizer()
            if (recognizer == null) {
                onError("O reconhecimento de voz não está disponível neste dispositivo. Verifique se o app do Google está instalado e atualizado.", false)
                return@post
            }

            // Reset any lingering previous session cleanly before starting a new one
            runCatching { recognizer.cancel() }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_100L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_400L)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }

            try {
                _state.value = _state.value.copy(
                    isAvailable = true,
                    isPreparing = true,
                    isListening = false,
                    partialText = "",
                    rmsLevel = 0.08f,
                    errorMessage = null
                )
                scheduleReadyWatchdog()
                recognizer.startListening(intent)
            } catch (e: Exception) {
                cancelWatchdog()
                Log.e(TAG, "Failed to start SpeechRecognizer", e)
                // Retry once with a fresh instance
                val fresh = createFreshRecognizer()
                if (fresh != null) {
                    try {
                        scheduleReadyWatchdog()
                        fresh.startListening(intent)
                        return@post
                    } catch (_: Exception) {
                        cancelWatchdog()
                    }
                }
                _state.value = _state.value.copy(
                    isPreparing = false,
                    isListening = false,
                    rmsLevel = 0f,
                    errorMessage = "Não foi possível iniciar o microfone."
                )
                onError("Não foi possível iniciar o reconhecimento de voz: ${e.localizedMessage ?: "tente novamente."}", false)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            cancelWatchdog()
            val fallbackPartial = lastPartialText.trim()
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            _state.value = _state.value.copy(
                isPreparing = false,
                isListening = false,
                rmsLevel = 0f
            )
            // If Android doesn't send final results shortly after manual stop, use captured partial text.
            if (fallbackPartial.isNotEmpty() && !hasDeliveredResult) {
                mainHandler.postDelayed({
                    if (!hasDeliveredResult && fallbackPartial.isNotEmpty()) {
                        hasDeliveredResult = true
                        _state.value = _state.value.copy(partialText = "")
                        onFinalResult(fallbackPartial)
                    }
                }, 700L)
            }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            cancelWatchdog()
            lastPartialText = ""
            hasDeliveredResult = true
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            } finally {
                _state.value = _state.value.copy(
                    isPreparing = false,
                    isListening = false,
                    partialText = "",
                    rmsLevel = 0f
                )
            }
        }
    }

    fun destroy() {
        mainHandler.post {
            cancelWatchdog()
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }

    private fun deliverResult(text: String) {
        if (hasDeliveredResult) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        hasDeliveredResult = true
        lastPartialText = ""
        _state.value = _state.value.copy(
            isPreparing = false,
            isListening = false,
            rmsLevel = 0f,
            partialText = ""
        )
        onFinalResult(clean)
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            cancelWatchdog()
            _state.value = _state.value.copy(
                isPreparing = false,
                isListening = true,
                partialText = "",
                errorMessage = null
            )
        }

        override fun onBeginningOfSpeech() {
            cancelWatchdog()
            _state.value = _state.value.copy(
                isPreparing = false,
                isListening = true
            )
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1.0f)
            _state.value = _state.value.copy(rmsLevel = normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            cancelWatchdog()
            _state.value = _state.value.copy(
                isPreparing = false,
                isListening = false,
                rmsLevel = 0f
            )
        }

        override fun onError(error: Int) {
            cancelWatchdog()
            Log.w(TAG, "SpeechRecognizer error code=$error")

            // If we already captured partial speech before a no-match/timeout, deliver it instead of dropping it!
            if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                lastPartialText.isNotBlank() && !hasDeliveredResult
            ) {
                deliverResult(lastPartialText)
                return
            }

            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                mainHandler.post { createFreshRecognizer() }
            }

            val isSoftNotice = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

            val friendlyMessage = when (error) {
                SpeechRecognizer.ERROR_AUDIO ->
                    "Erro na captura de áudio. Verifique se outro aplicativo está usando o microfone."
                SpeechRecognizer.ERROR_CLIENT ->
                    "Reconhecimento de voz cancelado."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    "Permissão de microfone necessária para ouvir seu comando."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "Sem conexão de rede para o reconhecimento de voz. Você pode digitar sua mensagem."
                SpeechRecognizer.ERROR_NO_MATCH ->
                    "Nenhuma fala foi captada. No emulador do navegador o microfone do celular não é transmitido — digite abaixo ou instale o APK no celular para falar."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    "O serviço de voz estava ocupado e foi reiniciado. Toque no núcleo para tentar novamente."
                SpeechRecognizer.ERROR_SERVER ->
                    "Falha temporária no servidor de reconhecimento de voz."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "Nenhuma fala foi detectada. No emulador do navegador o áudio do microfone pode não estar ativo — use o campo de texto abaixo."
                else ->
                    "Não foi possível concluir o reconhecimento de voz (código $error)."
            }
            _state.value = _state.value.copy(
                isPreparing = false,
                isListening = false,
                rmsLevel = 0f,
                partialText = "",
                errorMessage = if (error == SpeechRecognizer.ERROR_CLIENT) null else friendlyMessage
            )
            if (error != SpeechRecognizer.ERROR_CLIENT) {
                onError(friendlyMessage, isSoftNotice)
            }
        }

        override fun onResults(results: Bundle?) {
            cancelWatchdog()
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastPartialText.trim() }
            if (best.isNotEmpty()) {
                deliverResult(best)
            } else {
                _state.value = _state.value.copy(
                    isPreparing = false,
                    isListening = false,
                    rmsLevel = 0f,
                    partialText = ""
                )
                onError("Nenhuma fala foi captada. Digite sua mensagem abaixo ou tente novamente no celular.", true)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                lastPartialText = text
                _state.value = _state.value.copy(
                    isPreparing = false,
                    isListening = true,
                    partialText = text
                )
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
