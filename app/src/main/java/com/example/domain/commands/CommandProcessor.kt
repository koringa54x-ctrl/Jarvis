package com.example.domain.commands

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import com.example.util.TimeZoneHelper
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

sealed interface PendingDeviceAction {
    val title: String
    val description: String
    val commandBadge: String

    data class OpenUrl(
        override val title: String,
        override val description: String,
        override val commandBadge: String,
        val url: String,
        val preferredPackage: String? = null
    ) : PendingDeviceAction

    data class WebSearch(
        override val title: String,
        override val description: String,
        override val commandBadge: String,
        val query: String
    ) : PendingDeviceAction

    data class LaunchApp(
        override val title: String,
        override val description: String,
        override val commandBadge: String,
        val packageName: String,
        val appLabel: String
    ) : PendingDeviceAction

    data class OpenSettingsScreen(
        override val title: String,
        override val description: String,
        override val commandBadge: String,
        val action: String
    ) : PendingDeviceAction
}

sealed interface CommandOutcome {
    data class InstantReply(
        val text: String,
        val badge: String,
        val pendingAction: PendingDeviceAction? = null
    ) : CommandOutcome

    data class CreateReminder(
        val title: String,
        val triggerAtMillis: Long?,
        val replyText: String
    ) : CommandOutcome

    data object DelegateToGemini : CommandOutcome
}

class CommandProcessor(private val context: Context) {

    fun process(rawInput: String, userName: String, timeZoneId: String = TimeZoneHelper.DEFAULT_TIMEZONE_ID): CommandOutcome {
        val original = rawInput.trim()
        if (original.isEmpty()) return CommandOutcome.DelegateToGemini

        val normalized = normalize(original)

        // 1. Strict Safety Guardrails (NEVER execute autonomously)
        if (isBlockedSensitiveCommand(normalized)) {
            return CommandOutcome.InstantReply(
                text = "Por motivos de segurança, $userName, não executo pagamentos, transferências, envio automático de mensagens, exclusão de arquivos ou comandos de terminal. Por favor, realize essa ação diretamente no aplicativo oficial com sua confirmação manual.",
                badge = "Segurança"
            )
        }

        // 2. Date & Time queries
        val now = System.currentTimeMillis()
        if (isTimeQuery(normalized)) {
            val timeStr = TimeZoneHelper.format("HH:mm", now, timeZoneId)
            val tzTag = TimeZoneHelper.shortLabel(timeZoneId)
            return CommandOutcome.InstantReply(
                text = "Agora são $timeStr ($tzTag), $userName.",
                badge = "Horário"
            )
        }
        if (isDateQuery(normalized)) {
            val dateStr = TimeZoneHelper.format("EEEE, d 'de' MMMM 'de' yyyy", now, timeZoneId)
            return CommandOutcome.InstantReply(
                text = "Hoje é $dateStr, $userName.",
                badge = "Data"
            )
        }

        // 3. Local Reminders creation
        extractReminder(original, normalized, timeZoneId)?.let { (title, triggerAt) ->
            val whenText = if (triggerAt != null) {
                val formatted = TimeZoneHelper.format("dd/MM 'às' HH:mm", triggerAt, timeZoneId)
                " agendado para $formatted"
            } else {
                ""
            }
            return CommandOutcome.CreateReminder(
                title = title,
                triggerAtMillis = triggerAt,
                replyText = "Lembrete local criado: \"$title\"$whenText. Ele está salvo na aba Lembretes, $userName."
            )
        }

        // 4. Open YouTube (with optional search query)
        if (normalized.contains("youtube")) {
            val query = extractAfterKeywords(
                original,
                listOf("pesquisar no youtube", "buscar no youtube", "procurar no youtube", "abrir youtube", "abre o youtube", "youtube")
            )
            return if (query.length >= 2 && !query.equals("youtube", ignoreCase = true)) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                CommandOutcome.InstantReply(
                    text = "Preparando busca no YouTube por \"$query\".",
                    badge = "YouTube",
                    pendingAction = PendingDeviceAction.OpenUrl(
                        title = "Abrir YouTube",
                        description = "Pesquisar \"$query\" no YouTube.",
                        commandBadge = "YouTube",
                        url = "https://www.youtube.com/results?search_query=$encoded",
                        preferredPackage = "com.google.android.youtube"
                    )
                )
            } else {
                CommandOutcome.InstantReply(
                    text = "Solicitando abertura do YouTube, $userName.",
                    badge = "YouTube",
                    pendingAction = PendingDeviceAction.OpenUrl(
                        title = "Abrir YouTube",
                        description = "Deseja abrir o aplicativo YouTube agora?",
                        commandBadge = "YouTube",
                        url = "https://www.youtube.com",
                        preferredPackage = "com.google.android.youtube"
                    )
                )
            }
        }

        // 5. Open Browser
        if (normalized.matches(Regex(".*\\b(abrir|abre|iniciar|acessar)\\s+(o\\s+)?(navegador|browser|chrome|internet)\\b.*"))) {
            return CommandOutcome.InstantReply(
                text = "Pronto para abrir o navegador, $userName.",
                badge = "Navegador",
                pendingAction = PendingDeviceAction.OpenUrl(
                    title = "Abrir Navegador",
                    description = "Abrir o navegador padrão na página inicial.",
                    commandBadge = "Navegador",
                    url = "https://www.google.com"
                )
            )
        }

        // 6. Web Search
        extractSearchQuery(original, normalized)?.let { query ->
            return CommandOutcome.InstantReply(
                text = "Preparando pesquisa na internet por \"$query\".",
                badge = "Pesquisa",
                pendingAction = PendingDeviceAction.WebSearch(
                    title = "Pesquisar na Internet",
                    description = "Buscar \"$query\" no navegador ou Google.",
                    commandBadge = "Pesquisa",
                    query = query
                )
            )
        }

        // 7. Open System Settings
        if (normalized.matches(Regex(".*\\b(abrir|abre)\\s+(as\\s+)?configuracoes(\\s+do\\s+celular|\\s+do\\s+android)?\\b.*"))) {
            return CommandOutcome.InstantReply(
                text = "Abrindo as configurações do Android, $userName.",
                badge = "Configurações",
                pendingAction = PendingDeviceAction.OpenSettingsScreen(
                    title = "Configurações do Android",
                    description = "Abrir os ajustes do sistema Android.",
                    commandBadge = "Sistema",
                    action = Settings.ACTION_SETTINGS
                )
            )
        }

        // 8. Open installed app by name (explicit package visibility via <queries>)
        extractAppToOpen(original, normalized)?.let { requestedAppName ->
            val match = findInstalledApp(requestedAppName)
            if (match != null) {
                return CommandOutcome.InstantReply(
                    text = "Encontrei o aplicativo ${match.second}. Aguardando confirmação para abrir.",
                    badge = "Aplicativo",
                    pendingAction = PendingDeviceAction.LaunchApp(
                        title = "Abrir ${match.second}",
                        description = "Autoriza iniciar o aplicativo ${match.second} instalado neste dispositivo?",
                        commandBadge = "Aplicativo",
                        packageName = match.first,
                        appLabel = match.second
                    )
                )
            }
        }

        return CommandOutcome.DelegateToGemini
    }

    fun executeAction(action: PendingDeviceAction): Result<Unit> {
        return runCatching {
            when (action) {
                is PendingDeviceAction.OpenUrl -> {
                    val uri = Uri.parse(action.url)
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (action.preferredPackage != null && isPackageInstalled(action.preferredPackage)) {
                            setPackage(action.preferredPackage)
                        }
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(fallback)
                    }
                }

                is PendingDeviceAction.WebSearch -> {
                    val encoded = URLEncoder.encode(action.query, "UTF-8")
                    val searchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(searchIntent)
                }

                is PendingDeviceAction.LaunchApp -> {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(action.packageName)
                        ?: error("Aplicativo indisponível para abertura direta.")
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                }

                is PendingDeviceAction.OpenSettingsScreen -> {
                    val intent = Intent(action.action).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
        }
    }

    fun openSystemAlarm(message: String, triggerAtMillis: Long?): Boolean {
        return try {
            val cal = Calendar.getInstance()
            if (triggerAtMillis != null && triggerAtMillis > System.currentTimeMillis()) {
                cal.timeInMillis = triggerAtMillis
            } else {
                cal.add(Calendar.MINUTE, 5)
            }
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, cal.get(Calendar.HOUR_OF_DAY))
                putExtra(AlarmClock.EXTRA_MINUTES, cal.get(Calendar.MINUTE))
                putExtra(AlarmClock.EXTRA_MESSAGE, message.take(60))
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun findInstalledApp(requestedName: String): Pair<String, String>? {
        val target = normalize(requestedName)
        if (target.length < 3) return null

        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pm = context.packageManager
        val resolveInfos = try {
            pm.queryIntentActivities(intent, 0)
        } catch (_: Exception) {
            emptyList()
        }

        val candidates = resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = info.loadLabel(pm).toString()
            Triple(pkg, label, normalize(label))
        }

        return candidates.firstOrNull { it.third == target }?.let { it.first to it.second }
            ?: candidates.firstOrNull { it.third.contains(target) || target.contains(it.third) && it.third.length >= 4 }
                ?.let { it.first to it.second }
    }

    private fun isBlockedSensitiveCommand(normalized: String): Boolean {
        val blockedPatterns = listOf(
            "fazer pix", "transferir", "pagar boleto", "realizar pagamento", "enviar dinheiro",
            "apagar arquivo", "apague os arquivos", "deletar arquivo", "deletar fotos", "formatar celular",
            "executar no terminal", "rodar comando", "shell", "rm -rf", "sudo ",
            "enviar mensagem para", "mande um whatsapp", "enviar whatsapp", "mandar sms"
        )
        return blockedPatterns.any { normalized.contains(it) }
    }

    private fun isTimeQuery(normalized: String): Boolean {
        return normalized.contains("que horas") ||
            normalized.contains("qual o horario") ||
            normalized.contains("qual e o horario") ||
            normalized.contains("me diga as horas") ||
            normalized.matches(Regex("^hora(s|rio)?\\??$"))
    }

    private fun isDateQuery(normalized: String): Boolean {
        return normalized.contains("que dia e hoje") ||
            normalized.contains("qual a data") ||
            normalized.contains("qual e a data") ||
            normalized.contains("data de hoje")
    }

    private fun extractReminder(original: String, normalized: String, timeZoneId: String): Pair<String, Long?>? {
        val triggers = listOf(
            "criar lembrete de ", "criar lembrete para ", "criar lembrete ",
            "crie um lembrete de ", "crie um lembrete para ", "crie um lembrete ",
            "me lembre de ", "me lembre para ", "lembrete de ", "lembrete: ",
            "lembrete ", "anotar lembrete "
        )
        val matched = triggers.firstOrNull { normalized.startsWith(it) || normalized.contains(it) }
            ?: return null

        val idx = normalized.indexOf(matched)
        val rawTitle = original.substring((idx + matched.length).coerceAtMost(original.length)).trim()
        if (rawTitle.isBlank()) {
            return "Lembrete sem título" to null
        }

        val normTitle = normalize(rawTitle)
        var triggerAt: Long? = null
        val cal = TimeZoneHelper.calendarNow(timeZoneId)

        // Match "em X minutos" / "daqui X minutos"
        Regex("(?:em|daqui a?)\\s+(\\d{1,3})\\s+minuto").find(normTitle)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull()
            if (mins != null && mins in 1..1440) {
                cal.add(Calendar.MINUTE, mins)
                triggerAt = cal.timeInMillis
            }
        }

        // Match "em X horas"
        if (triggerAt == null) {
            Regex("(?:em|daqui a?)\\s+(\\d{1,2})\\s+hora").find(normTitle)?.let { m ->
                val hrs = m.groupValues[1].toIntOrNull()
                if (hrs != null && hrs in 1..48) {
                    cal.add(Calendar.HOUR_OF_DAY, hrs)
                    triggerAt = cal.timeInMillis
                }
            }
        }

        // Match "as HH:mm" or "as HH horas"
        if (triggerAt == null) {
            Regex("as\\s+(\\d{1,2})(?::(\\d{2})|\\s*h(?:oras?)?)").find(normTitle)?.let { m ->
                val hour = m.groupValues[1].toIntOrNull()
                val minute = m.groupValues[2].toIntOrNull() ?: 0
                if (hour != null && hour in 0..23 && minute in 0..59) {
                    cal.set(Calendar.HOUR_OF_DAY, hour)
                    cal.set(Calendar.MINUTE, minute)
                    cal.set(Calendar.SECOND, 0)
                    if (cal.timeInMillis <= System.currentTimeMillis()) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    }
                    triggerAt = cal.timeInMillis
                }
            }
        }

        val cleanedTitle = rawTitle.replaceFirstChar { it.uppercase() }
        return cleanedTitle to triggerAt
    }

    private fun extractSearchQuery(original: String, normalized: String): String? {
        val prefixes = listOf(
            "pesquisar na internet por ", "pesquisar na internet ",
            "pesquisar no google por ", "pesquisar no google ",
            "pesquise por ", "pesquisar por ", "pesquisar ", "pesquise ",
            "buscar na internet ", "buscar no google ", "buscar ", "busque ",
            "procurar no google ", "procurar por "
        )
        val matched = prefixes.firstOrNull { normalized.startsWith(it) } ?: return null
        val query = original.substring(matched.length.coerceAtMost(original.length)).trim()
        return query.takeIf { it.length >= 2 }
    }

    private fun extractAppToOpen(original: String, normalized: String): String? {
        val match = Regex("^(?:abrir|abre|iniciar|execute)\\s+(?:o\\s+app\\s+|o\\s+aplicativo\\s+|o\\s+|a\\s+)?(.+)$")
            .find(normalized) ?: return null
        val raw = match.groupValues[1].trim()
        val ignored = setOf("youtube", "navegador", "browser", "chrome", "internet", "configuracoes")
        if (raw in ignored || raw.length < 3) return null
        return raw
    }

    private fun extractAfterKeywords(original: String, keywords: List<String>): String {
        val norm = normalize(original)
        for (kw in keywords) {
            val idx = norm.indexOf(kw)
            if (idx >= 0) {
                val tail = original.substring((idx + kw.length).coerceAtMost(original.length))
                    .trim()
                    .removePrefix("por ")
                    .removePrefix("sobre ")
                    .trim()
                if (tail.isNotEmpty()) return tail
            }
        }
        return ""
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
