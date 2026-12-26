package app.kapsula.sync

import android.util.Log
import app.kapsula.BuildConfig
import app.kapsula.KapsulaApp
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch

/**
 * Receives silent data-only FCM push messages signaling that vault data
 * changed on another device, and registers rotated FCM tokens.
 */
class KapsulaMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        runCatching {
            PushTokenManager.handleRemoteMessageData(applicationContext, message.data)
        }.onFailure { err ->
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Error handling FCM message", err)
            }
        }
    }

    override fun onNewToken(token: String) {
        runCatching {
            val app = applicationContext as? KapsulaApp
            val identity = app?.takeIf { it.crypto.isSyncConfigured() }
                ?.let { "${it.crypto.syncSourceIdentity()}:${it.crypto.getVaultId()}" }
            PushTokenManager.saveToken(applicationContext, token, identity)

            if (app != null && app.crypto.isSyncConfigured()) {
                app.appScope.launch {
                    runCatching {
                        app.repository.registerPushToken(token)
                    }.onFailure { err ->
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Failed to register rotated FCM token", err)
                        }
                    }
                }
            }
        }.onFailure { err ->
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Error handling new FCM token", err)
            }
        }
    }

    companion object {
        private const val TAG = "KapsulaPush"
    }
}
