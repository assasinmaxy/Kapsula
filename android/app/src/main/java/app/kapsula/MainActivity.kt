package app.kapsula

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.kapsula.security.SecureSession
import app.kapsula.security.SharedMediaTokens
import app.kapsula.security.VaultImageProvider
import app.kapsula.ui.EditorScreen
import app.kapsula.ui.KapsulaTheme
import app.kapsula.ui.LockScreen
import app.kapsula.ui.MainScreen
import app.kapsula.ui.SettingsScreen

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as KapsulaApp

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                super.onStart(owner)
                if (SecureSession.consumeLockRequest() && !SecureSession.isHandoffActive()) {
                    vaultLockedSignal += 1
                } else if (SecureSession.isHandoffActive()) {
                    // Returning from a system picker/viewer: consume the signal so we stay unlocked.
                    SecureSession.consumeLockRequest()
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                super.onStop(owner)
                SecureSession.onAppBackgrounded()
            }
        })

        setContent {
            KapsulaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var screenType by rememberSaveable { mutableStateOf("lock") }
                    var currentFolderId by rememberSaveable { mutableStateOf<String?>(null) }
                    var activeNoteId by rememberSaveable { mutableStateOf<String?>(null) }
                    var returnFolderId by rememberSaveable { mutableStateOf<String?>(null) }

                    var lockSignal by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(vaultLockedSignal) }
                    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                                lockSignal = vaultLockedSignal
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    androidx.compose.runtime.LaunchedEffect(lockSignal) {
                        if (lockSignal > 0 && screenType != "lock") {
                            app.crypto.clearCachedKey()
                            VaultImageProvider.clearSharedCache(this@MainActivity)
                            SharedMediaTokens.revokeAll()
                            SecureSession.reset()
                            vaultLockedSignal = 0
                            lockSignal = 0
                            screenType = "lock"
                        }
                    }

                    when (screenType) {
                        "lock" -> {
                            LockScreen(
                                activity = this,
                                crypto = app.crypto,
                                onUnlocked = {
                                    app.repository.scheduleSync()
                                    currentFolderId = null
                                    screenType = "browser"
                                }
                            )
                        }
                        "browser" -> {
                            MainScreen(
                                repo = app.repository,
                                importExport = app.importExport,
                                currentFolderId = currentFolderId,
                                onOpenFolder = { folderId ->
                                    currentFolderId = folderId
                                    screenType = "browser"
                                },
                                onOpenNote = { noteId ->
                                    activeNoteId = noteId
                                    returnFolderId = currentFolderId
                                    screenType = "editor"
                                },
                                onOpenSettings = {
                                    returnFolderId = currentFolderId
                                    screenType = "settings"
                                }
                            )
                        }
                        "editor" -> {
                            val noteId = activeNoteId
                            if (noteId != null) {
                                EditorScreen(
                                    repo = app.repository,
                                    importExport = app.importExport,
                                    noteId = noteId,
                                    onBack = {
                                        currentFolderId = returnFolderId
                                        screenType = "browser"
                                    }
                                )
                            } else {
                                screenType = "browser"
                            }
                        }
                        "settings" -> {
                            SettingsScreen(
                                crypto = app.crypto,
                                repo = app.repository,
                                importExport = app.importExport,
                                onBack = {
                                    currentFolderId = returnFolderId
                                    screenType = "browser"
                                }
                            )
                        }
                        else -> screenType = "lock"
                    }
                }
            }
        }
    }

    companion object {
        /** Incremented when the vault must re-lock after returning from background. */
        @Volatile
        var vaultLockedSignal: Int = 0

        fun resetLockSignal() {
            vaultLockedSignal = 0
        }
    }
}
