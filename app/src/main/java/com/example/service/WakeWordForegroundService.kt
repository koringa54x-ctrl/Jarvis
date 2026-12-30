package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.commands.CommandOutcome
import com.example.domain.commands.CommandProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer
import java.util.Locale

private const val TAG = "WakeWordService"
private const val CHANNEL_STANDBY_ID = "jarvis_wake_standby"
private const val CHANNEL_ALERT_ID = "jarvis_wake_alert"
private const val NOTIF_STANDBY_ID = 4101
private const val NOTIF_ALERT_ID = 4102

object WakeWordServiceController {
    const val ACTION_START = "com.example.action.WAKE_START"
    const val ACTION_STOP = "com.example.action.WAKE_STOP"
    const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"
    const val EXTRA_WAKE_COMMAND = "extra_wake_command"

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isPausedForForegroundMic = MutableStateFlow(false)
    val isPausedForForegroundMic: StateFlow<Boolean> = _isPausedForForegroundMic.asStateFlow()

    internal fun setRunning(running: Boolean) {
        _isRunning.value = running
    }

    fun setForegroundMicActive(active: Boolean) {
        _isPausedForForegroundMic.value = active
    }

    fun start(context: Context): Boolean {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) return false

        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = ACTION_START
        }
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Unable to start WakeWordForegroundService", e)
            false
        }
    }

    fun stop(context: Context) {
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        runCatching { context.stopService(intent) }
        _isRunning.value = false
    }
}

class WakeWordForegroundService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var shouldListen = false
    private var cooldownActive = false

    private val commandProcessor by lazy { CommandProcessor(applicationContext) }

    private val wakePhrases = listOf(
        "ola fabricio",
        "oi fabricio",
        "ei fabricio",
        "fala fabricio",
        "ok fabricio",
        "alo fabricio",
        "e ai fabricio",
        "fabricio",
        "ola jarvis",
        "oi jarvis",
        "ei jarvis",
        "fala jarvis",
        "ok jarvis",
        "hey jarvis",
        "e ai jarvis",
        "jarvis"
    )

    private val restartRunnable = Runnable {
        if (shouldListen && !WakeWordServiceController.isPausedForForegroundMic.value && !cooldownActive) {
            startListeningCycle()
        } else if (shouldListen) {
            scheduleRestart(1_800L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == WakeWordServiceController.ACTION_STOP) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMic) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        try {
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                NOTIF_STANDBY_ID,
                buildStandbyNotification(),
                fgType
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enter foreground microphone mode", e)
            stopSelfSafely()
            return START_NOT_STICKY
        }

        shouldListen = true
        WakeWordServiceController.setRunning(true)

        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            scheduleRestart(350L)
        } else {
            Log.w(TAG, "SpeechRecognizer unavailable on this device")
        }

        return START_STICKY
    }

    private fun stopSelfSafely() {
        shouldListen = false
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        WakeWordServiceController.setRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        shouldListen = false
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        WakeWordServiceController.setRunning(false)
        super.onDestroy()
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (shouldListen) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    private fun startListeningCycle() {
        if (!shouldListen || WakeWordServiceController.isPausedForForegroundMic.value) {
            scheduleRestart(1_800L)
            return
        }

        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(createListener())
                }
            } else {
                runCatching { recognizer?.cancel() }
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Restarting wake listener after exception", e)
            destroyRecognizer()
            scheduleRestart(3_500L)
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val heard = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            checkForWakePhrase(heard)
        }

        override fun onResults(results: Bundle?) {
            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            val triggered = checkForWakePhrase(heard)
            if (!triggered) {
                scheduleRestart(1_200L)
            }
        }

        override fun onError(error: Int) {
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                stopSelfSafely()
                return
            }
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == SpeechRecognizer.ERROR_AUDIO ||
                error == SpeechRecognizer.ERROR_SERVER ||
                error == SpeechRecognizer.ERROR_CLIENT
            ) {
                destroyRecognizer()
                scheduleRestart(2_200L)
                return
            }
            val backoff = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 900L
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 4_000L
                else -> 2_500L
            }
            scheduleRestart(backoff)
        }
    }

    private fun checkForWakePhrase(rawHeard: String): Boolean {
        if (rawHeard.isBlank() || cooldownActive) return false
        val normalized = normalize(rawHeard)
        val matchedPhrase = wakePhrases.firstOrNull { normalized.contains(it) } ?: return false

        // Extract optional command spoken immediately after the wake word (e.g. "Olá Fabrício que horas são")
        val idx = normalized.indexOf(matchedPhrase)
        val trailing = rawHeard
            .substring((idx + matchedPhrase.length).coerceAtMost(rawHeard.length))
            .trim()
            .trimStart(',', '.', ':', '-', ';')
            .trim()

        val cleanedCommand = trailing
            .replace(Regex("^(abra|abre|abrir)\\s+o\\s+app\\s*$", RegexOption.IGNORE_CASE), "")
            .trim()

        cooldownActive = true
        runCatching { recognizer?.cancel() }
        wakeAssistant(cleanedCommand)

        // Cooldown prevents re-triggering immediately while the app handles the command
        mainHandler.postDelayed({
            cooldownActive = false
            scheduleRestart(2_200L)
        }, 4_500L)
        return true
    }

    private fun wakeAssistant(command: String) {
        // Attempt direct local execution for app/URL/settings commands spoken right after the wake phrase
        var directActionLaunched = false
        if (command.length >= 3) {
            val outcome = runCatching {
                commandProcessor.process(command, "Senhor")
            }.getOrNull()
            if (outcome is CommandOutcome.InstantReply && outcome.pendingAction != null) {
                directActionLaunched = commandProcessor.executeAction(outcome.pendingAction).isSuccess
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(WakeWordServiceController.EXTRA_WAKE_TRIGGERED, true)
            if (command.length >= 3 && !directActionLaunched) {
                putExtra(WakeWordServiceController.EXTRA_WAKE_COMMAND, command)
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIF_ALERT_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // High-priority wake notification guarantees wake works even when Android blocks background activity launch.
        val alertText = when {
            directActionLaunched -> "Executando: \"$command\""
            command.length >= 3 -> "Comando detectado: \"$command\" — toque para abrir"
            else -> "Estou ouvindo! Toque para falar com F.A.B.R.I.C.I.O."
        }
        val wakeNotification = NotificationCompat.Builder(this, CHANNEL_ALERT_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("F.A.B.R.I.C.I.O. ativado")
            .setContentText(alertText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ALERT_ID, wakeNotification)

        // Also attempt instant foreground bring-up when permitted by Android.
        if (!directActionLaunched) {
            runCatching { startActivity(launchIntent) }
        }
    }

    private fun buildStandbyNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = WakeWordServiceController.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_STANDBY_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("F.A.B.R.I.C.I.O. em espera")
            .setContentText("Diga \"Olá Fabrício\" para acordar o assistente")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Parar escuta", stopPending)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val standby = NotificationChannel(
                CHANNEL_STANDBY_ID,
                "Escuta em espera (Olá Fabrício)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantém o modo sentinela ativo com notificação visível."
            }
            val alert = NotificationChannel(
                CHANNEL_ALERT_ID,
                "Ativação por voz",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Avisa instantaneamente quando a palavra-chave for ouvida."
            }
            nm.createNotificationChannel(standby)
            nm.createNotificationChannel(alert)
        }
    }

    private fun normalize(text: String): String {
        return Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
            .trim()
    }

    private companion object {
        val DIACRITICS_REGEX = Regex("\\p{M}+")
    }
}
