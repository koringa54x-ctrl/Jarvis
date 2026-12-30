package com.example.data.ai

import android.util.Log
import com.example.data.local.ChatMessageEntity
import com.example.util.TimeZoneHelper
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiAssistantService"
private const val PRIMARY_TIMEOUT_MS = 15_000L
private const val FALLBACK_TIMEOUT_MS = 25_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class GeminiConnectionState {
    ONLINE,
    CONNECTING,
    OFFLINE,
    ERROR
}

sealed interface AiStreamResult {
    data class Success(val fullText: String, val usedFallback: Boolean) : AiStreamResult
    data class Error(val userMessage: String, val isNetworkOrConfig: Boolean) : AiStreamResult
}

class GeminiAssistantService {

    private var cachedKey: String? = null
    private var cachedPrimary: GenerativeModel? = null
    private var cachedFallback: GenerativeModel? = null

    private fun buildSystemInstruction(assistantName: String, userName: String, timeZoneId: String): Content {
        val nowFormatted = TimeZoneHelper.format(
            "EEEE, d 'de' MMMM 'de' yyyy, HH:mm",
            System.currentTimeMillis(),
            timeZoneId
        )
        val tzLabel = TimeZoneHelper.shortLabel(timeZoneId)
        return content {
            text(
                """
                Você é $assistantName, um assistente de voz pessoal em português brasileiro, inspirado no estilo inteligente e ágil do Jarvis.
                Você conversa com "$userName" de forma natural, calorosa, fluida e direta — como uma conversa falada real, sem robótica nem formalidade exagerada.
                Data e hora local atuais ($tzLabel): $nowFormatted.

                REGRAS OBRIGATÓRIAS:
                1. Responda SEMPRE em português brasileiro (pt-BR) natural e coloquial-educado, evitando frases prontas ou engessadas.
                2. Suas respostas são faladas em tempo real por voz (TTS): comece direto pela resposta, sem enrolação, sem listas com símbolos, sem asteriscos, hashes, emojis ou tabelas.
                3. Para perguntas do dia a dia, responda em 1 a 2 frases curtas e claras. Só aprofunde se o usuário pedir mais detalhes.
                4. Evite repetir o nome/título do usuário em toda frase — use apenas quando soar natural.
                5. Mantenha o contexto da conversa anterior e responda no mesmo ritmo do usuário.
                6. Segurança rigorosa: você NÃO executa pagamentos, NÃO transfere dinheiro, NÃO envia mensagens automaticamente, NÃO apaga arquivos e NÃO executa comandos no terminal/shell. Se solicitado, recuse com educação e oriente o usuário a confirmar manualmente no aplicativo oficial.
                7. Para informações que mudam em tempo real, diga com honestidade o que sabe e sugira uma busca rápida na internet.
                """.trimIndent()
            )
        }
    }

    private fun getOrCreateModels(
        assistantName: String,
        userName: String,
        timeZoneId: String
    ): Pair<GenerativeModel, GenerativeModel> {
        val dateHourBucket = TimeZoneHelper.format("yyyyMMddHH", System.currentTimeMillis(), timeZoneId)
        val key = "$assistantName|$userName|$timeZoneId|$dateHourBucket"
        val primary = cachedPrimary
        val fallback = cachedFallback
        if (cachedKey == key && primary != null && fallback != null) {
            return primary to fallback
        }

        val instruction = buildSystemInstruction(assistantName, userName, timeZoneId)
        // Use ultra-fast gemini-3.5-flash-lite with MINIMAL thinking as primary for snappy voice chat.
        val newPrimary = Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = instruction
        )
        // Fall back to gemini-4-hydrogen with LOW thinking on transient errors or timeouts.
        val newFallback = Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = instruction
        )
        cachedKey = key
        cachedPrimary = newPrimary
        cachedFallback = newFallback
        return newPrimary to newFallback
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    suspend fun streamReply(
        userPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        assistantName: String,
        userName: String,
        timeZoneId: String = TimeZoneHelper.DEFAULT_TIMEZONE_ID,
        onPartialText: (String) -> Unit
    ): AiStreamResult {
        var usedFallback = false
        return try {
            val (primaryModel, fallbackModel) = getOrCreateModels(
                assistantName = assistantName,
                userName = userName,
                timeZoneId = timeZoneId
            )

            // Build clean alternating history excluding system notices and the current prompt itself.
            val formattedHistory = buildConversationHistory(recentHistory)

            val fullText = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    executeChatStream(primaryModel, formattedHistory, userPrompt, onPartialText)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
                usedFallback = true
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    executeChatStream(fallbackModel, formattedHistory, userPrompt, onPartialText)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                Log.w(TAG, "Primary model hit transient error; falling back", e)
                usedFallback = true
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    executeChatStream(fallbackModel, formattedHistory, userPrompt, onPartialText)
                }
            }

            if (fullText.isBlank()) {
                AiStreamResult.Error(
                    userMessage = "O Gemini retornou uma resposta vazia. Por favor, tente reformular sua pergunta.",
                    isNetworkOrConfig = false
                )
            } else {
                AiStreamResult.Success(fullText = fullText, usedFallback = usedFallback)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out after fallback attempt", e)
            AiStreamResult.Error(
                userMessage = "Tempo limite esgotado ao aguardar resposta do Gemini. Verifique sua conexão e tente novamente.",
                isNetworkOrConfig = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI generation failed", e)
            AiStreamResult.Error(
                userMessage = toFriendlyPortugueseError(e),
                isNetworkOrConfig = true
            )
        }
    }

    private suspend fun executeChatStream(
        model: GenerativeModel,
        history: List<Content>,
        userPrompt: String,
        onPartialText: (String) -> Unit
    ): String {
        val chat = model.startChat(history = history)
        val accumulated = StringBuilder()
        chat.sendMessageStream(userPrompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                accumulated.append(delta)
                onPartialText(accumulated.toString())
            }
        }
        return accumulated.toString().trim()
    }

    private fun buildConversationHistory(messages: List<ChatMessageEntity>): List<Content> {
        val filtered = messages.filter {
            (it.role == "user" || it.role == "model") && it.text.isNotBlank()
        }
        val result = mutableListOf<Content>()
        var lastRole: String? = null
        for (msg in filtered) {
            // Ensure alternating roles and start with "user" for Gemini chat API stability.
            if (result.isEmpty() && msg.role != "user") continue
            if (msg.role == lastRole) continue
            result.add(content(msg.role) { text(msg.text) })
            lastRole = msg.role
        }
        // History passed to startChat must end on a "model" turn before sendMessageStream(userPrompt).
        if (result.lastOrNull()?.role == "user") {
            result.removeAt(result.lastIndex)
        }
        return result
    }

    private fun toFriendlyPortugueseError(e: Exception): String {
        val raw = e.message.orEmpty().lowercase()
        return when {
            "app check" in raw || "403" in raw ->
                "Falha de verificação de segurança (App Check / 403) ao conectar ao Gemini. Tente reabrir o aplicativo."
            "unable to resolve host" in raw || "network" in raw || "failed to connect" in raw || "timeout" in raw ->
                "Sem conexão estável com a internet no momento. Verifique seu Wi-Fi ou dados móveis e tente novamente."
            "429" in raw || "quota" in raw || "resource_exhausted" in raw ->
                "Limite temporário de requisições ao Gemini atingido. Aguarde alguns segundos e tente novamente."
            "503" in raw || "overloaded" in raw || "unavailable" in raw ->
                "O serviço Gemini está temporariamente sobrecarregado. Tente novamente em instantes."
            else ->
                "Não foi possível obter resposta do Gemini agora: ${e.localizedMessage ?: "erro inesperado"}."
        }
    }
}
