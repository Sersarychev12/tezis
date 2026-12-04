package com.sersarychev.memoai.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sersarychev.memoai.AppViewModel
import com.sersarychev.memoai.BuildConfig
import com.sersarychev.memoai.data.NewsTopics
import com.sersarychev.memoai.data.Provider
import java.util.Locale
import java.util.UUID

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val providers by vm.providers.collectAsState()
    val active by vm.activeProvider.collectAsState()
    var editing by remember { mutableStateOf<Provider?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Provider?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 28.dp)
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Тезис · личный помощник",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SectionTitle(Icons.Default.Person, "Провайдеры")
        providers.forEach { provider ->
            ProviderCard(
                provider = provider,
                active = active?.id == provider.id,
                onSelect = { vm.setActiveProvider(provider.id) },
                onEdit = { editing = provider; showDialog = true },
                onDelete = { deleting = provider }
            )
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = { editing = null; showDialog = true },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Добавить провайдера")
        }

        SectionTitle(Icons.Default.Notifications, "Сводка")
        val hour by vm.digestHour.collectAsState()
        val minute by vm.digestMinute.collectAsState()
        val context = LocalContext.current
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Утренняя сводка", style = MaterialTheme.typography.titleMedium)
                    Text(
                        String.format(Locale("ru", "RU"), "%02d:%02d", hour, minute),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    TimePickerDialog(
                        context,
                        { _, h, m -> vm.setDigestTime(h, m) },
                        hour,
                        minute,
                        true
                    ).show()
                }) { Text("Изменить") }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            "Темы новостей",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val topics by vm.newsTopics.collectAsState()
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                NewsTopics.all.forEach { topic ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.toggleNewsTopic(topic.id) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = topic.id in topics, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(topic.title, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        TextButton(onClick = { vm.runDigestNow() }) {
            Text("Собрать сводку сейчас")
        }

        SectionTitle(Icons.Default.Info, "Google Календарь")
        val googleUrl by vm.googleIcalUrl.collectAsState()
        var googleDraft by remember { mutableStateOf(googleUrl) }
        var showGoogleUrl by remember { mutableStateOf(false) }
        LaunchedEffect(googleUrl) { googleDraft = googleUrl }
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Закрытый iCal-адрес",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = googleDraft,
                    onValueChange = { googleDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    visualTransformation = if (showGoogleUrl) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showGoogleUrl = !showGoogleUrl }) {
                            Icon(
                                if (showGoogleUrl) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = if (showGoogleUrl) {
                                    "Скрыть адрес"
                                } else {
                                    "Показать адрес"
                                }
                            )
                        }
                    },
                    placeholder = { Text("https://calendar.google.com/calendar/ical/…") }
                )
                TextButton(onClick = { vm.setGoogleIcalUrl(googleDraft) }) {
                    Text("Сохранить и синхронизировать")
                }
                Text(
                    "Google Календарь → Настройки → Интеграция календаря → " +
                        "Закрытый адрес в формате iCal",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionTitle(Icons.Default.PlayArrow, "Голос")
        val tts by vm.ttsEnabled.collectAsState()
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Озвучивать ответы", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Русский голос системы",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = tts, onCheckedChange = { vm.setTtsEnabled(it) })
                }
                val pitch by vm.ttsPitch.collectAsState()
                Spacer(Modifier.height(10.dp))
                Text(
                    "Тон голоса: ${String.format(Locale("ru", "RU"), "%.2f", pitch)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = pitch,
                    onValueChange = { vm.setTtsPitch(it) },
                    valueRange = 0.8f..1.5f,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Ниже",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Звонче",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val ttsProvider by vm.ttsProvider.collectAsState()
                val sileroSpeaker by vm.sileroSpeaker.collectAsState()
                Spacer(Modifier.height(8.dp))
                Text(
                    "Движок",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = ttsProvider == "system",
                        onClick = { vm.setTtsProvider("system") },
                        label = { Text("Системный") }
                    )
                    FilterChip(
                        selected = ttsProvider == "silero",
                        onClick = { vm.setTtsProvider("silero") },
                        label = { Text("Silero") }
                    )
                }
                if (ttsProvider == "silero") {
                    Text(
                        "Голос Silero",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("baya", "kseniya", "aidar").forEach { speaker ->
                            FilterChip(
                                selected = sileroSpeaker == speaker,
                                onClick = { vm.setSileroSpeaker(speaker) },
                                label = { Text(speaker) }
                            )
                        }
                    }
                }
                TextButton(onClick = { vm.testTts() }) {
                    Text("Проверить голос")
                }
            }
        }

        SectionTitle(Icons.Default.Info, "О приложении")
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Тезис ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Заметки, напоминания и сводки. Ключи хранятся в зашифрованном виде на телефоне.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showDialog) {
        ProviderDialog(
            initial = editing,
            secureStorage = vm.secureStorage,
            onDismiss = { showDialog = false },
            onSave = { provider ->
                vm.saveProvider(provider)
                showDialog = false
            },
            onTest = { provider, callback -> vm.testProvider(provider, callback) }
        )
    }

    deleting?.let { provider ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Удалить провайдера?") },
            text = { Text("Провайдер «${provider.name}» и его API-ключ будут удалены.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteProvider(provider.id)
                    deleting = null
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun SectionTitle(icon: ImageVector, title: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProviderCard(
    provider: Provider,
    active: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = active, onClick = onSelect)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    provider.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${provider.baseUrl} · ${provider.model}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "Изменить")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Удалить")
            }
        }
    }
}

@Composable
private fun ProviderDialog(
    initial: Provider?,
    secureStorage: Boolean,
    onDismiss: () -> Unit,
    onSave: (Provider) -> Unit,
    onTest: (Provider, (String) -> Unit) -> Unit
) {
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name ?: "DeepSeek") }
    var baseUrl by rememberSaveable(initial?.id) {
        mutableStateOf(initial?.baseUrl ?: "https://api.deepseek.com/v1")
    }
    var model by rememberSaveable(initial?.id) { mutableStateOf(initial?.model ?: "deepseek-chat") }
    var apiKey by rememberSaveable(initial?.id) { mutableStateOf(initial?.apiKey.orEmpty()) }
    var testResult by remember { mutableStateOf<String?>(null) }

    fun current() = Provider(
        id = initial?.id ?: UUID.randomUUID().toString(),
        name = name.trim().ifBlank { "DeepSeek" },
        baseUrl = baseUrl.trim(),
        model = model.trim(),
        apiKey = apiKey.trim()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(if (initial == null) "Новый провайдер" else "Провайдер") },
        text = {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://api.deepseek.com/v1") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Модель") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("deepseek-chat") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-ключ") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    placeholder = { Text("sk-...") }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Ключ хранится зашифрованным и не попадает в логи.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!secureStorage) {
                    Text(
                        "Внимание: системное хранилище ключей недоступно. Ключ сохранится " +
                            "только в защищённой песочнице приложения — не используйте этот режим " +
                            "для постоянной работы.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { onTest(current()) { testResult = it } }) {
                    Text("Проверить подключение")
                }
                testResult?.let { result ->
                    Text(
                        result,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (result.startsWith("OK")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(current()) }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
