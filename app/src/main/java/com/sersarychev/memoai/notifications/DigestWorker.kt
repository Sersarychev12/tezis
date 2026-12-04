package com.sersarychev.memoai.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.sersarychev.memoai.BuildConfig
import com.sersarychev.memoai.data.CalendarRepository
import com.sersarychev.memoai.data.ChatMessage
import com.sersarychev.memoai.data.GoogleCalendarRepository
import com.sersarychev.memoai.data.NewsRepository
import com.sersarychev.memoai.data.ProviderStore
import com.sersarychev.memoai.data.Repository
import com.sersarychev.memoai.net.LlmClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DigestWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val store = ProviderStore(context)
        val provider = store.activeProvider() ?: return Result.success()
        if (provider.apiKey.isBlank()) return Result.success()

        val repo = Repository(context)
        val now = System.currentTimeMillis()

        val endOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val pending = repo.pendingReminders()
        val today = pending.filter { it.triggerAt in now..endOfDay }
        val overdue = pending.filter { it.triggerAt < now }
        val notes = repo.notes().filter { it.updatedAt >= now - DAY_MILLIS }.take(10)
        val calendarRepo = CalendarRepository(context)
        val systemEvents = if (calendarRepo.hasReadPermission()) {
            calendarRepo.todayEvents()
        } else {
            emptyList()
        }
        val googleUrl = store.googleIcalUrl().ifBlank { BuildConfig.GOOGLE_ICAL_URL }
        val googleEvents = if (googleUrl.isBlank()) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                GoogleCalendarRepository().todayEvents(googleUrl)
            }
        }
        val events = (systemEvents + googleEvents)
            .sortedWith(compareBy({ !it.allDay }, { it.start }))
        val topicIds = store.newsTopics().toList()
        val news = if (topicIds.isEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) { NewsRepository().fetch(topicIds) }
        }

        val timeFormat = SimpleDateFormat("HH:mm", Locale("ru", "RU"))
        val dayFormat = SimpleDateFormat("EEEE, d MMMM", Locale("ru", "RU"))

        val prompt = buildString {
            appendLine("Ты персональный помощник. Составь короткую утреннюю сводку на русском языке.")
            appendLine("Сегодня: ${dayFormat.format(Date())}.")
            appendLine()
            if (events.isNotEmpty()) {
                appendLine("События календаря на сегодня:")
                events.forEach { event ->
                    val time = if (event.allDay) "весь день" else timeFormat.format(Date(event.start))
                    appendLine("- $time — ${event.title}")
                }
                appendLine()
            }
            appendLine("Напоминания на сегодня:")
            if (today.isEmpty()) {
                appendLine("- нет")
            } else {
                today.forEach { appendLine("- ${timeFormat.format(Date(it.triggerAt))} — ${it.text}") }
            }
            appendLine()
            if (overdue.isNotEmpty()) {
                appendLine("Просрочено:")
                overdue.forEach { appendLine("- ${timeFormat.format(Date(it.triggerAt))} — ${it.text}") }
                appendLine()
            }
            appendLine("Заметки за последние сутки:")
            if (notes.isEmpty()) {
                appendLine("- нет")
            } else {
                notes.forEach { note ->
                    val body = note.body.replace("\n", " ").take(300)
                    appendLine("- ${note.title}: $body")
                }
            }
            appendLine()
            if (news.isNotEmpty()) {
                appendLine("Новости по выбранным темам:")
                news.forEach { topic ->
                    appendLine("${topic.topic}:")
                    topic.items.forEach { item ->
                        appendLine("- ${item.title} (${item.source}): ${item.link}")
                    }
                }
                appendLine()
            }
            appendLine("Сделай 3–6 коротких пунктов: главное на день, что не забыть, идеи из заметок.")
            appendLine("Если есть новости — добавь 3–5 коротких новостей со ссылками из списка.")
            appendLine("Без вступлений и воды.")
        }

        return try {
            val answer = withContext(Dispatchers.IO) {
                LlmClient.chat(
                    provider,
                    listOf(ChatMessage(role = "user", content = prompt))
                )
            }
            NotificationHelper.showDigest(context, answer.ifBlank { "На сегодня дел нет." })
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
