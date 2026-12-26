package app.kapsula.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink

/** Visual inline token used by the WYSIWYG editor. */
data class InlineSegment(
    val text: String,
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val linkUrl: String? = null,
    val wikiTarget: String? = null,
    val tag: String? = null
)

data class DetailedInlineSegment(
    val segment: InlineSegment,
    val rawStart: Int,
    val rawEnd: Int,
    val rawContentStart: Int,
    val rawContentEnd: Int
)

data class DetailedInlineParse(
    val raw: String,
    val plain: String,
    val segments: List<DetailedInlineSegment>
)

data class EditableLinkMatch(
    val rawStart: Int,
    val rawEnd: Int,
    val title: String,
    val url: String,
    val isAutolink: Boolean
)

/**
 * Parses inline Markdown (`**bold**`, `*italic*`, `<u>underline</u>`, `~~strike~~`,
 * `` `code` ``, `[label](url)`, `<url>`, bare URLs) into plain visible text plus style spans,
 * keeping the raw character ranges so the editor can render formatted text while
 * still editing the underlying Markdown.
 */
object InlineMarkdown {

    private val WIKI_LINK_REGEX = Regex("^\\[\\[([^\\]|\\n]+?)(?:\\|([^\\]\\n]*))?\\]\\]$")
    private val INLINE_LINK_REGEX = Regex("^\\[([^\\]]+)]\\(([^)\\n]+?)(?:\\s+\"([^\"\\n]*)\")?\\)$")
    private val AUTOLINK_REGEX = Regex(
        "^<((?:https?|ftp)://[^\\s<>]+|mailto:[^\\s<>]+|[^\\s<>]+\\.[^\\s<>]+)>$",
        RegexOption.IGNORE_CASE
    )
    private val FULL_REF_LINK_REGEX = Regex("^\\[([^\\]]+)]\\[([^\\]]*)]$")
    private val SHORTCUT_REF_LINK_REGEX = Regex("^\\[([^\\]]+)]$")
    private val HAS_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val URI_SCHEME_PREFIX_REGEX = Regex("^(?:mailto|tel|sms):.*", RegexOption.IGNORE_CASE)
    private val SAFE_EXTERNAL_SCHEMES = setOf("https", "http", "mailto")

    private val TOKEN_REGEX = Regex(
        "(\\[\\[[^\\]\\n]+\\]\\])|" +
            "(\\[[^\\]\\n]+\\]\\([^)\\n]+\\))|" +
            "(\\[[^\\]]+\\]\\[[^\\]]*\\])|" +
            "(\\[[^\\]]+\\](?!\\[|\\())|" +
            "(<u>.*?</u>)|" +
            "(<(?:(?:https?|ftp)://[^\\s<>]+|mailto:[^\\s<>]+|[^\\s<>]+\\.[^\\s<>]+)>)|" +
            "(https?://[^\\s)]+)|" +
            "(\\*\\*[^*]+\\*\\*)|" +
            "(~~[^~]+~~)|" +
            "(`[^`]+`)|" +
            "(\\*[^*\\n]+\\*)|" +
            "((?<![\\p{L}\\p{N}_/:#])#[\\p{L}\\p{N}_][\\p{L}\\p{N}_-]*)"
    )

    fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        if (HAS_SCHEME_REGEX.matches(trimmed) || URI_SCHEME_PREFIX_REGEX.matches(trimmed)) {
            return trimmed
        }
        return "https://$trimmed"
    }

    /**
     * Returns true only when [url] has an explicitly allowed external URI scheme
     * (`https`, `http`, or `mailto`, case-insensitive) and a non-empty target.
     * Rejects `intent`, `file`, `content`, `javascript`, `data`, `tel`, `sms`,
     * blank strings, and any other scheme.
     */
    fun isSafeExternalUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val colonIdx = trimmed.indexOf(':')
        if (colonIdx <= 0) return false
        val scheme = trimmed.substring(0, colonIdx).lowercase()
        if (scheme !in SAFE_EXTERNAL_SCHEMES) return false
        return when (scheme) {
            "http", "https" -> trimmed.startsWith("$scheme://", ignoreCase = true) &&
                trimmed.substring(scheme.length + 3)
                    .substringBefore('/')
                    .substringBefore('?')
                    .substringBefore('#')
                    .isNotBlank()
            "mailto" -> trimmed.substring("mailto:".length).isNotBlank()
            else -> false
        }
    }

    fun formatLinkMarkdown(title: String, url: String): String {
        val cleanUrl = url.trim()
        val cleanTitle = title.trim()
        if (cleanUrl.isEmpty()) return ""
        if (cleanTitle.isEmpty()) {
            val canUseAutolink = !cleanUrl.any { it.isWhitespace() } &&
                !cleanUrl.contains('<') &&
                !cleanUrl.contains('>')
            return if (canUseAutolink) "<$cleanUrl>" else "[$cleanUrl]($cleanUrl)"
        }
        return "[$cleanTitle]($cleanUrl)"
    }

    fun linkDefMap(defs: List<MdLinkDef>): Map<String, String> =
        defs.associate { it.id.trim().lowercase() to it.url }

    fun parseDetailed(
        markdown: String,
        linkDefs: Map<String, String> = emptyMap()
    ): DetailedInlineParse {
        val segments = mutableListOf<DetailedInlineSegment>()
        val plain = StringBuilder()

        fun addPlain(rawStart: Int, rawEnd: Int, text: String) {
            if (text.isEmpty()) return
            val start = plain.length
            plain.append(text)
            segments.add(
                DetailedInlineSegment(
                    segment = InlineSegment(text, start, plain.length),
                    rawStart = rawStart,
                    rawEnd = rawEnd,
                    rawContentStart = rawStart,
                    rawContentEnd = rawEnd
                )
            )
        }

        fun addStyled(
            rawStart: Int, rawEnd: Int, contentStart: Int, contentEnd: Int,
            inner: String, style: InlineSegment
        ) {
            val start = plain.length
            plain.append(inner)
            val seg = style.copy(text = inner, start = start, end = plain.length)
            segments.add(
                DetailedInlineSegment(
                    segment = seg,
                    rawStart = rawStart,
                    rawEnd = rawEnd,
                    rawContentStart = contentStart,
                    rawContentEnd = contentEnd
                )
            )
        }

        var idx = 0
        for (m in TOKEN_REGEX.findAll(markdown)) {
            if (m.range.first > idx) {
                addPlain(idx, m.range.first, markdown.substring(idx, m.range.first))
            }
            val token = m.value
            val rawStart = m.range.first
            val rawEnd = m.range.last + 1
            when {
                token.startsWith("[[") -> {
                    val wiki = WIKI_LINK_REGEX.find(token)
                    if (wiki != null) {
                        val rawTarget = wiki.groupValues[1]
                        val target = rawTarget.trim()
                        val rawDisplay = wiki.groupValues[2]
                        if (target.isEmpty()) {
                            addPlain(rawStart, rawEnd, token)
                        } else if (rawDisplay.isNotEmpty()) {
                            val contentStart = rawStart + 2 + rawTarget.length + 1
                            addStyled(
                                rawStart, rawEnd, contentStart, contentStart + rawDisplay.length,
                                rawDisplay, InlineSegment(rawDisplay, 0, 0, wikiTarget = target)
                            )
                        } else {
                            val contentStart = rawStart + 2
                            addStyled(
                                rawStart, rawEnd, contentStart, contentStart + rawTarget.length,
                                rawTarget, InlineSegment(rawTarget, 0, 0, wikiTarget = target)
                            )
                        }
                    } else {
                        addPlain(rawStart, rawEnd, token)
                    }
                }
                token.startsWith("[") -> {
                    val md = INLINE_LINK_REGEX.find(token)
                    val fullRef = if (md == null) FULL_REF_LINK_REGEX.find(token) else null
                    val shortcutRef = if (md == null && fullRef == null) SHORTCUT_REF_LINK_REGEX.find(token) else null
                    when {
                        md != null -> {
                            val label = md.groupValues[1]
                            val url = md.groupValues[2].trim()
                            if (url.isNotEmpty()) {
                                val contentStart = rawStart + 1
                                addStyled(
                                    rawStart, rawEnd, contentStart, contentStart + label.length,
                                    label, InlineSegment(label, 0, 0, linkUrl = url)
                                )
                            } else {
                                addPlain(rawStart, rawEnd, token)
                            }
                        }
                        fullRef != null -> {
                            val label = fullRef.groupValues[1]
                            val refId = fullRef.groupValues[2].ifBlank { label }.trim().lowercase()
                            val url = linkDefs[refId]
                            if (!url.isNullOrEmpty()) {
                                val contentStart = rawStart + 1
                                addStyled(
                                    rawStart, rawEnd, contentStart, contentStart + label.length,
                                    label, InlineSegment(label, 0, 0, linkUrl = url)
                                )
                            } else {
                                addPlain(rawStart, rawEnd, token)
                            }
                        }
                        shortcutRef != null -> {
                            val label = shortcutRef.groupValues[1]
                            val url = linkDefs[label.trim().lowercase()]
                            if (!url.isNullOrEmpty()) {
                                val contentStart = rawStart + 1
                                addStyled(
                                    rawStart, rawEnd, contentStart, contentStart + label.length,
                                    label, InlineSegment(label, 0, 0, linkUrl = url)
                                )
                            } else {
                                addPlain(rawStart, rawEnd, token)
                            }
                        }
                        else -> addPlain(rawStart, rawEnd, token)
                    }
                }
                token.startsWith("<u>") && token.endsWith("</u>") -> {
                    val inner = token.substring(3, token.length - 4)
                    addStyled(
                        rawStart, rawEnd, rawStart + 3, rawStart + 3 + inner.length,
                        inner, InlineSegment(inner, 0, 0, underline = true)
                    )
                }
                token.startsWith("<") && token.endsWith(">") -> {
                    val auto = AUTOLINK_REGEX.find(token)
                    if (auto != null) {
                        val url = auto.groupValues[1]
                        val contentStart = rawStart + 1
                        addStyled(
                            rawStart, rawEnd, contentStart, contentStart + url.length,
                            url, InlineSegment(url, 0, 0, linkUrl = url)
                        )
                    } else {
                        addPlain(rawStart, rawEnd, token)
                    }
                }
                token.startsWith("http://") || token.startsWith("https://") -> {
                    addStyled(
                        rawStart, rawEnd, rawStart, rawEnd,
                        token, InlineSegment(token, 0, 0, linkUrl = token)
                    )
                }
                token.startsWith("**") && token.endsWith("**") -> {
                    val inner = token.substring(2, token.length - 2)
                    addStyled(
                        rawStart, rawEnd, rawStart + 2, rawStart + 2 + inner.length,
                        inner, InlineSegment(inner, 0, 0, bold = true)
                    )
                }
                token.startsWith("~~") && token.endsWith("~~") -> {
                    val inner = token.substring(2, token.length - 2)
                    addStyled(
                        rawStart, rawEnd, rawStart + 2, rawStart + 2 + inner.length,
                        inner, InlineSegment(inner, 0, 0, strike = true)
                    )
                }
                token.startsWith("`") && token.endsWith("`") -> {
                    val inner = token.substring(1, token.length - 1)
                    addStyled(
                        rawStart, rawEnd, rawStart + 1, rawStart + 1 + inner.length,
                        inner, InlineSegment(inner, 0, 0, code = true)
                    )
                }
                token.startsWith("*") && token.endsWith("*") -> {
                    val inner = token.substring(1, token.length - 1)
                    addStyled(
                        rawStart, rawEnd, rawStart + 1, rawStart + 1 + inner.length,
                        inner, InlineSegment(inner, 0, 0, italic = true)
                    )
                }
                token.startsWith("#") && token.length > 1 -> {
                    val tagName = token.substring(1)
                    addStyled(
                        rawStart, rawEnd, rawStart, rawEnd,
                        token, InlineSegment(token, 0, 0, tag = tagName)
                    )
                }
                else -> addPlain(rawStart, rawEnd, token)
            }
            idx = rawEnd
        }
        if (idx < markdown.length) {
            addPlain(idx, markdown.length, markdown.substring(idx))
        }
        return DetailedInlineParse(markdown, plain.toString(), segments)
    }

    /** Builds a styled [AnnotatedString] over the plain text view of [parse]. */
    fun styledPlain(
        parse: DetailedInlineParse,
        linkColor: Color,
        codeBackground: Color,
        onLinkClick: ((String) -> Unit)? = null,
        onWikiLinkClick: ((String) -> Unit)? = null,
        onTagClick: ((String) -> Unit)? = null
    ): AnnotatedString = buildAnnotatedString {
        parse.segments.forEach { detailed ->
            val seg = detailed.segment
            val start = length
            append(seg.text)
            val end = length
            if (end <= start) return@forEach
            var span = SpanStyle()
            if (seg.bold) span = span.copy(fontWeight = FontWeight.Bold)
            if (seg.italic) span = span.copy(fontStyle = FontStyle.Italic)
            if (seg.underline) span = span.copy(textDecoration = TextDecoration.Underline)
            if (seg.strike) span = span.copy(textDecoration = TextDecoration.LineThrough)
            if (seg.code) span = span.copy(fontFamily = FontFamily.Monospace, background = codeBackground)
            val isLink = !seg.linkUrl.isNullOrEmpty() || !seg.wikiTarget.isNullOrEmpty()
            if (isLink) {
                span = span.copy(color = linkColor, textDecoration = TextDecoration.Underline)
            } else if (!seg.tag.isNullOrEmpty()) {
                span = span.copy(
                    color = linkColor,
                    fontWeight = FontWeight.Medium,
                    background = linkColor.copy(alpha = 0.12f)
                )
            }
            if (span != SpanStyle()) addStyle(span, start, end)
            if (!seg.linkUrl.isNullOrEmpty()) {
                val url = normalizeUrl(seg.linkUrl)
                val link = LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(
                        style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                    ),
                    linkInteractionListener = { onLinkClick?.invoke(url) }
                )
                addLink(link, start, end)
            } else if (!seg.wikiTarget.isNullOrEmpty()) {
                val target = seg.wikiTarget
                val link = LinkAnnotation.Clickable(
                    tag = "wiki:$target",
                    styles = TextLinkStyles(
                        style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                    ),
                    linkInteractionListener = { onWikiLinkClick?.invoke(target) }
                )
                addLink(link, start, end)
            } else if (!seg.tag.isNullOrEmpty()) {
                val tag = seg.tag
                val link = LinkAnnotation.Clickable(
                    tag = "tag:$tag",
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            fontWeight = FontWeight.Medium,
                            background = linkColor.copy(alpha = 0.12f)
                        )
                    ),
                    linkInteractionListener = { onTagClick?.invoke(tag) }
                )
                addLink(link, start, end)
            }
        }
    }

    fun render(
        markdown: String,
        linkColor: Color,
        codeBackground: Color,
        onLinkClick: ((String) -> Unit)? = null,
        linkDefs: Map<String, String> = emptyMap(),
        onWikiLinkClick: ((String) -> Unit)? = null,
        onTagClick: ((String) -> Unit)? = null
    ): AnnotatedString = styledPlain(
        parseDetailed(markdown, linkDefs),
        linkColor,
        codeBackground,
        onLinkClick,
        onWikiLinkClick,
        onTagClick
    )

    /**
     * Returns normalized (lowercase) `#tag` names (without leading `#`) found in [markdown],
     * excluding Markdown headings (`# Title`, `## Heading`), fenced/indented code blocks,
     * inline code, and URLs.
     */
    fun extractTags(markdown: String): Set<String> {
        if (markdown.isBlank()) return emptySet()
        val tags = linkedSetOf<String>()
        fun collectFromInline(text: String) {
            if (!text.contains('#')) return
            parseDetailed(text).segments.forEach { detailed ->
                val t = detailed.segment.tag?.trim()?.lowercase()
                if (!t.isNullOrEmpty()) tags.add(t)
            }
        }
        val blocks = MarkdownDocument.parse(markdown)
        for (block in blocks) {
            when (block.kind) {
                BlockKind.CODE,
                BlockKind.IMAGE,
                BlockKind.AUDIO,
                BlockKind.DIVIDER -> Unit
                BlockKind.BULLET,
                BlockKind.NUMBERED,
                BlockKind.CHECKLIST -> block.listItems().forEach { collectFromInline(it.text) }
                BlockKind.TABLE -> {
                    block.table?.let { t ->
                        t.header.forEach { collectFromInline(it) }
                        t.rows.forEach { row -> row.forEach { collectFromInline(it) } }
                    }
                }
                else -> collectFromInline(block.text)
            }
        }
        return tags
    }

    /** Returns normalized (trimmed, lowercase) wiki-link target titles found in [markdown]. */
    fun extractWikiLinkTargets(markdown: String): Set<String> =
        parseDetailed(markdown).segments
            .mapNotNull { it.segment.wikiTarget?.trim()?.lowercase()?.takeIf { t -> t.isNotEmpty() } }
            .toSet()

    /** Returns the wiki-link target if [caret] in [markdown] is inside a `[[...]]` token. */
    fun wikiLinkAt(markdown: String, caret: Int): String? {
        val pos = caret.coerceIn(0, markdown.length)
        return parseDetailed(markdown).segments
            .firstOrNull { !it.segment.wikiTarget.isNullOrEmpty() && pos in it.rawStart..it.rawEnd }
            ?.segment?.wikiTarget
    }

    /** Returns the editable link at [caret] in [markdown], preferring a link strictly containing [caret]. */
    fun linkAt(
        markdown: String,
        caret: Int,
        linkDefs: Map<String, String> = emptyMap()
    ): EditableLinkMatch? {
        val pos = caret.coerceIn(0, markdown.length)
        val linkSegments = parseDetailed(markdown, linkDefs).segments
            .filter { !it.segment.linkUrl.isNullOrEmpty() }
        val hit = linkSegments.firstOrNull { pos > it.rawStart && pos < it.rawEnd }
            ?: linkSegments.firstOrNull { pos in it.rawStart..it.rawEnd }
            ?: return null
        val url = hit.segment.linkUrl ?: return null
        val rawToken = markdown.substring(hit.rawStart, hit.rawEnd)
        val isAutolink = rawToken.startsWith("<") && rawToken.endsWith(">")
        val isBareUrl = hit.rawStart == hit.rawContentStart && hit.rawEnd == hit.rawContentEnd
        val title = if (isAutolink || isBareUrl) "" else hit.segment.text
        return EditableLinkMatch(
            rawStart = hit.rawStart,
            rawEnd = hit.rawEnd,
            title = title,
            url = url,
            isAutolink = isAutolink
        )
    }

    /** Replaces [match] in [markdown] with formatted link markdown and returns `(updatedText, newCaret)`. */
    fun replaceLink(
        markdown: String,
        match: EditableLinkMatch,
        newTitle: String,
        newUrl: String
    ): Pair<String, Int> {
        val formatted = formatLinkMarkdown(newTitle, newUrl)
        if (formatted.isEmpty()) return markdown to match.rawEnd.coerceIn(0, markdown.length)
        val start = match.rawStart.coerceIn(0, markdown.length)
        val end = match.rawEnd.coerceIn(start, markdown.length)
        val updated = markdown.substring(0, start) + formatted + markdown.substring(end)
        return updated to (start + formatted.length)
    }

    /** Offset mapping between raw Markdown offsets and visible plain-text offsets. */
    fun offsetMapping(parse: DetailedInlineParse): OffsetMapping {
        val segments = parse.segments
        val plainLength = parse.plain.length
        return object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val original = offset.coerceIn(0, parse.raw.length)
                for (seg in segments) {
                    if (original < seg.rawContentStart) return seg.segment.start
                    if (original <= seg.rawContentEnd) {
                        return seg.segment.start + (original - seg.rawContentStart)
                    }
                }
                return plainLength
            }

            override fun transformedToOriginal(offset: Int): Int {
                val transformed = offset.coerceIn(0, plainLength)
                for (seg in segments) {
                    val isLink = !seg.segment.linkUrl.isNullOrEmpty() || !seg.segment.wikiTarget.isNullOrEmpty()
                    if (transformed < seg.segment.start) return seg.rawStart
                    if (transformed == seg.segment.start && isLink) {
                        return seg.rawStart
                    }
                    if (transformed < seg.segment.end) {
                        return seg.rawContentStart + (transformed - seg.segment.start)
                    }
                    if (transformed == seg.segment.end) {
                        return if (isLink) seg.rawEnd else seg.rawContentEnd
                    }
                }
                return segments.lastOrNull()?.let { last ->
                    val isLink = !last.segment.linkUrl.isNullOrEmpty() || !last.segment.wikiTarget.isNullOrEmpty()
                    if (isLink) last.rawEnd else last.rawContentEnd
                } ?: parse.raw.length
            }
        }
    }
}

/**
 * Shows inline Markdown as formatted text while editing: markers are hidden,
 * spans are styled, and cursor positions map back to the raw Markdown source.
 */
class MarkdownInlineVisualTransformation(
    private val linkColor: Color,
    private val codeBackground: Color,
    private val linkDefs: Map<String, String> = emptyMap()
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val parse = InlineMarkdown.parseDetailed(text.text, linkDefs)
        val styled = InlineMarkdown.styledPlain(parse, linkColor, codeBackground)
        return TransformedText(styled, InlineMarkdown.offsetMapping(parse))
    }
}

data class WikiAutocompleteMatch(
    val startIndex: Int,
    val endIndex: Int,
    val query: String
)

object WikiLinkAutocomplete {
    fun activeQuery(raw: String, caret: Int): WikiAutocompleteMatch? {
        val pos = caret.coerceIn(0, raw.length)
        val beforeCaret = raw.substring(0, pos)
        val openIdx = beforeCaret.lastIndexOf("[[")
        if (openIdx < 0) return null
        val afterOpen = beforeCaret.substring(openIdx + 2)
        if (afterOpen.contains("]]") || afterOpen.contains('\n') || afterOpen.contains('|')) {
            return null
        }
        return WikiAutocompleteMatch(startIndex = openIdx, endIndex = pos, query = afterOpen)
    }

    fun filterSuggestions(titles: List<String>, query: String, limit: Int = 8): List<String> {
        val q = query.trim().lowercase()
        return titles
            .asSequence()
            .filter { it.isNotBlank() && (q.isEmpty() || it.lowercase().contains(q)) }
            .distinct()
            .take(limit)
            .toList()
    }

    fun applySuggestion(raw: String, match: WikiAutocompleteMatch, selectedTitle: String): Pair<String, Int> {
        val consumeClosing = if (raw.startsWith("]]", match.endIndex)) 2 else 0
        val inserted = "[[$selectedTitle]]"
        val updated = raw.substring(0, match.startIndex) + inserted + raw.substring(match.endIndex + consumeClosing)
        val newCaret = match.startIndex + inserted.length
        return updated to newCaret
    }
}
