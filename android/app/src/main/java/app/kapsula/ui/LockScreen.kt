package app.kapsula.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.kapsula.crypto.CryptoManager

@Composable
fun LockScreen(
    activity: FragmentActivity,
    crypto: CryptoManager,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val isInitialized = remember { mutableStateOf(crypto.isInitialized()) }

    if (!isInitialized.value) {
        OnboardingFlow(
            crypto = crypto,
            onComplete = onUnlocked
        )
        return
    }

    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun canUseBiometric(): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun launchBiometric(showUnavailableToast: Boolean = false) {
        if (!canUseBiometric()) {
            if (showUnavailableToast) {
                Toast.makeText(context, "Биометрия не настроена на устройстве", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onUnlocked()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Вход в Капсулу")
            .setSubtitle("Подтвердите отпечаток пальца")
            .setNegativeButtonText("Использовать PIN")
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(Unit) {
        if (crypto.biometricEnabled) {
            launchBiometric()
        }
    }

    val biometricAvailable = remember { canUseBiometric() }

    fun submitPin() {
        if (crypto.verifyPin(pin)) {
            onUnlocked()
        } else {
            error = "Неверный PIN-код"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Капсула", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text("Введите PIN-код или используйте отпечаток пальца", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = pin,
            onValueChange = { if (it.length <= 12) pin = it; error = null },
            label = { Text("PIN-код") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { submitPin() }),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { submitPin() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Войти")
        }
        if (crypto.biometricEnabled && biometricAvailable) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { launchBiometric(showUnavailableToast = true) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Войти по отпечатку")
            }
        }
    }
}

@Composable
private fun OnboardingFlow(
    crypto: CryptoManager,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableStateOf(0) } // 0=choose, 1=save key, 2=set pin
    var generatedKey by remember { mutableStateOf("") }
    var importKeyText by remember { mutableStateOf("") }
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val saveKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null && generatedKey.isNotEmpty()) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write("Kapsula Master Key (храните в надёжном месте):\n$generatedKey\n".toByteArray())
            }
            Toast.makeText(context, "Ключ сохранён в файл", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Добро пожаловать в Капсулу", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))

        when (step) {
            0 -> {
                Text(
                    "Все заметки шифруются локально ключом AES-256. Сервер не хранит ваши пароли и ключи.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = {
                        generatedKey = crypto.generateAndSaveNewMasterKey()
                        step = 1
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Создать новое хранилище")
                }
                Spacer(Modifier.height(16.dp))
                Text("Уже есть ключ от другого устройства?", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = importKeyText,
                    onValueChange = { importKeyText = it; error = null },
                    label = { Text("Вставьте ключ (KAPSULA-1-...)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (crypto.importMasterKey(importKeyText)) {
                            step = 2
                        } else {
                            error = "Некорректный формат ключа"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Восстановить по ключу")
                }
            }
            1 -> {
                Text(
                    "Сохраните ключ шифрования! Без него восстановить заметки на новом устройстве будет невозможно.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        generatedKey,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:")
                            putExtra(Intent.EXTRA_SUBJECT, "Резервная копия ключа Капсула")
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Ваш ключ шифрования Капсулы (не передавайте посторонним):\n\n$generatedKey"
                            )
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure { Toast.makeText(context, "Почтовый клиент не найден", Toast.LENGTH_SHORT).show() }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Отправить ключ себе на почту")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { saveKeyLauncher.launch("kapsula-key.txt") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сохранить ключ в файл")
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { step = 2 },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Я сохранил ключ, продолжить")
                }
            }
            2 -> {
                Text("Задайте PIN-код (запасной вариант к отпечатку пальца)", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin1,
                    onValueChange = { if (it.length <= 12) pin1 = it; error = null },
                    label = { Text("PIN-код (минимум 4 цифры)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pin2,
                    onValueChange = { if (it.length <= 12) pin2 = it; error = null },
                    label = { Text("Повторите PIN-код") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { step = 0 }) { Text("Назад") }
                    Button(onClick = {
                        when {
                            pin1.length < 4 -> error = "PIN должен содержать не менее 4 символов"
                            pin1 != pin2 -> error = "PIN-коды не совпадают"
                            else -> {
                                crypto.setPin(pin1)
                                onComplete()
                            }
                        }
                    }) {
                        Text("Завершить")
                    }
                }
            }
        }
    }
}
