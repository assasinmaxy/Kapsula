package app.kapsula

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kapsula.data.AppPreferences
import app.kapsula.security.SecureSession
import app.kapsula.security.SharedMediaTokens
import app.kapsula.security.VaultImageProvider
import app.kapsula.ui.BiometryOnlyOnboardingDialog
import app.kapsula.ui.EditorScreen
import app.kapsula.ui.KapsulaTheme
import app.kapsula.ui.LockScreen
import app.kapsula.ui.MainScreen
import app.kapsula.ui.SettingsScreen
import app.kapsula.ui.TrashScreen
import app.kapsula.ui.getBiometricStatus
import app.kapsula.ui.launchBiometricPrompt
import app.kapsula.ui.shouldShowBiometryOnlyOnboarding

class MainActivity : FragmentActivity() {
    private var pendingAction by mutableStateOf<PendingLaunchAction?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppPreferences.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as KapsulaApp

        pendingAction = if (savedInstanceState == null) {
            LaunchIntentParser.parse(intent, getString(R.string.shared_note_title))
        } else {
            restorePendingAction(savedInstanceState)
        }

        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val screenLockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    SecureSession.onScreenLocked()
                }
            }
        }
        registerReceiver(screenLockReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                super.onStart(owner)
                if (keyguardManager?.isKeyguardLocked == true || keyguardManager?.isDeviceLocked == true) {
                    SecureSession.onScreenLocked()
                }
                SecureSession.onAppForegrounded()
                if (SecureSession.consumeLockRequest()) {
                    vaultLockedSignal += 1
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                super.onStop(owner)
                if (keyguardManager?.isKeyguardLocked == true || keyguardManager?.isDeviceLocked == true) {
                    SecureSession.onScreenLocked()
                }
                SecureSession.onAppBackgrounded()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                runCatching { unregisterReceiver(screenLockReceiver) }
                super.onDestroy(owner)
            }
        })

        setContent {
            val context = androidx.compose.ui.platform.LocalContext.current
            AppPreferences.ensureInitialized(context)
            val themeMode by AppPreferences.themeModeFlow
                .collectAsState()
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val darkTheme = AppPreferences.resolveDarkTheme(themeMode, systemDark)
            KapsulaTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var screenType by rememberSaveable { mutableStateOf("lock") }
                    var currentFolderId by rememberSaveable { mutableStateOf<String?>(null) }
                    var activeTagFilter by rememberSaveable { mutableStateOf<String?>(null) }
                    var activeNoteId by rememberSaveable { mutableStateOf<String?>(null) }
                    var noteBackStack by rememberSaveable { mutableStateOf(listOf<String>()) }
                    var returnFolderId by rememberSaveable { mutableStateOf<String?>(null) }
                    var openNoteInEdit by rememberSaveable { mutableStateOf(false) }
                    var editorScrollIndex by rememberSaveable { mutableStateOf(0) }
                    var trashFolderId by rememberSaveable { mutableStateOf<String?>(null) }
                    // Screen to return to after a re-lock, so unlocking restores context.
                    var resumeScreen by rememberSaveable { mutableStateOf("browser") }

                    var lockSignal by remember { mutableIntStateOf(vaultLockedSignal) }
                    var showBiometryOnlyOnboarding by rememberSaveable { mutableStateOf(false) }
                    val lifecycleOwner = LocalLifecycleOwner.current
                    // After a process recreation the key is no longer in memory, so
                    // restore the lock screen instead of resuming a working screen
                    // from rememberSaveable without a fresh unlock.
                    LaunchedEffect(Unit) {
                        if (app.crypto.isInitialized() && !app.crypto.isKeyLoaded()) {
                            resumeScreen = "browser"
                            screenType = "lock"
                        }
                    }
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_START -> lockSignal = vaultLockedSignal
                                Lifecycle.Event.ON_RESUME -> {
                                    if (screenType != "lock" && app.crypto.isKeyLoaded()) {
                                        app.repository.requestSyncThrottled()
                                    }
                                }
                                else -> Unit
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    LaunchedEffect(lockSignal) {
                        if (lockSignal > 0 && screenType != "lock") {
                            app.crypto.clearCachedKey()
                            VaultImageProvider.clearSharedCache(this@MainActivity)
                            SharedMediaTokens.revokeAll()
                            SecureSession.reset()
                            vaultLockedSignal = 0
                            lockSignal = 0
                            resumeScreen = screenType
                            if (screenType == "editor") openNoteInEdit = true
                            screenType = "lock"
                        }
                    }

                    DisposableEffect(resumeScreen) {
                        if (resumeScreen == "lock") resumeScreen = "browser"
                        onDispose {}
                    }

                    val activePending = pendingAction
                    LaunchedEffect(screenType, activePending) {
                        if (activePending != null && screenType != "lock" && app.crypto.isKeyLoaded()) {
                            pendingAction = null
                            val result = when (activePending) {
                                is PendingLaunchAction.Share -> runCatching {
                                    app.repository.createNote(null, activePending.title, activePending.content)
                                }
                                PendingLaunchAction.QuickNote -> runCatching {
                                    app.repository.createNote(null, "", "")
                                }
                            }
                            result.onSuccess { created ->
                                currentFolderId = null
                                noteBackStack = emptyList()
                                activeNoteId = created.id
                                returnFolderId = null
                                openNoteInEdit = true
                                editorScrollIndex = 0
                                screenType = "editor"
                            }.onFailure {
                                Toast.makeText(
                                    this@MainActivity,
                                    getString(R.string.share_create_failed),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }

                    LaunchedEffect(screenType) {
                        if (screenType != "lock" &&
                            shouldShowBiometryOnlyOnboarding(
                                isInitialized = app.crypto.isInitialized(),
                                alreadyAsked = app.crypto.biometryOnlyOnboardingAsked,
                                biometricStatus = getBiometricStatus(this@MainActivity)
                            )
                        ) {
                            showBiometryOnlyOnboarding = true
                        }
                    }

                    when (screenType) {
                        "lock" -> {
                            LockScreen(
                                activity = this,
                                crypto = app.crypto,
                                onUnlocked = {
                                    app.repository.scheduleSync()
                                    val target = resumeScreen
                                    resumeScreen = "browser"
                                    screenType = when (target) {
                                        "editor" -> if (activeNoteId != null) "editor" else "browser"
                                        "settings" -> "settings"
                                        "trash" -> "trash"
                                        else -> "browser"
                                    }
                                }
                            )
                        }
                        "browser" -> {
                            MainScreen(
                                repo = app.repository,
                                importExport = app.importExport,
                                currentFolderId = currentFolderId,
                                activeTagFilter = activeTagFilter,
                                onTagFilterChange = { activeTagFilter = it },
                                onOpenFolder = { folderId ->
                                    currentFolderId = folderId
                                    screenType = "browser"
                                },
                                onOpenNote = { noteId ->
                                    noteBackStack = emptyList()
                                    activeNoteId = noteId
                                    returnFolderId = currentFolderId
                                    openNoteInEdit = false
                                    editorScrollIndex = 0
                                    screenType = "editor"
                                },
                                onOpenNewNote = { noteId ->
                                    noteBackStack = emptyList()
                                    activeNoteId = noteId
                                    returnFolderId = currentFolderId
                                    openNoteInEdit = true
                                    editorScrollIndex = 0
                                    screenType = "editor"
                                },
                                onOpenSettings = {
                                    returnFolderId = currentFolderId
                                    screenType = "settings"
                                },
                                onOpenAbout = {
                                    returnFolderId = currentFolderId
                                    screenType = "about"
                                },
                                onOpenTrash = {
                                    trashFolderId = null
                                    screenType = "trash"
                                }
                            )
                        }
                        "trash" -> {
                            TrashScreen(
                                repo = app.repository,
                                currentTrashFolderId = trashFolderId,
                                onOpenTrashFolder = { trashFolderId = it },
                                onBack = {
                                    trashFolderId = null
                                    screenType = "browser"
                                }
                            )
                        }
                        "editor" -> {
                            val noteId = activeNoteId
                            if (noteId != null) {
                                key(noteId) {
                                    EditorScreen(
                                        repo = app.repository,
                                        importExport = app.importExport,
                                        noteId = noteId,
                                        startInEdit = openNoteInEdit,
                                        initialScrollIndex = editorScrollIndex,
                                        onScrollIndexChanged = { editorScrollIndex = it },
                                        onOpenNote = { targetNoteId ->
                                            if (targetNoteId != noteId) {
                                                noteBackStack = noteBackStack + noteId
                                                activeNoteId = targetNoteId
                                                openNoteInEdit = false
                                                editorScrollIndex = 0
                                            }
                                        },
                                        onTagClick = { tag ->
                                            activeTagFilter = tag.trim().removePrefix("#").lowercase().takeIf { it.isNotEmpty() }
                                            currentFolderId = returnFolderId
                                            screenType = "browser"
                                        },
                                        onBack = {
                                            if (noteBackStack.isNotEmpty()) {
                                                activeNoteId = noteBackStack.last()
                                                noteBackStack = noteBackStack.dropLast(1)
                                                openNoteInEdit = false
                                                editorScrollIndex = 0
                                            } else {
                                                currentFolderId = returnFolderId
                                                screenType = "browser"
                                            }
                                        }
                                    )
                                }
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
                        "about" -> {
                            SettingsScreen(
                                crypto = app.crypto,
                                repo = app.repository,
                                importExport = app.importExport,
                                openAboutOnStart = true,
                                onBack = {
                                    currentFolderId = returnFolderId
                                    screenType = "browser"
                                }
                            )
                        }
                        else -> screenType = "lock"
                    }

                    if (showBiometryOnlyOnboarding) {
                        BiometryOnlyOnboardingDialog(
                            onEnable = {
                                app.crypto.biometryOnlyOnboardingAsked = true
                                showBiometryOnlyOnboarding = false
                                launchBiometricPrompt(
                                    activity = this@MainActivity,
                                    title = getString(R.string.biometry_only_confirm_title),
                                    subtitle = getString(R.string.biometry_only_confirm_subtitle),
                                    negativeButtonText = getString(R.string.cancel),
                                    onSuccess = {
                                        app.crypto.biometricEnabled = true
                                        app.crypto.biometryOnly = true
                                    }
                                )
                            },
                            onKeepPin = {
                                app.crypto.biometryOnlyOnboardingAsked = true
                                showBiometryOnlyOnboarding = false
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        LaunchIntentParser.parse(intent, getString(R.string.shared_note_title))?.let {
            pendingAction = it
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        when (val action = pendingAction) {
            is PendingLaunchAction.Share -> {
                outState.putString(STATE_PENDING_KIND, PENDING_KIND_SHARE)
                outState.putString(STATE_PENDING_TITLE, action.title)
                outState.putString(STATE_PENDING_CONTENT, action.content)
            }
            PendingLaunchAction.QuickNote -> {
                outState.putString(STATE_PENDING_KIND, PENDING_KIND_QUICK_NOTE)
            }
            null -> Unit
        }
    }

    private fun restorePendingAction(savedInstanceState: Bundle): PendingLaunchAction? {
        return when (savedInstanceState.getString(STATE_PENDING_KIND)) {
            PENDING_KIND_SHARE -> {
                val title = savedInstanceState.getString(STATE_PENDING_TITLE) ?: getString(R.string.shared_note_title)
                val content = savedInstanceState.getString(STATE_PENDING_CONTENT) ?: return null
                PendingLaunchAction.Share(title = title, content = content)
            }
            PENDING_KIND_QUICK_NOTE -> PendingLaunchAction.QuickNote
            else -> null
        }
    }

    companion object {
        private const val STATE_PENDING_KIND = "pending_launch_kind"
        private const val STATE_PENDING_TITLE = "pending_launch_title"
        private const val STATE_PENDING_CONTENT = "pending_launch_content"
        private const val PENDING_KIND_SHARE = "share"
        private const val PENDING_KIND_QUICK_NOTE = "quick_note"

        /** Incremented when the vault must re-lock after returning from background. */
        @Volatile
        var vaultLockedSignal: Int = 0

        fun resetLockSignal() {
            vaultLockedSignal = 0
        }
    }
}
