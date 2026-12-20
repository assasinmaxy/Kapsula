package app.kapsula.data

import app.kapsula.data.repo.TemplateItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure helpers for substituting template placeholders (`{{date}}`, `{{time}}`, `{{title}}`)
 * and filtering template lists. Unknown placeholders are preserved intact.
 */
object TemplatePlaceholders {
    private val PLACEHOLDER_REGEX = Regex("\\{\\{([A-Za-z0-9_]+)\\}\\}")

    fun formatDate(nowMillis: Long, locale: Locale = Locale.getDefault()): String {
        return SimpleDateFormat("yyyy-MM-dd", locale).format(Date(nowMillis))
    }

    fun formatTime(nowMillis: Long, locale: Locale = Locale.getDefault()): String {
        return SimpleDateFormat("HH:mm", locale).format(Date(nowMillis))
    }

    /**
     * Substitutes `{{date}}`, `{{time}}`, and `{{title}}` in [input].
     * Unknown placeholders (e.g. `{{author}}`, `{{unknown}}`) are kept intact.
     */
    fun substitute(
        input: String,
        title: String,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        if (!input.contains("{{")) return input
        val dateStr = formatDate(nowMillis, locale)
        val timeStr = formatTime(nowMillis, locale)
        return PLACEHOLDER_REGEX.replace(input) { match ->
            when (match.groupValues[1].lowercase(Locale.ROOT)) {
                "date" -> dateStr
                "time" -> timeStr
                "title" -> title
                else -> match.value
            }
        }
    }

    /**
     * Resolves the pre-filled note title when creating a note from a template.
     * Uses [titlePattern] when non-blank, otherwise falls back to [templateName].
     * Expands `{{date}}` and `{{time}}` if present, keeping other placeholders intact.
     */
    fun resolveDefaultTitle(
        templateName: String,
        titlePattern: String,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        val raw = titlePattern.trim().ifEmpty { templateName.trim() }
        if (!raw.contains("{{")) return raw
        val dateStr = formatDate(nowMillis, locale)
        val timeStr = formatTime(nowMillis, locale)
        return PLACEHOLDER_REGEX.replace(raw) { match ->
            when (match.groupValues[1].lowercase(Locale.ROOT)) {
                "date" -> dateStr
                "time" -> timeStr
                else -> match.value
            }
        }
    }

    /**
     * Filters [templates] by [query] matching name, titlePattern, or content (case-insensitive).
     */
    fun filterTemplates(templates: List<TemplateItem>, query: String): List<TemplateItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return templates
        return templates.filter {
            it.name.contains(trimmed, ignoreCase = true) ||
                it.titlePattern.contains(trimmed, ignoreCase = true) ||
                it.content.contains(trimmed, ignoreCase = true)
        }
    }
}
