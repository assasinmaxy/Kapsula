package app.kapsula.ui

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Default privacy hardening for every vault screen:
 *  - Android 13+: disables task-switcher thumbnails via [Activity.setRecentsScreenshotEnabled].
 *  - All API levels: applies [WindowManager.LayoutParams.FLAG_SECURE] while the screen is
 *    active to prevent screenshots, screen recording, and recents previews, clearing it on dispose.
 *  - [forceSecure] is retained for callers that explicitly emphasize sensitive screens
 *    (e.g. showing a recovery key).
 */
@Composable
fun SecureWindowEffect(forceSecure: Boolean = false) {
    val context = LocalContext.current
    val activity = context.findActivity() ?: return

    DisposableEffect(activity, forceSecure) {
        val window = activity.window
        val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (isAndroid13Plus) {
            runCatching { activity.setRecentsScreenshotEnabled(false) }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

@Composable
fun SecureScreenEffect(enabled: Boolean) {
    if (!enabled) return
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

internal tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
