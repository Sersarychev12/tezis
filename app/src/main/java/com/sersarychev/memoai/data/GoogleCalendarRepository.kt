package com.sersarychev.memoai.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class GoogleCalendarRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun todayEvents(url: String): List<CalendarEvent> {
        if (url.isBlank()) return emptyList()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val body = runCatching { fetch(url) }.getOrNull() ?: return emptyList()
        return parse(body, dayStart, dayEnd, zone, today)
            .sortedWith(compareBy({ !it.allDay }, { it.start }))
    }

    private fun fetch(url: String): String {
        require(url.startsWith("https://")) { "iCal URL must be HTTPS" }
        val request = Request.Builder().url(url).build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            response.body?.string() ?: error("empty body")
        }
    }

    private fun parse(
        text: String,
        dayStart: Long,
        dayEnd: Long,
        zone: ZoneId,
        today: LocalDate
    ): List<CalendarEvent> {
        val unfolded = text
            .replace("\r\n", "\n")
            .replace("\n ", "")
            .replace("\n\t", "")
        val result = ArrayList<CalendarEvent>()
        var lines: MutableList<String>? = null
        for (line in unfolded.split('\n')) {
            when {
                line == "BEGIN:VEVENT" -> lines = ArrayList()
                line == "END:VEVENT" -> {
                    lines?.let { eventLines ->
                        parseEvent(eventLines, dayStart, dayEnd, zone, today, result)
                    }
                    lines = null
                }
                lines != null -> lines.add(line)
            }
        }
        return result
    }

    private fun parseEvent(
        lines: List<String>,
        dayStart: Long,
        dayEnd: Long,
        zone: ZoneId,
        today: LocalDate,
        out: MutableList<CalendarEvent>
    ) {
        var startValue: String? = null
        var startParams = ""
        var endValue: String? = null
        var endParams = ""
        var summary = "Событие"
        var location: String? = null
        var uid = ""
        var rrule: String? = null
        val exdates = HashSet<Long>()

        for (line in lines) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val left = line.substring(0, colon)
            val value = line.substring(colon + 1)
            val name = left.substringBefore(';').uppercase()
            val params = left.substringAfter(';', "")
            when (name) {
                "DTSTART" -> {
                    startValue = value
                    startParams = params
                }
                "DTEND" -> {
                    endValue = value
                    endParams = params
                }
                "SUMMARY" -> summary = unescape(value).ifBlank { "Событие" }
                "LOCATION" -> location = unescape(value).ifBlank { null }
                "UID" -> uid = value
                "RRULE" -> rrule = value
                "EXDATE" -> value.split(',').forEach { part ->
                    parseDate(part.trim(), params, zone)?.let { exdates.add(it.first) }
                }
            }
        }

        val start = startValue?.let { parseDate(it, startParams, zone) } ?: return
        val startMillis = start.first
        val allDay = start.second
        val end = endValue?.let { parseDate(it, endParams, zone) }?.first
        val duration = when {
            end == null -> if (allDay) DAY_MILLIS else 0L
            end > startMillis -> end - startMillis
            allDay -> DAY_MILLIS
            else -> 0L
        }

        val idBase = if (uid.isNotBlank()) uid.hashCode().toLong() else startMillis
        val title = summary
        val calendar = "Google"

        if (rrule.isNullOrBlank()) {
            addIfOverlaps(
                out, idBase, title, startMillis, startMillis + duration,
                allDay, calendar, location, dayStart, dayEnd, today
            )
            return
        }

        val rules = rrule.split(';').mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i).uppercase() to it.substring(i + 1)
        }.toMap()
        val freq = rules["FREQ"] ?: return
        val interval = rules["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val count = rules["COUNT"]?.toIntOrNull()
        val until = rules["UNTIL"]?.let { parseDate(it, "", zone)?.first }

        var cursor = startMillis
        var produced = 0
        while (produced < 5000 && cursor < dayEnd) {
            val occurrenceEnd = cursor + duration
            if (cursor + duration > dayStart && cursor < dayEnd && cursor !in exdates) {
                addIfOverlaps(
                    out, idBase * 31 + produced, title, cursor, occurrenceEnd,
                    allDay, calendar, location, dayStart, dayEnd, today
                )
            }
            produced++
            if (count != null && produced >= count) break
            cursor = when (freq) {
                "DAILY" -> advance(cursor, zone) { it.plusDays(interval.toLong()) }
                "WEEKLY" -> advance(cursor, zone) { it.plusWeeks(interval.toLong()) }
                "MONTHLY" -> advance(cursor, zone) { it.plusMonths(interval.toLong()) }
                "YEARLY" -> advance(cursor, zone) { it.plusYears(interval.toLong()) }
                else -> break
            }
            if (until != null && cursor > until) break
            if (cursor <= startMillis) break
        }
    }

    private fun advance(
        millis: Long,
        zone: ZoneId,
        block: (java.time.ZonedDateTime) -> java.time.ZonedDateTime
    ): Long {
        val zoned = Instant.ofEpochMilli(millis).atZone(zone)
        return block(zoned).toInstant().toEpochMilli()
    }

    private fun addIfOverlaps(
        out: MutableList<CalendarEvent>,
        id: Long,
        title: String,
        start: Long,
        end: Long,
        allDay: Boolean,
        calendar: String,
        location: String?,
        dayStart: Long,
        dayEnd: Long,
        today: LocalDate
    ) {
        if (allDay) {
            val startDate = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate()
            if (startDate != today) return
        } else if (start >= dayEnd || end <= dayStart) {
            return
        }
        out.add(
            CalendarEvent(
                id = id,
                title = title,
                start = start,
                end = end,
                allDay = allDay,
                calendarName = calendar,
                location = location
            )
        )
    }

    private fun parseDate(value: String, params: String, zone: ZoneId): Pair<Long, Boolean>? {
        val raw = value.trim()
        if (raw.isEmpty()) return null
        val allDay = params.contains("VALUE=DATE") || raw.length == 8
        if (allDay) {
            val date = runCatching {
                LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE)
            }.getOrNull() ?: return null
            return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() to true
        }
        val tzid = Regex("TZID=([^;]+)").find(params)?.groupValues?.getOrNull(1)
        val dateZone = tzid?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
        val pattern = if (raw.length >= 15) "yyyyMMdd'T'HHmmss" else "yyyyMMdd'T'HHmm"
        val formatter = DateTimeFormatter.ofPattern(pattern)
        return runCatching {
            if (raw.endsWith("Z")) {
                val local = LocalDateTime.parse(raw.removeSuffix("Z"), formatter)
                local.toInstant(ZoneOffset.UTC).toEpochMilli() to false
            } else {
                val local = LocalDateTime.parse(raw, formatter)
                local.atZone(dateZone).toInstant().toEpochMilli() to false
            }
        }.getOrNull()
    }

    private fun unescape(value: String): String =
        value.replace("\\n", "\n")
            .replace("\\,", ",")
            .replace("\\;", ";")
            .replace("\\\\", "\\")

    companion object {
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
