package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class TimeZoneOption(
    val id: String,
    val label: String
)

object TimeZoneHelper {
    const val DEFAULT_TIMEZONE_ID = "America/Sao_Paulo"
    const val SYSTEM_TIMEZONE_ID = "SYSTEM"

    val ptBrLocale: Locale = Locale.forLanguageTag("pt-BR")

    val options: List<TimeZoneOption> = listOf(
        TimeZoneOption("America/Sao_Paulo", "Brasília (UTC-3)"),
        TimeZoneOption("America/Manaus", "Manaus (UTC-4)"),
        TimeZoneOption("America/Rio_Branco", "Acre (UTC-5)"),
        TimeZoneOption("America/Noronha", "Noronha (UTC-2)"),
        TimeZoneOption(SYSTEM_TIMEZONE_ID, "Automático do celular")
    )

    fun resolve(timeZoneId: String): TimeZone {
        return if (timeZoneId.isBlank() || timeZoneId == SYSTEM_TIMEZONE_ID) {
            TimeZone.getDefault()
        } else {
            TimeZone.getTimeZone(timeZoneId)
        }
    }

    fun calendarNow(timeZoneId: String): Calendar {
        return Calendar.getInstance(resolve(timeZoneId), ptBrLocale)
    }

    fun format(pattern: String, millis: Long, timeZoneId: String): String {
        return SimpleDateFormat(pattern, ptBrLocale).apply {
            timeZone = resolve(timeZoneId)
        }.format(Date(millis))
    }

    fun shortLabel(timeZoneId: String): String {
        return when (timeZoneId) {
            "America/Sao_Paulo" -> "BRT"
            "America/Manaus" -> "AMT"
            "America/Rio_Branco" -> "ACT"
            "America/Noronha" -> "FNT"
            SYSTEM_TIMEZONE_ID -> "AUTO"
            else -> resolve(timeZoneId).getDisplayName(false, TimeZone.SHORT, ptBrLocale)
        }
    }
}
