package com.sersarychev.memoai

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sersarychev.memoai.data.ChatMessage
import com.sersarychev.memoai.data.Note
import com.sersarychev.memoai.data.Provider
import com.sersarychev.memoai.data.ProviderStore
import com.sersarychev.memoai.data.Reminder
import com.sersarychev.memoai.data.Repository
import com.sersarychev.memoai.net.LlmClient
import com.sersarychev.memoai.notifications.DigestScheduler
import com.sersarychev.memoai.notifications.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = Repository(application)
    private val store = ProviderStore(application)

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

    init {
        store.ensureDefault()
        _providers.value = store.providers()
        _activeProvider.value = store.activeProvider()
        DigestScheduler.schedule(application, _digestHour.value, _digestMinute.value)
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch(Dispatchers.IO) {
            _messages.value = repo.messages()
            _notes.value = repo.notes()
            _reminders.value = repo.reminders()
            _providers.value = store.providers()
            _activeProvider.value = store.activeProvider()
        }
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
                val history = repo.messages(30)
                _messages.value = history
                val apiMessages = listOf(
                    ChatMessage(role = "system", content = SYSTEM_PROMPT)
                ) + history
                val answer = LlmClient.chat(provider, apiMessages) { delta ->
                    _streaming.value = _streaming.value + delta
                }
                val finalText = answer.ifBlank { _streaming.value }.ifBlank { "(пустой ответ)" }
                repo.addMessage("assistant", finalText)
                _messages.value = repo.messages()
                if (store.ttsEnabled()) {
                    TtsManager.speak(getApplication(), finalText)
                }
            } catch (t: Throwable) {
                _error.value = t.message ?: "Ошибка запроса"
            } finally {
                _sending.value = false
                _streaming.value = ""
            }
        }
    }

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

    companion object {
        private const val SYSTEM_PROMPT =
            "Ты персональный помощник в приложении Memo AI. " +
                "Отвечай по-русски, кратко и по делу. " +
                "Помогай с заметками, планами, напоминаниями и сводками."
    }
}
