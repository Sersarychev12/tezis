package com.sersarychev.memoai.actions

import com.sersarychev.memoai.data.Provider
import com.sersarychev.memoai.net.LlmClient
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

sealed interface AssistantAction {
    data class Reminder(val text: String, val at: Long) : AssistantAction
    data class Note(val title: String, val body: String) : AssistantAction
    data class CalendarEvent(
        val title: String,
        val at: Long,
        val durationMinutes: Long
    ) : AssistantAction

    data class Invalid(val message: String) : AssistantAction
}

/**
 * Turns "напомни ..." / "запиши ..." into a local action.
 * A normal chat message never reaches this code, so it costs no extra request.
 */
object ActionDetector {
    private val triggerWords = setOf(
        "напомни", "напомните", "напомнить", "напоминание", "напоминания", "напоминаний",
        "запиши", "запишите", "записать", "заметку", "заметка", "заметки",
        "сохрани", "сохраните", "сохранить", "будильник",
        "поставь", "поставьте", "поставить", "запомни", "запомните",
        "встреча", "встречу", "встречи", "событие", "события",
        "календарь", "календаре", "запланируй", "запланировать",
        "remind", "reminder", "note", "save", "calendar", "meeting"
    )
    private val phraseTriggers = listOf("не забудь", "не забыть")

    fun shouldTry(text: String): Boolean {
        val lower = text.lowercase()
        if (phraseTriggers.any { lower.contains(it) }) return true
        if (lower.contains("встреч") ||
            lower.contains("событи") ||
            lower.contains("календар")
        ) {
            return true
        }
        val words = lower.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
        return words.any { it in triggerWords }
    }

    fun detect(provider: Provider, text: String): AssistantAction? {
        val now = LocalDateTime.now()
        val system = """
            Ты модуль разбора команд персонального помощника.
            Сейчас: ${now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))}, часовой пояс ${ZoneId.systemDefault()}.
            Верни ТОЛЬКО JSON, без пояснений и markdown:
            {"action":"reminder","text":"что напомнить","datetime":"YYYY-MM-DDTHH:MM:SS"}
            {"action":"note","title":"краткий заголовок","body":"текст заметки"}
            {"action":"calendar","title":"название встречи","datetime":"YYYY-MM-DDTHH:MM:SS","duration_minutes":60}
            {"action":"clarify","message":"О чём и когда напомнить? Напишите полностью: «напомни завтра в 10:00 позвонить»."}
            {"action":"none"}
            Правила:
            - reminder — если просят напомнить, поставить будильник, не забыть;
            - note — если просят записать, сохранить, запомнить заметку;
            - calendar — если просят добавить встречу или событие в календарь;
            - clarify — если просят напомнить, но не сказано, о чём именно, или просят встречу без времени;
            - text — только суть дела («позвонить», «оплатить счёт»), без слов «напомни/напоминание»;
            - title — короткое название встречи;
            - duration_minutes — длительность встречи, если не указана — 60;
            - datetime — локальное время пользователя;
            - если время не указано — 09:00 для напоминания и 10:00 для встречи;
            - если дата не указана — сегодня, а если это время уже прошло — завтра;
            - текст не выдумывай, сохраняй смысл.
        """.trimIndent()

        val raw = LlmClient.json(provider, system, text)
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null

        return when (obj.optString("action")) {
            "reminder" -> {
                val at = parseDateTime(obj.optString("datetime"))
                val what = obj.optString("text").ifBlank { text }
                if (at == null || at <= System.currentTimeMillis()) {
                    AssistantAction.Invalid(
                        "Не понял дату или время. Скажите, например: «напомни завтра в 10:00 позвонить»."
                    )
                } else {
                    AssistantAction.Reminder(what, at)
                }
            }

            "note" -> {
                val body = obj.optString("body").ifBlank { text }
                val title = obj.optString("title").ifBlank { body.take(60) }
                AssistantAction.Note(title, body)
            }

            "calendar" -> {
                val at = parseDateTime(obj.optString("datetime"))
                val title = obj.optString("title").ifBlank { text }
                val duration = obj.optLong("duration_minutes", 60L).coerceIn(15L, 480L)
                if (at == null || at <= System.currentTimeMillis()) {
                    AssistantAction.Invalid(
                        "Не понял дату или время встречи. Скажите, например: " +
                            "«поставь встречу завтра в 15:00»."
                    )
                } else {
                    AssistantAction.CalendarEvent(title, at, duration)
                }
            }

            "clarify" -> AssistantAction.Invalid(
                obj.optString("message").ifBlank {
                    "О чём и когда напомнить? Напишите полностью: «напомни завтра в 10:00 позвонить»."
                }
            )

            else -> null
        }
    }

    private fun parseDateTime(raw: String): Long? {
        var value = raw.trim()
        if (value.isBlank()) return null
        if (value.length > 10 && value[10] == ' ') {
            value = value.substring(0, 10) + "T" + value.substring(11)
        }

        val parsers: List<() -> Long> = listOf(
            { OffsetDateTime.parse(value).toInstant().toEpochMilli() },
            { Instant.parse(value).toEpochMilli() },
            { LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() },
            {
                LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            },
            {
                LocalDate.parse(value).atTime(9, 0)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
        )
        for (parser in parsers) {
            val result = runCatching { parser() }.getOrNull()
            if (result != null) return result
        }
        return null
    }
}
