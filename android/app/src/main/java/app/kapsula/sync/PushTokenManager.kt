package app.kapsula.sync

import android.content.Context
import android.util.Log
import app.kapsula.BuildConfig
import app.kapsula.KapsulaApp
import app.kapsula.data.repo.VaultRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Manages optional Firebase Cloud Messaging (FCM) initialization, token
 * registration/unregistration, and silent sync-change message handling.
 *
 * Works safely when google-services.json is absent: if Firebase is neither
 * auto-initialized nor configured via optional string resources, all FCM
 * operations become no-ops and existing pull/periodic sync continues unchanged.
 */
object PushTokenManager {
    private const val TAG = "KapsulaPush"
    private const val PREFS_NAME = "kapsula_push_prefs"
    private const val KEY_LAST_TOKEN = "last_fcm_token"
    private const val KEY_LAST_IDENTITY = "last_fcm_identity"

    const val MESSAGE_TYPE_SYNC_CHANGED = "sync_changed"

    /**
     * Returns true if Firebase is already initialized or can be initialized
     * from optional google-services string resources. Never throws.
     */
    fun isFcmConfigured(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        val alreadyInitialized = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }
            .getOrDefault(false)
        if (alreadyInitialized) return true

        val appId = readStringResource(appContext, "google_app_id")
        val apiKey = readStringResource(appContext, "google_api_key")
        val senderId = readStringResource(appContext, "gcm_defaultSenderId")
        val projectId = readStringResource(appContext, "project_id")

        if (appId.isNullOrBlank() || apiKey.isNullOrBlank() ||
            senderId.isNullOrBlank() || projectId.isNullOrBlank()
        ) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "FCM is not configured (missing Firebase resource values)")
            }
            return false
        }

        return runCatching {
            val options = FirebaseOptions.Builder()
                .setApplicationId(appId)
                .setApiKey(apiKey)
                .setGcmSenderId(senderId)
                .setProjectId(projectId)
                .build()
            FirebaseApp.initializeApp(appContext, options) != null ||
                FirebaseApp.getApps(appContext).isNotEmpty()
        }.onFailure { err ->
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Failed to initialize FirebaseApp", err)
            }
        }.getOrDefault(false)
    }

    /**
     * Fetches the current FCM registration token and registers it with the
     * active sync backend if FCM is configured and sync is enabled.
     */
    suspend fun requestAndRegisterToken(context: Context, repository: VaultRepository) {
        val appContext = context.applicationContext ?: context
        val crypto = (appContext as? KapsulaApp)?.crypto ?: return
        if (!crypto.isSyncConfigured()) return
        if (!isFcmConfigured(appContext)) return

        val token = fetchCurrentToken() ?: return
        val identity = "${crypto.syncSourceIdentity()}:${crypto.getVaultId()}"
        val result = runCatching { repository.registerPushToken(token) }
            .getOrElse { Result.failure(it) }
        result.fold(
            onSuccess = {
                saveToken(appContext, token, identity)
            },
            onFailure = { err ->
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Failed to register FCM token: ${err.message}")
                }
            }
        )
    }

    /**
     * Unregisters the last persisted FCM token from the backend, if any.
     */
    suspend fun unregisterTokenIfNeeded(context: Context, repository: VaultRepository) {
        val appContext = context.applicationContext ?: context
        val lastToken = getLastToken(appContext) ?: return
        val result = runCatching { repository.unregisterPushToken(lastToken) }
            .getOrElse { Result.failure(it) }
        result.fold(
            onSuccess = {
                clearSavedToken(appContext)
            },
            onFailure = { err ->
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Failed to unregister FCM token: ${err.message}")
                }
            }
        )
    }

    /**
     * Handles data payload from a silent FCM message.
     * Returns true if a sync was triggered for a `sync_changed` event.
     */
    fun handleRemoteMessageData(
        context: Context,
        data: Map<String, String>,
        enqueueSync: (Context) -> Unit = { SyncWorker.enqueueKeep(it) }
    ): Boolean {
        if (data["type"] != MESSAGE_TYPE_SYNC_CHANGED) return false
        runCatching { enqueueSync(context) }
            .onFailure { err ->
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Failed to enqueue sync from push", err)
                }
            }
        return true
    }

    fun saveToken(context: Context, token: String, identity: String? = null) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return
        val prefs = (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString(KEY_LAST_TOKEN, trimmed)
            if (identity != null) {
                putString(KEY_LAST_IDENTITY, identity)
            }
            apply()
        }
    }

    fun getLastToken(context: Context): String? {
        val prefs = (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_TOKEN, null)?.takeIf { it.isNotBlank() }
    }

    fun clearSavedToken(context: Context) {
        val prefs = (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_LAST_TOKEN).remove(KEY_LAST_IDENTITY).apply()
    }

    private suspend fun fetchCurrentToken(): String? = runCatching {
        suspendCancellableCoroutine<String?> { cont ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!cont.isActive) return@addOnCompleteListener
                if (task.isSuccessful) {
                    cont.resume(task.result?.takeIf { it.isNotBlank() })
                } else {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "FCM token fetch failed", task.exception)
                    }
                    cont.resume(null)
                }
            }
        }
    }.onFailure { err ->
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "FCM token request threw", err)
        }
    }.getOrNull()

    private fun readStringResource(context: Context, name: String): String? {
        return runCatching {
            val resId = context.resources.getIdentifier(name, "string", context.packageName)
            if (resId == 0) null else context.getString(resId).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
