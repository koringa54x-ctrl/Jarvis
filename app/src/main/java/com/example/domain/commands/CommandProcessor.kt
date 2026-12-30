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

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val normalizedLabel: String
)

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

    data object OpenAppsPicker : CommandOutcome

    data object DelegateToGemini : CommandOutcome
}

class CommandProcessor(private val context: Context) {

    fun process(
        rawInput: String,
        userName: String,
        timeZoneId: String = TimeZoneHelper.DEFAULT_TIMEZONE_ID
    ): CommandOutcome {
        val original = rawInput.trim()
        if (original.isEmpty()) return CommandOutcome.DelegateToGemini

        val normalized = normalize(original)
            .trimEnd('.', '!', '?', ',', ';', ':')
            .trim()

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
                text = "Agora são $timeStr ($tzTag).",
                badge = "Horário"
            )
        }
        if (isDateQuery(normalized)) {
            val dateStr = TimeZoneHelper.format("EEEE, d 'de' MMMM 'de' yyyy", now, timeZoneId)
            return CommandOutcome.InstantReply(
                text = "Hoje é $dateStr.",
                badge = "Data"
            )
        }

        // 3. List all installed apps picker
        if (isAppsListQuery(normalized)) {
            return CommandOutcome.OpenAppsPicker
        }

        // 4. Local Reminders creation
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
                replyText = "Lembrete criado: \"$title\"$whenText."
            )
        }

        // 5. Open YouTube (with optional search query)
        if (normalized.contains("youtube") || normalized.contains("you tube")) {
            val query = extractAfterKeywords(
                original,
                listOf(
                    "pesquisar no youtube", "pesquise no youtube",
                    "buscar no youtube", "busque no youtube",
                    "procurar no youtube", "procure no youtube",
                    "abrir youtube", "abrir o youtube", "abre o youtube", "abre youtube",
                    "abra o youtube", "abra youtube", "youtube", "you tube"
                )
            ).trimEnd('.', '!', '?').trim()

            return if (query.length >= 2 && !query.equals("youtube", ignoreCase = true)) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                CommandOutcome.InstantReply(
                    text = "Buscando \"$query\" no YouTube.",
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
                    text = "Abrindo o YouTube.",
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

        // 6. Open Browser
        if (normalized.matches(Regex(".*\\b(abrir|abre|abra|iniciar|inicia|acessar|entra|entrar)\\s+(no\\s+|o\\s+)?(navegador|browser|chrome|internet)\\b.*"))) {
            return CommandOutcome.InstantReply(
                text = "Abrindo o navegador.",
                badge = "Navegador",
                pendingAction = PendingDeviceAction.OpenUrl(
                    title = "Abrir Navegador",
                    description = "Abrir o navegador padrão na página inicial.",
                    commandBadge = "Navegador",
                    url = "https://www.google.com"
                )
            )
        }

        // 7. Web Search
        extractSearchQuery(original, normalized)?.let { query ->
            return CommandOutcome.InstantReply(
                text = "Pesquisando \"$query\" na internet.",
                badge = "Pesquisa",
                pendingAction = PendingDeviceAction.WebSearch(
                    title = "Pesquisar na Internet",
                    description = "Buscar \"$query\" no navegador ou Google.",
                    commandBadge = "Pesquisa",
                    query = query
                )
            )
        }

        // 8. Open System Settings
        if (normalized.matches(Regex(".*\\b(abrir|abre|abra|entrar\\s+nas|entra\\s+nas)\\s+(as\\s+)?(configuracoes|ajustes|config)(\\s+do\\s+celular|\\s+do\\s+android)?\\b.*"))) {
            return CommandOutcome.InstantReply(
                text = "Abrindo as configurações do celular.",
                badge = "Configurações",
                pendingAction = PendingDeviceAction.OpenSettingsScreen(
                    title = "Configurações do Android",
                    description = "Abrir os ajustes do sistema Android.",
                    commandBadge = "Sistema",
                    action = Settings.ACTION_SETTINGS
                )
            )
        }

        // 9. Open ANY installed app by name or nickname (uses <queries> MAIN/LAUNCHER visibility)
        extractAppToOpen(normalized)?.let { requestedAppName ->
            val match = findInstalledApp(requestedAppName)
            if (match != null) {
                return CommandOutcome.InstantReply(
                    text = "Abrindo ${match.label}.",
                    badge = "Aplicativo",
                    pendingAction = PendingDeviceAction.LaunchApp(
                        title = "Abrir ${match.label}",
                        description = "Deseja abrir o aplicativo ${match.label} agora?",
                        commandBadge = "Aplicativo",
                        packageName = match.packageName,
                        appLabel = match.label
                    )
                )
            } else {
                return CommandOutcome.InstantReply(
                    text = "Não encontrei \"$requestedAppName\" entre os apps instalados. Toque no botão Apps abaixo para escolher qualquer aplicativo do celular.",
                    badge = "Aplicativo"
                )
            }
        }

        return CommandOutcome.DelegateToGemini
    }

    fun listInstalledApps(): List<InstalledAppInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pm = context.packageManager
        val resolveInfos = try {
            pm.queryIntentActivities(intent, 0)
        } catch (_: Exception) {
            emptyList()
        }

        val seenPackages = mutableSetOf<String>()
        return resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName || !seenPackages.add(pkg)) return@mapNotNull null
            val label = try {
                info.loadLabel(pm).toString().trim()
            } catch (_: Exception) {
                pkg
            }.ifBlank { pkg }
            InstalledAppInfo(
                packageName = pkg,
                label = label,
                normalizedLabel = normalize(label)
            )
        }.sortedBy { it.normalizedLabel }
    }

    fun launchAppByPackage(packageName: String): Result<Unit> {
        return runCatching {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: error("Este aplicativo não possui tela inicial acessível.")
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        }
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
                    launchAppByPackage(action.packageName).getOrThrow()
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

    private fun findInstalledApp(requestedName: String): InstalledAppInfo? {
        val rawTarget = normalize(requestedName)
            .trimEnd('.', '!', '?', ',', ';')
            .trim()
        if (rawTarget.length < 2) return null

        val aliasResolved = APP_ALIASES[rawTarget] ?: rawTarget
        val candidates = listInstalledApps()
        if (candidates.isEmpty()) return null

        // 1. Exact label match (against alias or raw target)
        candidates.firstOrNull { it.normalizedLabel == aliasResolved || it.normalizedLabel == rawTarget }
            ?.let { return it }

        // 2. Starts with target / alias
        candidates.firstOrNull {
            it.normalizedLabel.startsWith(aliasResolved) || it.normalizedLabel.startsWith(rawTarget)
        }?.let { return it }

        // 3. Word-level match inside app label
        candidates.firstOrNull { app ->
            val words = app.normalizedLabel.split(WORD_SPLIT_REGEX)
            aliasResolved in words || rawTarget in words
        }?.let { return it }

        // 4. Substring match on label or package name (length >= 3)
        if (aliasResolved.length >= 3) {
            candidates.firstOrNull { app ->
                app.normalizedLabel.contains(aliasResolved) ||
                    app.normalizedLabel.contains(rawTarget) ||
                    app.packageName.lowercase(Locale.ROOT).contains(aliasResolved.replace(" ", ""))
            }?.let { return it }
        }

        // 5. Reverse match when user included extra words (e.g. "whatsapp business")
        return candidates
            .filter { it.normalizedLabel.length >= 4 && (rawTarget.contains(it.normalizedLabel) || aliasResolved.contains(it.normalizedLabel)) }
            .maxByOrNull { it.normalizedLabel.length }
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
            normalized.matches(Regex("^hora(s|rio)?$"))
    }

    private fun isDateQuery(normalized: String): Boolean {
        return normalized.contains("que dia e hoje") ||
            normalized.contains("qual a data") ||
            normalized.contains("qual e a data") ||
            normalized.contains("data de hoje")
    }

    private fun isAppsListQuery(normalized: String): Boolean {
        return normalized.contains("listar apps") ||
            normalized.contains("listar aplicativos") ||
            normalized.contains("mostrar apps") ||
            normalized.contains("mostrar aplicativos") ||
            normalized.contains("todos os apps") ||
            normalized.contains("meus apps") ||
            normalized.contains("meus aplicativos") ||
            normalized.contains("lista de apps")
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

    private fun extractAppToOpen(normalized: String): String? {
        val cleaned = normalized
            .replace(Regex("^(?:por favor\\s+|pode\\s+|quero\\s+|consegue\\s+|me\\s+ajuda\\s+a\\s+|vai\\s+|por\\s+gentileza\\s+)+"), "")
            .replace(Regex("\\s+(?:por favor|pra mim|agora|ai|aqui)$"), "")
            .trim()

        val match = OPEN_APP_REGEX.find(cleaned) ?: return null
        val raw = match.groupValues[1].trim()
        val ignored = setOf(
            "youtube", "navegador", "browser", "chrome", "internet",
            "configuracoes", "ajustes", "app", "aplicativo", "isso", "ele", "ela"
        )
        if (raw in ignored || raw.length < 2) return null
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
        val WORD_SPLIT_REGEX = Regex("[\\s._-]+")
        val OPEN_APP_REGEX = Regex(
            "^(?:abrir|abre|abra|iniciar|inicia|inicie|executar|execute|entra(?:r)?\\s+n[oa]|ir\\s+para|chama(?:r)?|liga(?:r)?|acessar|acesse)\\s+(?:o\\s+app\\s+(?:do\\s+|da\\s+)?|o\\s+aplicativo\\s+(?:do\\s+|da\\s+)?|app\\s+|aplicativo\\s+|os\\s+|as\\s+|um\\s+|uma\\s+|o\\s+|a\\s+|no\\s+|na\\s+)?(.+)$"
        )
        val APP_ALIASES = mapOf(
            "zap" to "whatsapp",
            "zapp" to "whatsapp",
            "wpp" to "whatsapp",
            "whats" to "whatsapp",
            "whatsapp business" to "whatsapp",
            "insta" to "instagram",
            "face" to "facebook",
            "fb" to "facebook",
            "tt" to "tiktok",
            "tik tok" to "tiktok",
            "tele" to "telegram",
            "spot" to "spotify",
            "email" to "gmail",
            "e-mail" to "gmail",
            "mapa" to "maps",
            "google mapa" to "maps",
            "google mapas" to "maps",
            "galeria" to "fotos",
            "album" to "fotos",
            "calc" to "calculadora",
            "alarme" to "relogio",
            "loja" to "play store",
            "playstore" to "play store",
            "google play" to "play store",
            "discador" to "telefone",
            "ligacao" to "telefone",
            "sms" to "mensagens",
            "bloco de notas" to "notas",
            "gerenciador de arquivos" to "arquivos",
            "meus arquivos" to "arquivos",
            "camera" to "camera"
        )
    }
}
