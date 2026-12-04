package com.sersarychev.memoai.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarEvent(
    val id: Long,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val calendarName: String,
    val location: String?
)

data class WritableCalendar(
    val id: Long,
    val name: String,
    val accountName: String
)

class CalendarRepository(private val context: Context) {

    fun hasReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED

    fun createEvent(title: String, start: Long, durationMinutes: Long = 60): CalendarEvent? {
        if (!hasWritePermission()) return null
        val calendar = writableCalendars().firstOrNull() ?: return null
        val end = start + durationMinutes.coerceIn(15, 480) * 60_000L
        return try {
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendar.id)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, start)
                put(CalendarContract.Events.DTEND, end)
                put(
                    CalendarContract.Events.EVENT_TIMEZONE,
                    ZoneId.systemDefault().id
                )
                put(CalendarContract.Events.ALL_DAY, 0)
            }
            val uri = context.contentResolver.insert(
                CalendarContract.Events.CONTENT_URI,
                values
            ) ?: return null
            CalendarEvent(
                id = ContentUris.parseId(uri),
                title = title,
                start = start,
                end = end,
                allDay = false,
                calendarName = calendar.name,
                location = null
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "Нет доступа на запись в календарь", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось создать событие", e)
            null
        }
    }

    fun writableCalendars(): List<WritableCalendar> {
        if (!hasWritePermission()) return emptyList()
        val result = ArrayList<WritableCalendar>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val args = arrayOf(
            CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()
        )
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(
                        WritableCalendar(
                            id = cursor.getLong(0),
                            name = cursor.getString(1).orEmpty().ifBlank { "Календарь" },
                            accountName = cursor.getString(2).orEmpty()
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось получить календари", e)
        }
        return result.sortedByDescending { calendar ->
            calendar.accountName.contains("google", ignoreCase = true) ||
                calendar.accountName.contains("gmail", ignoreCase = true)
        }
    }

    fun todayEvents(): List<CalendarEvent> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        // All-day events are stored at UTC midnight, so the query window is wider
        // than the local day and the exact local date is checked afterwards.
        val queryStart = dayStart - 2 * DAY_MILLIS
        val queryEnd = dayEnd + 2 * DAY_MILLIS

        return eventsBetween(queryStart, queryEnd)
            .filter { event ->
                if (event.allDay) {
                    val startDate = Instant.ofEpochMilli(event.start)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                    val endMillis = if (event.end > event.start) event.end else event.start + DAY_MILLIS
                    val endDate = Instant.ofEpochMilli(endMillis)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                    !today.isBefore(startDate) && today.isBefore(endDate)
                } else {
                    event.start < dayEnd && event.end > dayStart
                }
            }
            .sortedWith(compareBy({ !it.allDay }, { it.start }))
    }

    fun eventsBetween(start: Long, end: Long): List<CalendarEvent> {
        if (!hasReadPermission()) return emptyList()
        val result = ArrayList<CalendarEvent>()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(start.toString())
            .appendPath(end.toString())
            .build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.EVENT_LOCATION
        )
        val selection = "${CalendarContract.Instances.STATUS} != ?"
        val args = arrayOf(CalendarContract.Events.STATUS_CANCELED.toString())
        try {
            context.contentResolver.query(
                uri,
                projection,
                selection,
                args,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(
                        CalendarEvent(
                            id = cursor.getLong(0),
                            title = cursor.getString(1).orEmpty().ifBlank { "Событие" },
                            start = cursor.getLong(2),
                            end = cursor.getLong(3),
                            allDay = cursor.getInt(4) != 0,
                            calendarName = cursor.getString(5).orEmpty(),
                            location = cursor.getString(6)
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Нет доступа к календарю", e)
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось прочитать календарь", e)
        }
        return result
    }

    companion object {
        private const val TAG = "CalendarRepo"
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
