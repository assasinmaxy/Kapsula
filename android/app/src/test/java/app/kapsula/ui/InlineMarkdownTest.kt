package app.kapsula.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
