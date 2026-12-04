package com.sersarychev.memoai

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sersarychev.memoai.actions.ActionDetector
import com.sersarychev.memoai.actions.AssistantAction
import com.sersarychev.memoai.data.CalendarEvent
import com.sersarychev.memoai.data.CalendarRepository
import com.sersarychev.memoai.data.GoogleCalendarRepository
import com.sersarychev.memoai.data.NewsRepository
import com.sersarychev.memoai.data.TopicNews
import com.sersarychev.memoai.data.ChatMessage
import com.sersarychev.memoai.data.Note
import com.sersarychev.memoai.data.Provider
import com.sersarychev.memoai.data.ProviderStore
import com.sersarychev.memoai.data.Reminder
import com.sersarychev.memoai.data.Repository
import com.sersarychev.memoai.net.LlmClient
import com.sersarychev.memoai.net.SileroTts
import com.sersarychev.memoai.notifications.DigestScheduler
import com.sersarychev.memoai.notifications.DigestWorker
import com.sersarychev.memoai.notifications.ReminderScheduler
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = Repository(application)
    private val store = ProviderStore(application)
    private val calendarRepo = CalendarRepository(application)
    private val googleCalendarRepo = GoogleCalendarRepository()
    private val refreshMutex = Mutex()

    val secureStorage: Boolean = store.isSecure

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes.asStateFlow()

    private val _reminders = MutableStateFlow<List<Reminder>>(emptyList())
    val reminders: StateFlow<List<Reminder>> = _reminders.asStateFlow()

    private val _providers = MutableStateFlow<List<Provider>>(emptyList())
    val providers: StateFlow<List<Provider>> = _providers.asStateFlow()

    private val _activeProvider = MutableStateFlow<Provider?>(null)
    val activeProvider: StateFlow<Provider?> = _activeProvider.asStateFlow()

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    private val _streaming = MutableStateFlow("")
    val streaming: StateFlow<String> = _streaming.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _digestHour = MutableStateFlow(store.digestHour())
    val digestHour: StateFlow<Int> = _digestHour.asStateFlow()

    private val _digestMinute = MutableStateFlow(store.digestMinute())
    val digestMinute: StateFlow<Int> = _digestMinute.asStateFlow()

    private val _ttsEnabled = MutableStateFlow(store.ttsEnabled())
    val ttsEnabled: StateFlow<Boolean> = _ttsEnabled.asStateFlow()

    private val _ttsPitch = MutableStateFlow(store.ttsPitch())
    val ttsPitch: StateFlow<Float> = _ttsPitch.asStateFlow()

    private val _ttsProvider = MutableStateFlow(store.ttsProvider())
    val ttsProvider: StateFlow<String> = _ttsProvider.asStateFlow()

    private val _sileroSpeaker = MutableStateFlow(store.sileroSpeaker())
    val sileroSpeaker: StateFlow<String> = _sileroSpeaker.asStateFlow()

    private val _calendarEvents = MutableStateFlow<List<CalendarEvent>>(emptyList())
    val calendarEvents: StateFlow<List<CalendarEvent>> = _calendarEvents.asStateFlow()

    private val _calendarPermission = MutableStateFlow(calendarRepo.hasReadPermission())
    val calendarPermission: StateFlow<Boolean> = _calendarPermission.asStateFlow()

    private val _googleIcalUrl = MutableStateFlow(store.googleIcalUrl())
    val googleIcalUrl: StateFlow<String> = _googleIcalUrl.asStateFlow()

    private val _newsTopics = MutableStateFlow(store.newsTopics())
    val newsTopics: StateFlow<Set<String>> = _newsTopics.asStateFlow()

    init {
        store.ensureDefault()
        if (store.googleIcalUrl().isBlank() && BuildConfig.GOOGLE_ICAL_URL.isNotBlank()) {
            store.setGoogleIcalUrl(BuildConfig.GOOGLE_ICAL_URL)
            _googleIcalUrl.value = BuildConfig.GOOGLE_ICAL_URL
        }
        _providers.value = store.providers()
        _activeProvider.value = store.activeProvider()
        DigestScheduler.schedule(application, _digestHour.value, _digestMinute.value)
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshMutex.withLock {
                _messages.value = repo.messages()
                _notes.value = repo.notes()
                _reminders.value = repo.reminders()
                _providers.value = store.providers()
                _activeProvider.value = store.activeProvider()
                _calendarPermission.value = calendarRepo.hasReadPermission()
                _calendarEvents.value = calendarEvents()
            }
        }
    }

    fun refreshCalendar() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshMutex.withLock {
                _calendarPermission.value = calendarRepo.hasReadPermission()
                _calendarEvents.value = calendarEvents()
            }
        }
    }

    private fun calendarEvents(): List<CalendarEvent> {
        val system = if (calendarRepo.hasReadPermission()) calendarRepo.todayEvents() else emptyList()
        val googleUrl = store.googleIcalUrl().ifBlank { BuildConfig.GOOGLE_ICAL_URL }
        val google = if (googleUrl.isBlank()) emptyList() else googleCalendarRepo.todayEvents(googleUrl)
        return (system + google).sortedWith(compareBy({ !it.allDay }, { it.start }))
    }

    fun setGoogleIcalUrl(url: String) {
        store.setGoogleIcalUrl(url)
        _googleIcalUrl.value = url.trim()
        refreshCalendar()
    }

    fun onCalendarPermissionChanged(granted: Boolean) {
        _calendarPermission.value = granted
        if (granted) refreshCalendar()
    }

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _sending.value) return
        val provider = store.activeProvider()
        if (provider == null) {
            _error.value = "Сначала добавьте провайдера в настройках"
            return
        }
        if (provider.apiKey.isBlank()) {
            _error.value = "Укажите API-ключ в настройках"
            return
        }

        _sending.value = true
        _error.value = null
        _streaming.value = ""

        viewModelScope.launch(Dispatchers.IO) {
            try {
                repo.addMessage("user", trimmed)
                _messages.value = repo.messages()

                if (isNewsRequest(trimmed)) {
                    val topics = store.newsTopics().toList()
                    val news = if (topics.isEmpty()) {
                        emptyList()
                    } else {
                        NewsRepository().fetch(topics, perTopic = 4)
                    }
                    val answer = formatNews(news)
                    repo.addMessage("assistant", answer)
                    _messages.value = repo.messages()
                    if (store.ttsEnabled()) {
                        val spoken = news
                            .flatMap { topic -> topic.items.take(2).map { it.title } }
                            .joinToString(". ")
                        speakAnswer(spoken.ifBlank { "Новости получить не удалось." })
                    }
                    return@launch
                }

                val action = if (ActionDetector.shouldTry(trimmed)) {
                    runCatching { ActionDetector.detect(provider, trimmed) }.getOrNull()
                } else {
                    null
                }

                if (action != null) {
                    val answer = performAction(action)
                    repo.addMessage("assistant", answer)
                    _messages.value = repo.messages()
                    if (store.ttsEnabled()) {
                        speakAnswer(answer)
                    }
                    return@launch
                }

                val history = repo.messages(30).filterNot { message ->
                    message.role == "assistant" &&
                        (message.content.contains("Memo AI", ignoreCase = true) ||
                            message.content.contains("мемо", ignoreCase = true))
                }
                val apiMessages = listOf(
                    ChatMessage(role = "system", content = buildSystemPrompt())
                ) + history
                val answer = LlmClient.chat(provider, apiMessages, onDelta = { delta ->
                    _streaming.value = _streaming.value + delta
                })
                val finalText = answer.ifBlank { _streaming.value }.ifBlank { "(пустой ответ)" }
                repo.addMessage("assistant", finalText)
                _messages.value = repo.messages()
                if (store.ttsEnabled()) {
                    speakAnswer(finalText)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = friendlyError(e)
            } finally {
                _sending.value = false
                _streaming.value = ""
            }
        }
    }

    private fun friendlyError(e: Throwable): String {
        val raw = e.message.orEmpty()
        return when {
            raw.contains("401") || raw.contains("403") ->
                "Неверный API-ключ или нет доступа к модели."

            raw.contains("429") ->
                "Слишком много запросов. Попробуйте через минуту."

            raw.contains("timeout", ignoreCase = true) ||
                raw.contains("timed out", ignoreCase = true) ->
                "Сервер не ответил вовремя. Попробуйте ещё раз."

            raw.contains("Unable to resolve host", ignoreCase = true) ||
                raw.contains("Failed to connect", ignoreCase = true) ||
                raw.contains("ConnectException", ignoreCase = true) ->
                "Нет соединения с интернетом."

            raw.startsWith("HTTP 5") ->
                "Ошибка на стороне провайдера. Попробуйте позже."

            else -> raw.ifBlank { "Ошибка запроса" }
        }
    }

    private fun isNewsRequest(text: String): Boolean {
        val lower = text.lowercase()
        if (lower.contains("сводк")) return false
        return lower.contains("новост") ||
            lower.contains("что нового") ||
            lower.contains("последние новости") ||
            lower.contains("news")
    }

    private fun formatNews(news: List<TopicNews>): String {
        if (news.isEmpty()) {
            return "Не удалось получить новости. Проверьте интернет и выбранные темы " +
                "в настройках."
        }
        return buildString {
            appendLine("Новости по выбранным темам:")
            news.forEach { topic ->
                appendLine()
                appendLine(topic.topic)
                topic.items.take(4).forEach { item ->
                    appendLine("• ${item.title} (${item.source})")
                    appendLine(item.link)
                }
            }
        }.trim()
    }

    private fun performAction(action: AssistantAction): String {
        return when (action) {
            is AssistantAction.Reminder -> {
                val reminder = repo.addReminder(action.text, action.at)
                ReminderScheduler.schedule(getApplication(), reminder)
                _reminders.value = repo.reminders()
                "Напомню ${formatDateTime(action.at)}: ${action.text}"
            }

            is AssistantAction.Note -> {
                repo.saveNote(Note(title = action.title, body = action.body))
                _notes.value = repo.notes()
                "Записал заметку «${action.title}»."
            }

            is AssistantAction.CalendarEvent -> {
                val created = calendarRepo.createEvent(
                    action.title,
                    action.at,
                    action.durationMinutes
                )
                _calendarEvents.value = calendarEvents()
                if (created == null) {
                    "Не удалось создать событие. Разрешите доступ к календарю в настройках телефона."
                } else {
                    "Создал событие «${created.title}» ${formatDateTime(created.start)} — " +
                        "${formatDateTime(created.end)} в календаре «${created.calendarName}»."
                }
            }

            is AssistantAction.Invalid -> action.message
        }
    }

    private fun buildSystemPrompt(): String {
        val format = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru", "RU"))
        val sb = StringBuilder()
        sb.appendLine("Ты персональный помощник в приложении «Тезис». Отвечай по-русски, кратко и по делу.")
        sb.appendLine("Сейчас: ${format.format(Date())}.")
        sb.appendLine(
            "Ты персональный помощник в приложении «Тезис». Напоминания, заметки и " +
                "события календаря создаются командами «напомни …», «запиши …» и " +
                "«поставь встречу …»."
        )
        val reminders = repo.pendingReminders().take(8)
        if (reminders.isNotEmpty()) {
            sb.appendLine("Ближайшие напоминания:")
            reminders.forEach { sb.appendLine("- ${format.format(Date(it.triggerAt))}: ${it.text}") }
        }
        val notes = repo.notes().take(8)
        if (notes.isNotEmpty()) {
            sb.appendLine("Последние заметки:")
            notes.forEach { sb.appendLine("- ${it.title}") }
        }
        val events = _calendarEvents.value
        if (events.isEmpty()) {
            sb.appendLine("На сегодня событий в календаре нет.")
        } else {
            val timeFormat = SimpleDateFormat("HH:mm", Locale("ru", "RU"))
            sb.appendLine("События календаря на сегодня:")
            events.forEach { event ->
                val time = if (event.allDay) "весь день" else timeFormat.format(Date(event.start))
                sb.appendLine("- $time ${event.title}")
            }
        }
        sb.appendLine("Приложение называется «Тезис». Используй только это название.")
        sb.appendLine("В истории сообщений может встречаться старое название — не повторяй его.")
        sb.appendLine("Если спрашивают о делах — используй списки выше.")
        return sb.toString()
    }

    private fun formatDateTime(millis: Long): String =
        SimpleDateFormat("dd.MM HH:mm", Locale("ru", "RU")).format(Date(millis))

    fun clearError() {
        _error.value = null
    }

    fun clearChat() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearMessages()
            _messages.value = emptyList()
        }
    }

    fun saveNote(note: Note) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveNote(note)
            _notes.value = repo.notes()
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteNote(id)
            _notes.value = repo.notes()
        }
    }

    fun addReminder(text: String, triggerAt: Long) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val reminder = repo.addReminder(trimmed, triggerAt)
            ReminderScheduler.schedule(getApplication(), reminder)
            _reminders.value = repo.reminders()
        }
    }

    fun setReminderDone(reminder: Reminder, done: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.setReminderDone(reminder.id, done)
            if (done) {
                ReminderScheduler.cancel(getApplication(), reminder.id)
            } else {
                ReminderScheduler.schedule(getApplication(), reminder)
            }
            _reminders.value = repo.reminders()
        }
    }

    fun deleteReminder(reminder: Reminder) {
        viewModelScope.launch(Dispatchers.IO) {
            ReminderScheduler.cancel(getApplication(), reminder.id)
            repo.deleteReminder(reminder.id)
            _reminders.value = repo.reminders()
        }
    }

    fun saveProvider(provider: Provider) {
        val list = store.providers().toMutableList()
        val index = list.indexOfFirst { it.id == provider.id }
        if (index >= 0) list[index] = provider else list.add(provider)
        store.saveProviders(list)
        if (store.activeProviderId == null) store.activeProviderId = provider.id
        _providers.value = list
        _activeProvider.value = store.activeProvider()
    }

    fun deleteProvider(id: String) {
        val list = store.providers().filterNot { it.id == id }
        store.saveProviders(list)
        if (store.activeProviderId == id) {
            store.activeProviderId = list.firstOrNull()?.id
        }
        _providers.value = list
        _activeProvider.value = store.activeProvider()
    }

    fun setActiveProvider(id: String) {
        store.activeProviderId = id
        _activeProvider.value = store.activeProvider()
    }

    fun testProvider(provider: Provider, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { LlmClient.test(provider) }
            }
            onResult(result.getOrElse { "Ошибка: ${it.message}" })
        }
    }

    fun setDigestTime(hour: Int, minute: Int) {
        store.setDigestTime(hour, minute)
        _digestHour.value = hour
        _digestMinute.value = minute
        DigestScheduler.schedule(getApplication(), hour, minute)
    }

    fun setTtsEnabled(enabled: Boolean) {
        store.setTtsEnabled(enabled)
        _ttsEnabled.value = enabled
    }

    fun setTtsPitch(value: Float) {
        val clamped = value.coerceIn(0.8f, 1.5f)
        store.setTtsPitch(clamped)
        _ttsPitch.value = clamped
    }

    fun setTtsProvider(provider: String) {
        store.setTtsProvider(provider)
        _ttsProvider.value = provider
    }

    fun setSileroSpeaker(speaker: String) {
        store.setSileroSpeaker(speaker)
        _sileroSpeaker.value = speaker
    }

    private fun speakAnswer(text: String) {
        if (store.ttsProvider() == "silero") {
            viewModelScope.launch {
                val error = SileroTts.speak(
                    getApplication(),
                    text,
                    store.sileroSpeaker()
                )
                if (error != null) _error.value = error
            }
        } else {
            TtsManager.speak(getApplication(), text, store.ttsPitch())
        }
    }

    fun toggleNewsTopic(id: String) {
        val next = _newsTopics.value.toMutableSet()
        if (!next.add(id)) next.remove(id)
        store.setNewsTopics(next)
        _newsTopics.value = next
    }

    fun runDigestNow() {
        val request = OneTimeWorkRequestBuilder<DigestWorker>().build()
        WorkManager.getInstance(getApplication()).enqueue(request)
        Toast.makeText(getApplication(), "Собираю сводку…", Toast.LENGTH_SHORT).show()
    }

    fun testTts() {
        if (store.ttsProvider() == "silero") {
            viewModelScope.launch {
                val result = SileroTts.speak(
                    getApplication(),
                    "Привет! Это тест голоса «Тезис».",
                    store.sileroSpeaker()
                )
                Toast.makeText(
                    getApplication(),
                    result ?: "Silero: произношу тест",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }
        val result = TtsManager.speak(
            getApplication(),
            "Привет! Это тест озвучки «Тезис».",
            store.ttsPitch()
        )
        Toast.makeText(
            getApplication(),
            result ?: "Произношу тест. Если не слышно — проверьте громкость и движок TTS.",
            Toast.LENGTH_LONG
        ).show()
    }
}
