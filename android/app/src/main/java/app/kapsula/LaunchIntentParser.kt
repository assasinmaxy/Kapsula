package app.kapsula

import android.content.Intent

sealed class PendingLaunchAction {
    data class Share(val title: String, val content: String) : PendingLaunchAction()
    data object QuickNote : PendingLaunchAction()
}

object LaunchIntentParser {
    const val ACTION_QUICK_NOTE = "app.kapsula.action.QUICK_NOTE"

    fun parse(intent: Intent?, defaultShareTitle: String = "Shared note"): PendingLaunchAction? {
        if (intent == null) return null
        return when (intent.action) {
            ACTION_QUICK_NOTE -> PendingLaunchAction.QuickNote
            Intent.ACTION_SEND -> extractSharedNote(intent, defaultShareTitle)
            else -> null
        }
    }

    fun extractSharedNote(
        intent: Intent?,
        defaultShareTitle: String = "Shared note"
    ): PendingLaunchAction.Share? {
        if (intent == null || intent.action != Intent.ACTION_SEND) return null
        val mimeType = intent.type
        if (mimeType != null && !mimeType.startsWith("text/")) return null

        val rawText = (intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getStringExtra(Intent.EXTRA_TEXT))
            ?.takeIf { it.isNotBlank() }
            ?: return null

        val rawSubject = (intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
            ?: intent.getStringExtra(Intent.EXTRA_SUBJECT))
            ?.trim()
            .orEmpty()

        val title = deriveTitle(rawSubject, rawText, defaultShareTitle)
        return PendingLaunchAction.Share(title = title, content = rawText)
    }

    internal fun deriveTitle(
        subject: String,
        body: String,
        fallbackTitle: String
    ): String {
        val subjectLine = subject.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
        if (!subjectLine.isNullOrEmpty()) {
            return subjectLine.take(120)
        }
        val firstBodyLine = body.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
        if (!firstBodyLine.isNullOrEmpty()) {
            return firstBodyLine.take(80)
        }
        return fallbackTitle.ifBlank { "Shared note" }
    }
}
