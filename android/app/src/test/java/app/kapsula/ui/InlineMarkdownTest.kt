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
}
