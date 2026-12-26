package app.kapsula.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineMarkdownTest {

    @Test
    fun parsesInlineStylesAndKeepsPlainText() {
        val parse = InlineMarkdown.parseDetailed("Hello **bold** and *italic* and `code`")
        assertEquals("Hello bold and italic and code", parse.plain)
        assertTrue(parse.segments.any { it.segment.bold && it.segment.text == "bold" })
        assertTrue(parse.segments.any { it.segment.italic && it.segment.text == "italic" })
        assertTrue(parse.segments.any { it.segment.code && it.segment.text == "code" })
    }

    @Test
    fun rendersUnderlineStrikeLinksAndPlainUrlsWithoutMarkers() {
        val parse = InlineMarkdown.parseDetailed("<u>under</u> ~~gone~~ [site](https://openclaw.ai) https://example.com")
        assertTrue(parse.segments.any { it.segment.underline && it.segment.text == "under" })
        assertTrue(parse.segments.any { it.segment.strike && it.segment.text == "gone" })
        val linkSegments = parse.segments.filter { !it.segment.linkUrl.isNullOrEmpty() }
        assertEquals(2, linkSegments.size)
        assertEquals("site", linkSegments[0].segment.text)
        assertEquals("https://openclaw.ai", linkSegments[0].segment.linkUrl)
        assertFalse(parse.plain.contains("**"))
        assertFalse(parse.plain.contains("<u>"))
        assertFalse(parse.plain.contains("](https"))
    }

    @Test
    fun offsetMappingRoundTripsContentOffsetsAcrossMarkers() {
        val raw = "A **bold** B"
        val parse = InlineMarkdown.parseDetailed(raw)
        val mapping = InlineMarkdown.offsetMapping(parse)
        // Raw offset 0 -> plain 0; raw offset 4 (inside "bold") -> plain 2;
        // raw offset 8 (the closing marker) -> plain 6 (end of "Bold").
        assertEquals(0, mapping.originalToTransformed(0))
        assertEquals(2, mapping.originalToTransformed(4))
        assertEquals(6, mapping.originalToTransformed(8))
        // Start of plain bold text maps to the first content character after "**".
        assertEquals(2, mapping.originalToTransformed(2))
        assertEquals(2, mapping.transformedToOriginal(2))
        assertEquals(0, mapping.transformedToOriginal(0))
        val rawLength = raw.length
        val plainLength = parse.plain.length
        assertEquals(plainLength, mapping.originalToTransformed(rawLength))
        assertEquals(rawLength, mapping.transformedToOriginal(plainLength))
    }

    @Test
    fun visualTransformationHidesMarkersForTheUser() {
        val transformation = MarkdownInlineVisualTransformation(Color.Blue, Color.LightGray)
        val transformed = transformation.filter(androidx.compose.ui.text.AnnotatedString("**Bold** text"))
        assertEquals("Bold text", transformed.text.text)
        assertEquals(9, transformed.text.length)
    }

    @Test
    fun renderedAnnotatedStringContainsNoRawMarkdownHowevers() {
        val rendered = InlineMarkdown.render(
            markdown = "Title **bold** and [link](https://example.com)",
            linkColor = Color.Blue,
            codeBackground = Color.LightGray
        )
        assertEquals("Title bold and link", rendered.text)
    }

    @Test
    fun parsesAndRendersReferenceLinksWithDefinitions() {
        val defs = mapOf(
            "docs" to "https://kapsula.app/docs",
            "guide" to "https://kapsula.app/guide",
            "home" to "https://kapsula.app"
        )
        val parse = InlineMarkdown.parseDetailed(
            "See [Docs][docs], [Guide][], and [Home] or [missing][nope].",
            linkDefs = defs
        )
        assertEquals("See Docs, Guide, and Home or [missing][nope].", parse.plain)
        val links = parse.segments.filter { !it.segment.linkUrl.isNullOrEmpty() }
        assertEquals(3, links.size)
        assertEquals("Docs", links[0].segment.text)
        assertEquals("https://kapsula.app/docs", links[0].segment.linkUrl)
        assertEquals("Guide", links[1].segment.text)
        assertEquals("https://kapsula.app/guide", links[1].segment.linkUrl)
        assertEquals("Home", links[2].segment.text)
        assertEquals("https://kapsula.app", links[2].segment.linkUrl)

        val rendered = InlineMarkdown.render(
            markdown = "Open [Docs][DOCS]",
            linkColor = Color.Blue,
            codeBackground = Color.LightGray,
            linkDefs = defs
        )
        assertEquals("Open Docs", rendered.text)
    }

    @Test
    fun referenceLinkOffsetMappingHidesReferenceId() {
        val raw = "Go [site][1] now"
        val parse = InlineMarkdown.parseDetailed(raw, mapOf("1" to "https://example.com"))
        assertEquals("Go site now", parse.plain)
        val mapping = InlineMarkdown.offsetMapping(parse)
        assertEquals(0, mapping.originalToTransformed(0))
        // Inside "site" (raw index 4 -> 'i') maps to plain index 3 + 1 = 4
        assertEquals(4, mapping.originalToTransformed(5))
        assertEquals(parse.plain.length, mapping.originalToTransformed(raw.length))
    }

    @Test
    fun parsesWikiLinksWithAndWithoutDisplayText() {
        val parse = InlineMarkdown.parseDetailed("See [[Project Plan]] and [[Meeting Notes|yesterday's notes]].")
        assertEquals("See Project Plan and yesterday's notes.", parse.plain)
        val wikis = parse.segments.filter { !it.segment.wikiTarget.isNullOrEmpty() }
        assertEquals(2, wikis.size)
        assertEquals("Project Plan", wikis[0].segment.text)
        assertEquals("Project Plan", wikis[0].segment.wikiTarget)
        assertEquals("yesterday's notes", wikis[1].segment.text)
        assertEquals("Meeting Notes", wikis[1].segment.wikiTarget)
        assertFalse(parse.plain.contains("[["))
        assertFalse(parse.plain.contains("]]"))
    }

    @Test
    fun wikiLinkTrimsTargetAndIgnoresBlankOrCode() {
        val parse = InlineMarkdown.parseDetailed("[[  Trimmed Title  |alias]] and [[   ]] and `[[Code Link]]`")
        assertEquals("alias and [[   ]] and [[Code Link]]", parse.plain)
        val wikis = parse.segments.filter { !it.segment.wikiTarget.isNullOrEmpty() }
        assertEquals(1, wikis.size)
        assertEquals("Trimmed Title", wikis[0].segment.wikiTarget)
        assertEquals("alias", wikis[0].segment.text)
    }

    @Test
    fun wikiLinkOffsetMappingRoundTripsContent() {
        val raw = "Go [[Target|Alias]]!"
        val parse = InlineMarkdown.parseDetailed(raw)
        assertEquals("Go Alias!", parse.plain)
        val mapping = InlineMarkdown.offsetMapping(parse)
        // "Alias" starts at raw index 12 ("Go [[Target|" is 12 chars) -> plain index 3
        assertEquals(3, mapping.originalToTransformed(12))
        assertEquals(5, mapping.originalToTransformed(14))
        // At the plain->link boundary the mapping follows the same convention as
        // other inline markers (see offsetMappingRoundTripsContentOffsetsAcrossMarkers):
        // plain index 3 (end of "Go ") maps to raw index 3 (start of "[["), while the
        // first character inside the link display ("A" at plain 3 -> raw 12) is reachable
        // from raw 12 and deeper offsets round-trip inside the link text.
        assertEquals(3, mapping.transformedToOriginal(3))
        assertEquals(14, mapping.transformedToOriginal(5))
        assertEquals(13, mapping.transformedToOriginal(4))
        assertEquals(parse.plain.length, mapping.originalToTransformed(raw.length))
        assertEquals(raw.length, mapping.transformedToOriginal(parse.plain.length))
    }

    @Test
    fun rendersWikiLinkAsClickableAnnotation() {
        val rendered = InlineMarkdown.render(
            markdown = "Open [[Roadmap|the roadmap]]",
            linkColor = Color.Blue,
            codeBackground = Color.LightGray,
            onWikiLinkClick = {}
        )
        assertEquals("Open the roadmap", rendered.text)
        val links = rendered.getLinkAnnotations(0, rendered.length)
        assertEquals(1, links.size)
        val clickable = links[0].item as LinkAnnotation.Clickable
        assertEquals("wiki:Roadmap", clickable.tag)
    }

    @Test
    fun extractsNormalizedWikiLinkTargetsAndDetectsCaretTarget() {
        val md = "Link [[First Note]] and [[  second note |Second]] and `[[Ignored]]`"
        val targets = InlineMarkdown.extractWikiLinkTargets(md)
        assertEquals(setOf("first note", "second note"), targets)

        assertEquals("First Note", InlineMarkdown.wikiLinkAt(md, 8))
        assertEquals("second note", InlineMarkdown.wikiLinkAt(md, 30))
        assertNull(InlineMarkdown.wikiLinkAt(md, 1))
        assertNull(InlineMarkdown.wikiLinkAt(md, md.length - 3))
    }

    @Test
    fun markdownDocumentSerializesWikiLinksUnchanged() {
        val md = "# Heading\n\nSee [[Note A]] and [[Note B|alias]].\n\n- [[List Link]]"
        val blocks = MarkdownDocument.parse(md)
        val serialized = MarkdownDocument.serialize(blocks)
        assertTrue(serialized.contains("[[Note A]]"))
        assertTrue(serialized.contains("[[Note B|alias]]"))
        assertTrue(serialized.contains("[[List Link]]"))
    }

    @Test
    fun wikiLinkAutocompleteFiltersAndAppliesSuggestions() {
        assertNull(WikiLinkAutocomplete.activeQuery("Hello [world", 12))
        assertNull(WikiLinkAutocomplete.activeQuery("Hello [[Done]] more", 19))
        assertNull(WikiLinkAutocomplete.activeQuery("Hello [[Target|ali", 18))

        val match = WikiLinkAutocomplete.activeQuery("See [[proj", 10)!!
        assertEquals(4, match.startIndex)
        assertEquals(10, match.endIndex)
        assertEquals("proj", match.query)

        val filtered = WikiLinkAutocomplete.filterSuggestions(
            listOf("Daily", "Project Alpha", "project beta", "Notes"),
            match.query
        )
        assertEquals(listOf("Project Alpha", "project beta"), filtered)

        val (applied, caret) = WikiLinkAutocomplete.applySuggestion("See [[proj", match, "Project Alpha")
        assertEquals("See [[Project Alpha]]", applied)
        assertEquals(applied.length, caret)

        val closedMatch = WikiLinkAutocomplete.activeQuery("See [[proj]]", 10)!!
        val (appliedClosed, caretClosed) = WikiLinkAutocomplete.applySuggestion(
            "See [[proj]]",
            closedMatch,
            "Project Alpha"
        )
        assertEquals("See [[Project Alpha]]", appliedClosed)
        assertEquals(appliedClosed.length, caretClosed)
    }

    @Test
    fun parsesTagsWithLatinCyrillicDigitsUnderscoreHyphen() {
        val parse = InlineMarkdown.parseDetailed("Tasks #work #\u043f\u0440\u043e\u0435\u043a\u0442_2026 #tag-1 (#urgent)")
        assertEquals("Tasks #work #\u043f\u0440\u043e\u0435\u043a\u0442_2026 #tag-1 (#urgent)", parse.plain)
        val tags = parse.segments.mapNotNull { it.segment.tag }
        assertEquals(listOf("work", "\u043f\u0440\u043e\u0435\u043a\u0442_2026", "tag-1", "urgent"), tags)
    }

    @Test
    fun excludesInlineCodeUrlsAndNonBoundaryHashesFromTags() {
        val parse = InlineMarkdown.parseDetailed(
            "Code `#code_tag` url https://x/#frag md [l](https://x/#f) mid word#nope multi ##Heading # Title"
        )
        val tags = parse.segments.mapNotNull { it.segment.tag }
        assertTrue("Expected no tags but got $tags", tags.isEmpty())
    }

    @Test
    fun rendersTagAsStyledClickableAnnotation() {
        var clickedTag: String? = null
        val rendered = InlineMarkdown.render(
            markdown = "See #Roadmap and #\u043f\u0440\u043e\u0435\u043a\u0442",
            linkColor = Color.Blue,
            codeBackground = Color.LightGray,
            onTagClick = { clickedTag = it }
        )
        assertEquals("See #Roadmap and #\u043f\u0440\u043e\u0435\u043a\u0442", rendered.text)
        val links = rendered.getLinkAnnotations(0, rendered.length)
        assertEquals(2, links.size)
        val first = links[0].item as LinkAnnotation.Clickable
        val second = links[1].item as LinkAnnotation.Clickable
        assertEquals("tag:Roadmap", first.tag)
        assertEquals("tag:\u043f\u0440\u043e\u0435\u043a\u0442", second.tag)
        first.linkInteractionListener?.onClick(first)
        assertEquals("Roadmap", clickedTag)
    }

    @Test
    fun extractTagsExcludesHeadingsCodeBlocksInlineCodeUrlsAndDedupesCase() {
        val cyrillicTag = "#\u043f\u0440\u043e\u0435\u043a\u0442-1"
        val md = """
            # Main Title
            ## Section Heading
            ### Sub Heading #HeadingTag

            Paragraph with #Work, #work, #WORK, $cyrillicTag and (#alpha_2).
            Inline `#ignored-inline` and URL https://example.com/#frag and word#ignored.

            ```kotlin
            val x = "#ignored-in-fenced-code"
            ```

            - Checklist item #work #ListTag
            > Quote #quoted

            | Col1 | Col2 |
            | --- | --- |
            | #TableTag | https://x/#no |
        """.trimIndent()

        val extracted = InlineMarkdown.extractTags(md)
        assertEquals(
            setOf("headingtag", "work", "\u043f\u0440\u043e\u0435\u043a\u0442-1", "alpha_2", "listtag", "quoted", "tabletag"),
            extracted
        )
    }

    @Test
    fun tagOffsetMappingRoundTripsInVisualTransformation() {
        val raw = "Note #work here"
        val transformation = MarkdownInlineVisualTransformation(Color.Blue, Color.LightGray)
        val transformed = transformation.filter(androidx.compose.ui.text.AnnotatedString(raw))
        assertEquals(raw, transformed.text.text)
        for (i in 0..raw.length) {
            assertEquals(i, transformed.offsetMapping.originalToTransformed(i))
            assertEquals(i, transformed.offsetMapping.transformedToOriginal(i))
        }
    }

    @Test
    fun parsesInlineLinksWithoutSchemeAndWithOptionalTitle() {
        val parse = InlineMarkdown.parseDetailed(
            "Visit [Site](example.com/docs) and [Home](link.com \"Homepage\")"
        )
        assertEquals("Visit Site and Home", parse.plain)
        val links = parse.segments.filter { !it.segment.linkUrl.isNullOrEmpty() }
        assertEquals(2, links.size)
        assertEquals("Site", links[0].segment.text)
        assertEquals("example.com/docs", links[0].segment.linkUrl)
        assertEquals("Home", links[1].segment.text)
        assertEquals("link.com", links[1].segment.linkUrl)
    }

    @Test
    fun parsesAndRendersAutolinksWithoutBreakingUnderline() {
        val parse = InlineMarkdown.parseDetailed(
            "See <https://openclaw.ai> and <link.com/path?a=1> and <u>underlined</u>"
        )
        assertEquals("See https://openclaw.ai and link.com/path?a=1 and underlined", parse.plain)
        val links = parse.segments.filter { !it.segment.linkUrl.isNullOrEmpty() }
        assertEquals(2, links.size)
        assertEquals("https://openclaw.ai", links[0].segment.text)
        assertEquals("https://openclaw.ai", links[0].segment.linkUrl)
        assertEquals("link.com/path?a=1", links[1].segment.text)
        assertEquals("link.com/path?a=1", links[1].segment.linkUrl)
        assertTrue(parse.segments.any { it.segment.underline && it.segment.text == "underlined" })

        var clickedUrl: String? = null
        val rendered = InlineMarkdown.render(
            markdown = "Go <link.com>",
            linkColor = Color.Blue,
            codeBackground = Color.LightGray,
            onLinkClick = { clickedUrl = it }
        )
        assertEquals("Go link.com", rendered.text)
        val annotations = rendered.getLinkAnnotations(0, rendered.length)
        assertEquals(1, annotations.size)
        val urlAnnotation = annotations[0].item as LinkAnnotation.Url
        assertEquals("https://link.com", urlAnnotation.url)
        urlAnnotation.linkInteractionListener?.onClick(urlAnnotation)
        assertEquals("https://link.com", clickedUrl)
    }

    @Test
    fun normalizeUrlAddsHttpsOnlyWhenSchemeMissing() {
        assertEquals("https://example.com", InlineMarkdown.normalizeUrl("example.com"))
        assertEquals("https://example.com/path?x=1", InlineMarkdown.normalizeUrl("  example.com/path?x=1  "))
        assertEquals("https://localhost:8080/api", InlineMarkdown.normalizeUrl("localhost:8080/api"))
        assertEquals("https://openclaw.ai", InlineMarkdown.normalizeUrl("https://openclaw.ai"))
        assertEquals("http://openclaw.ai", InlineMarkdown.normalizeUrl("http://openclaw.ai"))
        assertEquals("mailto:hi@example.com", InlineMarkdown.normalizeUrl("mailto:hi@example.com"))
        assertEquals("", InlineMarkdown.normalizeUrl("   "))
    }

    @Test
    fun formatLinkMarkdownUsesAutolinkForEmptyTitleWithoutSpaces() {
        assertEquals("<link.com>", InlineMarkdown.formatLinkMarkdown("", "link.com"))
        assertEquals("<https://example.com>", InlineMarkdown.formatLinkMarkdown("   ", "https://example.com"))
        assertEquals("[my site](my site)", InlineMarkdown.formatLinkMarkdown("", "my site"))
        assertEquals("[Docs](example.com/docs)", InlineMarkdown.formatLinkMarkdown("Docs", "example.com/docs"))
    }

    @Test
    fun linkOffsetMappingMapsEdgesOutsideLinkToPreventExtendingLinkText() {
        val raw = "[Google](google.com)"
        val parse = InlineMarkdown.parseDetailed(raw)
        assertEquals("Google", parse.plain)
        val mapping = InlineMarkdown.offsetMapping(parse)
        // Left edge of plain "Google" (0) maps to rawStart (0, before '['), not inside "[Google".
        assertEquals(0, mapping.transformedToOriginal(0))
        // Right edge of plain "Google" (6) maps to rawEnd (20, after ')'), not inside "Google]".
        assertEquals(raw.length, mapping.transformedToOriginal(parse.plain.length))
        // Offsets strictly inside "Google" map to raw content offsets.
        assertEquals(2, mapping.transformedToOriginal(1))
        assertEquals(6, mapping.transformedToOriginal(5))
        // Raw end maps to plain end.
        assertEquals(parse.plain.length, mapping.originalToTransformed(raw.length))

        val autolinkRaw = "Go <link.com>!"
        val autoParse = InlineMarkdown.parseDetailed(autolinkRaw)
        assertEquals("Go link.com!", autoParse.plain)
        val autoMapping = InlineMarkdown.offsetMapping(autoParse)
        // Plain 3 (start of "link.com") -> raw 3 (before '<'); plain 11 (end of "link.com") -> raw 13 (after '>').
        assertEquals(3, autoMapping.transformedToOriginal(3))
        assertEquals(13, autoMapping.transformedToOriginal(11))
        // Strictly inside "link.com": plain 4 -> raw 5 ('i').
        assertEquals(5, autoMapping.transformedToOriginal(4))
    }

    @Test
    fun linkAtAndReplaceLinkEditInlineAutolinkAndReferenceLinks() {
        val inlineMd = "See [Docs](example.com) now"
        val inlineMatch = InlineMarkdown.linkAt(inlineMd, 7)!!
        assertEquals("Docs", inlineMatch.title)
        assertEquals("example.com", inlineMatch.url)
        val (updatedInline, caret1) = InlineMarkdown.replaceLink(inlineMd, inlineMatch, "Guide", "kapsula.app")
        assertEquals("See [Guide](kapsula.app) now", updatedInline)
        assertEquals("See [Guide](kapsula.app)".length, caret1)

        val autoMd = "Open <link.com>."
        val autoMatch = InlineMarkdown.linkAt(autoMd, 8)!!
        assertEquals("", autoMatch.title)
        assertEquals("link.com", autoMatch.url)
        assertTrue(autoMatch.isAutolink)
        val (updatedAuto, caret2) = InlineMarkdown.replaceLink(autoMd, autoMatch, "Site", "https://link.com")
        assertEquals("Open [Site](https://link.com).", updatedAuto)
        assertEquals("Open [Site](https://link.com)".length, caret2)

        val refMd = "Read [Ref][1]"
        val refMatch = InlineMarkdown.linkAt(refMd, 7, mapOf("1" to "https://example.org"))!!
        assertEquals("Ref", refMatch.title)
        assertEquals("https://example.org", refMatch.url)
        val (updatedRef, _) = InlineMarkdown.replaceLink(refMd, refMatch, "", "example.org")
        assertEquals("Read <example.org>", updatedRef)
    }

    @Test
    fun isSafeExternalUrlAllowsOnlyHttpHttpsAndMailto() {
        assertTrue(InlineMarkdown.isSafeExternalUrl("https://example.com"))
        assertTrue(InlineMarkdown.isSafeExternalUrl("HTTPS://EXAMPLE.COM/path"))
        assertTrue(InlineMarkdown.isSafeExternalUrl("http://example.com"))
        assertTrue(InlineMarkdown.isSafeExternalUrl("mailto:user@example.com"))
        assertTrue(InlineMarkdown.isSafeExternalUrl(InlineMarkdown.normalizeUrl("example.com")))

        assertFalse(InlineMarkdown.isSafeExternalUrl("intent://scan/#Intent;scheme=zxing;end"))
        assertFalse(InlineMarkdown.isSafeExternalUrl("file:///etc/passwd"))
        assertFalse(InlineMarkdown.isSafeExternalUrl("content://media/external/images/media/1"))
        assertFalse(InlineMarkdown.isSafeExternalUrl("javascript:alert(1)"))
        assertFalse(InlineMarkdown.isSafeExternalUrl("data:text/html,<script>alert(1)</script>"))
        assertFalse(InlineMarkdown.isSafeExternalUrl("tel:123"))
        assertFalse(InlineMarkdown.isSafeExternalUrl("sms:123"))
        assertFalse(InlineMarkdown.isSafeExternalUrl(""))
        assertFalse(InlineMarkdown.isSafeExternalUrl("   "))
        assertFalse(InlineMarkdown.isSafeExternalUrl("https://"))
        assertFalse(InlineMarkdown.isSafeExternalUrl("mailto:"))
    }
}
