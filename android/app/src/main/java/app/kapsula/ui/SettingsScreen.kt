package app.kapsula.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.sync.SyncWorker
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    crypto: CryptoManager,
    repo: VaultRepository,
    importExport: ImportExportManager,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var syncEnabled by remember { mutableStateOf(crypto.syncEnabled) }
    var serverUrl by remember { mutableStateOf(crypto.serverUrl) }
    var serverToken by remember { mutableStateOf(crypto.serverToken) }
    var biometricEnabled by remember { mutableStateOf(crypto.biometricEnabled) }
    var backupLimit by remember { mutableStateOf(crypto.backupLimit.toString()) }
    var showExportedKey by remember { mutableStateOf(false) }
    var connectionStatus by remember { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    val saveKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val key = crypto.exportMasterKey()
        if (uri != null && key != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write("Kapsula Master Key:\n$key\n".toByteArray())
            }
            Toast.makeText(context, "Ключ сохранён в файл", Toast.LENGTH_SHORT).show()
        }
    }

    val exportAllLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importExport.exportFolderToTree(null, uri)
                    .onSuccess { count ->
                        Toast.makeText(context, "Экспортировано заметок: $count", Toast.LENGTH_SHORT).show()
                    }
                    .onFailure {
                        Toast.makeText(context, "Ошибка: ${it.message}", Toast.LENGTH_LONG).show()
                    }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Синхронизация с сервером", style = MaterialTheme.typography.titleMedium)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Автосинхронизация")
                Switch(
                    checked = syncEnabled,
                    onCheckedChange = { syncEnabled = it }
                )
            }

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("URL или IP сервера") },
                placeholder = { Text("http://192.168.1.10:8080") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = serverToken,
                onValueChange = { serverToken = it },
                label = { Text("Токен сервера (KAPSULA_SERVER_TOKEN)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        connectionStatus = "Проверка..."
                        repo.testConnection(serverUrl, serverToken)
                            .onSuccess { connectionStatus = it }
                            .onFailure { connectionStatus = "Ошибка: ${it.message}" }
                    }
                }) {
                    Text("Проверить")
                }
                Button(onClick = {
                    crypto.syncEnabled = syncEnabled
                    crypto.serverUrl = serverUrl
                    crypto.serverToken = serverToken
                    if (syncEnabled && serverUrl.isNotBlank()) {
                        SyncWorker.schedulePeriodic(context)
                        repo.scheduleSync()
                    }
                    Toast.makeText(context, "Настройки сервера сохранены", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Сохранить")
                }
            }
            if (connectionStatus != null) {
                Text(connectionStatus!!, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider()
            Text("Безопасность и бэкапы", style = MaterialTheme.typography.titleMedium)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Вход по отпечатку пальца")
                Switch(
                    checked = biometricEnabled,
                    onCheckedChange = {
                        biometricEnabled = it
                        crypto.biometricEnabled = it
                    }
                )
            }

            OutlinedTextField(
                value = backupLimit,
                onValueChange = { value ->
                    backupLimit = value.filter { it.isDigit() }
                    backupLimit.toIntOrNull()?.let { crypto.backupLimit = it }
                },
                label = { Text("Максимум скрытых бэкапов на заметку (1–50)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider()
            Text("Ключ шифрования (для нового устройства)", style = MaterialTheme.typography.titleMedium)

            OutlinedButton(
                onClick = { showExportedKey = !showExportedKey },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (showExportedKey) "Скрыть ключ" else "Показать ключ")
            }

            if (showExportedKey) {
                val key = crypto.exportMasterKey() ?: ""
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(key, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            OutlinedButton(
                onClick = { saveKeyLauncher.launch("kapsula-key.txt") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Выгрузить ключ в файл")
            }

            OutlinedButton(
                onClick = {
                    val key = crypto.exportMasterKey() ?: return@OutlinedButton
                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("mailto:")
                        putExtra(Intent.EXTRA_SUBJECT, "Ключ шифрования Капсула")
                        putExtra(Intent.EXTRA_TEXT, key)
                    }
                    runCatching { context.startActivity(intent) }
                        .onFailure { Toast.makeText(context, "Почтовый клиент не найден", Toast.LENGTH_SHORT).show() }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Отправить ключ себе на почту")
            }

            HorizontalDivider()
            Text("Резервное копирование заметок", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = { exportAllLauncher.launch(null) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Экспортировать все заметки в папку")
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
