package com.example.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface UpdateCheckResult {
    data class Available(
        val title: String,
        val buildLabel: String?,
        val summary: String,
        val downloadUrl: String,
        val releasePageUrl: String
    ) : UpdateCheckResult

    data class Unavailable(
        val message: String,
        val releasePageUrl: String
    ) : UpdateCheckResult

    data class Error(
        val message: String,
        val releasePageUrl: String
    ) : UpdateCheckResult
}

object AppUpdateChecker {
    const val LATEST_RELEASE_PAGE_URL =
        "https://github.com/koringa54x-ctrl/Jarvis/releases/latest"
    private const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/koringa54x-ctrl/Jarvis/releases/latest"
    private val BUILD_NUMBER_REGEX = Regex("Build #(\\d+)")

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "JARVIS-AI-Android")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext UpdateCheckResult.Unavailable(
                        message = "Nenhuma release pública encontrada (o repositório pode estar privado ou o primeiro release ainda está sendo gerado). Você pode abrir a página diretamente no navegador.",
                        releasePageUrl = LATEST_RELEASE_PAGE_URL
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Error(
                        message = "Não foi possível verificar agora (HTTP ${response.code}).",
                        releasePageUrl = LATEST_RELEASE_PAGE_URL
                    )
                }

                val bodyString = response.body?.string().orEmpty()
                if (bodyString.isBlank()) {
                    return@withContext UpdateCheckResult.Error(
                        message = "Resposta vazia do servidor de atualizações.",
                        releasePageUrl = LATEST_RELEASE_PAGE_URL
                    )
                }

                val json = JSONObject(bodyString)
                val title = json.optString("name").ifBlank { "JARVIS AI — Última versão" }
                val rawNotes = json.optString("body").trim()
                val htmlUrl = json.optString("html_url").ifBlank { LATEST_RELEASE_PAGE_URL }
                val buildLabel = BUILD_NUMBER_REGEX.find(rawNotes)?.groupValues?.getOrNull(1)?.let { "Build #$it" }

                val assets = json.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                            break
                        }
                    }
                }

                val summary = if (buildLabel != null) {
                    "Versão mais recente pronta para baixar ($buildLabel)."
                } else {
                    "Nova compilação pronta para baixar."
                }

                UpdateCheckResult.Available(
                    title = title,
                    buildLabel = buildLabel,
                    summary = summary,
                    downloadUrl = apkUrl ?: htmlUrl,
                    releasePageUrl = htmlUrl
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(
                message = "Sem conexão para verificar atualizações: ${e.localizedMessage ?: "erro de rede"}.",
                releasePageUrl = LATEST_RELEASE_PAGE_URL
            )
        }
    }
}
