package app.kapsula.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.kapsula.R
import app.kapsula.data.repo.ImportSnapshotResult
import app.kapsula.data.repo.SnapshotDecryptionException
import app.kapsula.data.repo.SnapshotPasswordRequiredException
import app.kapsula.data.repo.VaultRepository
import kotlinx.coroutines.launch

/**
 * Reusable Compose helper that launches the system document picker for a `.enc` encrypted
 * Kapsula database file, attempts automatic decryption with the active key and saved vault
 * password, and falls back to an interactive password dialog if the file uses a different
 * password or no vault password is saved yet.
 */
@Composable
fun rememberEncryptedDbImporter(
    repo: VaultRepository,
    onStatusMessage: ((String?) -> Unit)? = null,
    onBusyChange: ((Boolean) -> Unit)? = null,
    onSuccess: ((ImportSnapshotResult) -> Unit)? = null
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var dialogPassword by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var dialogBusy by remember { mutableStateOf(false) }

    fun handleImport(uri: Uri, passwordOverride: String?) {
        dialogBusy = true
        onBusyChange?.invoke(true)
        onStatusMessage?.invoke(context.getString(R.string.importing_db))
        scope.launch {
            repo.importEncryptedDbFromUri(uri, passwordOverride)
                .onSuccess { result ->
                    pendingUri = null
                    dialogPassword = ""
                    dialogError = null
                    dialogBusy = false
                    onBusyChange?.invoke(false)
                    val msg = context.getString(
                        R.string.encrypted_db_imported,
                        result.foldersImported,
                        result.notesImported
                    )
                    onStatusMessage?.invoke(msg)
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    onSuccess?.invoke(result)
                }
                .onFailure { err ->
                    dialogBusy = false
                    onBusyChange?.invoke(false)
                    when (err) {
                        is SnapshotPasswordRequiredException,
                        is SnapshotDecryptionException -> {
                            onStatusMessage?.invoke(null)
                            if (pendingUri == null && err.message == context.getString(R.string.err_invalid_encrypted_db_file)) {
                                val msg = context.getString(R.string.error_prefix, err.message ?: "")
                                onStatusMessage?.invoke(msg)
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            } else {
                                pendingUri = uri
                                dialogError = if (passwordOverride != null) err.message else null
                            }
                        }
                        else -> {
                            pendingUri = null
                            val msg = context.getString(R.string.error_prefix, err.message ?: "")
                            onStatusMessage?.invoke(msg)
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                }
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            dialogPassword = ""
            dialogError = null
            handleImport(uri, null)
        }
    }

    pendingUri?.let { uri ->
        AlertDialog(
            onDismissRequest = {
                if (!dialogBusy) {
                    pendingUri = null
                    dialogPassword = ""
                    dialogError = null
                }
            },
            title = { Text(stringResource(R.string.import_db_password_dialog_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.import_db_password_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = dialogPassword,
                        onValueChange = { dialogPassword = it; dialogError = null },
                        label = { Text(stringResource(R.string.import_db_password_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (dialogError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            dialogError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !dialogBusy && dialogPassword.isNotEmpty(),
                    onClick = { handleImport(uri, dialogPassword.trim()) }
                ) {
                    Text(stringResource(R.string.import_action))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !dialogBusy,
                    onClick = {
                        pendingUri = null
                        dialogPassword = ""
                        dialogError = null
                    }
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    return {
        runCatching { launcher.launch(arrayOf("*/*")) }
            .onFailure { err ->
                Toast.makeText(
                    context,
                    context.getString(R.string.error_prefix, err.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
    }
}
