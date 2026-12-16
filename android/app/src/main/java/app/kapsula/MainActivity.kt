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
                        else -> {
                            screenType = "lock"
                        }
                    }
                }
            }
        }
    }
}
