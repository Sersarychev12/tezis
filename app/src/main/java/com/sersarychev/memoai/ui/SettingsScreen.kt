package com.sersarychev.memoai.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sersarychev.memoai.AppViewModel
import com.sersarychev.memoai.data.Provider
import java.util.Locale
import java.util.UUID

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val providers by vm.providers.collectAsState()
    val active by vm.activeProvider.collectAsState()
    var editing by remember { mutableStateOf<Provider?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Провайдеры", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        providers.forEach { provider ->
            ProviderCard(
                provider = provider,
                active = active?.id == provider.id,
                onSelect = { vm.setActiveProvider(provider.id) },
                onEdit = { editing = provider; showDialog = true },
                onDelete = { vm.deleteProvider(provider.id) }
            )
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = { editing = null; showDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Добавить провайдера")
        }

        Spacer(Modifier.height(24.dp))
        Text("Сводка", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val hour by vm.digestHour.collectAsState()
        val minute by vm.digestMinute.collectAsState()
        val context = LocalContext.current
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Утренняя сводка")
                    Text(
                        String.format(Locale("ru", "RU"), "%02d:%02d", hour, minute),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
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

        Spacer(Modifier.height(24.dp))
        Text("Голос", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val tts by vm.ttsEnabled.collectAsState()
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Озвучивать ответы")
                    Text(
                        "Русский голос системы",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = tts, onCheckedChange = { vm.setTtsEnabled(it) })
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("О приложении", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Memo AI 0.1.0", style = MaterialTheme.typography.bodyMedium)
        Text(
            "Заметки, напоминания и сводки. Ключи хранятся в зашифрованном виде на телефоне.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
    }

    if (showDialog) {
        ProviderDialog(
            initial = editing,
            onDismiss = { showDialog = false },
            onSave = { provider ->
                vm.saveProvider(provider)
                showDialog = false
            },
            onTest = { provider, callback -> vm.testProvider(provider, callback) }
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
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = active, onClick = onSelect)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(provider.name, fontWeight = FontWeight.Medium)
                Text(
                    "${provider.baseUrl} · ${provider.model}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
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
    onDismiss: () -> Unit,
    onSave: (Provider) -> Unit,
    onTest: (Provider, (String) -> Unit) -> Unit
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "DeepSeek") }
    var baseUrl by remember(initial?.id) {
        mutableStateOf(initial?.baseUrl ?: "https://api.deepseek.com/v1")
    }
    var model by remember(initial?.id) { mutableStateOf(initial?.model ?: "deepseek-chat") }
    var apiKey by remember(initial?.id) { mutableStateOf(initial?.apiKey.orEmpty()) }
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
        title = { Text(if (initial == null) "Новый провайдер" else "Провайдер") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://api.deepseek.com/v1") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Модель") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("deepseek-chat") }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-ключ") },
                    singleLine = true,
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
