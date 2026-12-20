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
    val linkUrl: String? = null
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

/**
 * Parses inline Markdown (`**bold**`, `*italic*`, `<u>underline</u>`, `~~strike~~`,
 * `` `code` ``, `[label](url)`, bare URLs) into plain visible text plus style spans,
 * keeping the raw character ranges so the editor can render formatted text while
 * still editing the underlying Markdown.
 */
object InlineMarkdown {

    private val INLINE_LINK_REGEX = Regex("^\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)$")
    private val FULL_REF_LINK_REGEX = Regex("^\\[([^\\]]+)]\\[([^\\]]*)]$")
    private val SHORTCUT_REF_LINK_REGEX = Regex("^\\[([^\\]]+)]$")

    private val TOKEN_REGEX = Regex(
        "(\\[[^\\]]+\\]\\(https?://[^)\\s]+\\))|" +
            "(\\[[^\\]]+\\]\\[[^\\]]*\\])|" +
            "(\\[[^\\]]+\\](?!\\[|\\())|" +
            "(https?://[^\\s)]+)|" +
            "(<u>.*?</u>)|" +
            "(\\*\\*[^*]+\\*\\*)|" +
            "(~~[^~]+~~)|" +
            "(`[^`]+`)|" +
            "(\\*[^*\\n]+\\*)"
    )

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
                token.startsWith("[") -> {
                    val md = INLINE_LINK_REGEX.find(token)
                    val fullRef = if (md == null) FULL_REF_LINK_REGEX.find(token) else null
                    val shortcutRef = if (md == null && fullRef == null) SHORTCUT_REF_LINK_REGEX.find(token) else null
                    when {
                        md != null -> {
                            val label = md.groupValues[1]
                            val url = md.groupValues[2]
                            val contentStart = rawStart + 1
                            addStyled(
                                rawStart, rawEnd, contentStart, contentStart + label.length,
                                label, InlineSegment(label, 0, 0, linkUrl = url)
                            )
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
                token.startsWith("http://") || token.startsWith("https://") -> {
                    addStyled(
                        rawStart, rawEnd, rawStart, rawEnd,
                        token, InlineSegment(token, 0, 0, linkUrl = token)
                    )
                }
                token.startsWith("<u>") && token.endsWith("</u>") -> {
                    val inner = token.substring(3, token.length - 4)
                    addStyled(
                        rawStart, rawEnd, rawStart + 3, rawStart + 3 + inner.length,
                        inner, InlineSegment(inner, 0, 0, underline = true)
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
        onLinkClick: ((String) -> Unit)? = null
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
            if (!seg.linkUrl.isNullOrEmpty()) {
                span = span.copy(color = linkColor, textDecoration = TextDecoration.Underline)
            }
            if (span != SpanStyle()) addStyle(span, start, end)
            if (!seg.linkUrl.isNullOrEmpty()) {
                val url = seg.linkUrl
                val link = LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(
                        style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                    ),
                    linkInteractionListener = { onLinkClick?.invoke(url) }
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
        linkDefs: Map<String, String> = emptyMap()
    ): AnnotatedString = styledPlain(parseDetailed(markdown, linkDefs), linkColor, codeBackground, onLinkClick)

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
                    if (transformed < seg.segment.start) return seg.rawContentStart
                    if (transformed < seg.segment.end) {
                        return seg.rawContentStart + (transformed - seg.segment.start)
                    }
                    if (transformed == seg.segment.end) {
                        return seg.rawContentStart + (transformed - seg.segment.start)
                    }
                }
                return segments.lastOrNull()?.rawContentEnd ?: parse.raw.length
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
