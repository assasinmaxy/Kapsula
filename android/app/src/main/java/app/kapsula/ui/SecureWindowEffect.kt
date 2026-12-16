package app.kapsula.ui

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Default privacy hardening for every vault screen:
 *  - Android 13+: disables task-switcher thumbnails via the system API.
 *  - Older releases: applies FLAG_SECURE, since they have no per-activity preview opt-out.
 *  - Any explicit [forceSecure] (e.g. showing a recovery key) applies FLAG_SECURE on all versions.
 */
@Composable
fun SecureWindowEffect(forceSecure: Boolean = false) {
    val context = LocalContext.current
    val activity = context.findActivity() ?: return

    DisposableEffect(activity, forceSecure) {
        val window = activity.window
        val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (isAndroid13Plus && !forceSecure) {
            runCatching { activity.setRecentsScreenshotEnabled(false) }
        }
        val shouldApplyFlagSecure = forceSecure || !isAndroid13Plus
        if (shouldApplyFlagSecure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (shouldApplyFlagSecure) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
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
