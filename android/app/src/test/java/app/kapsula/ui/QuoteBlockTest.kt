package app.kapsula.ui

import androidx.compose.ui.unit.Constraints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteBlockTest {

    @Test
    fun contentConstraintsSubtractBarAndGapWhenBounded() {
        val result = computeQuoteContentConstraints(
            containerMaxWidthPx = 1000,
            hasBoundedWidth = true,
            containerMaxHeightPx = 2000,
            hasBoundedHeight = true,
            barWidthPx = 6,
            gapPx = 32
        )

        assertEquals(962, result.minWidthPx)
        assertEquals(962, result.maxWidthPx)
        assertEquals(0, result.minHeightPx)
        assertEquals(2000, result.maxHeightPx)
    }

    @Test
    fun contentConstraintsClampToZeroWhenContainerNarrowerThanBarAndGap() {
        val result = computeQuoteContentConstraints(
            containerMaxWidthPx = 20,
            hasBoundedWidth = true,
            containerMaxHeightPx = 500,
            hasBoundedHeight = true,
            barWidthPx = 6,
            gapPx = 32
        )

        assertEquals(0, result.minWidthPx)
        assertEquals(0, result.maxWidthPx)
    }

    @Test
    fun contentConstraintsLeaveWidthAndHeightUnboundedWhenParentUnbounded() {
        val result = computeQuoteContentConstraints(
            containerMaxWidthPx = Constraints.Infinity,
            hasBoundedWidth = false,
            containerMaxHeightPx = Constraints.Infinity,
            hasBoundedHeight = false,
            barWidthPx = 6,
            gapPx = 32
        )

        assertEquals(0, result.minWidthPx)
        assertEquals(Constraints.Infinity, result.maxWidthPx)
        assertEquals(0, result.minHeightPx)
        assertEquals(Constraints.Infinity, result.maxHeightPx)
    }

    @Test
    fun barHeightRespectsMinimumForEmptyOrShortSingleLine() {
        assertEquals(
            48,
            computeQuoteBarHeightPx(contentHeightPx = 0, minBarHeightPx = 48)
        )
        assertEquals(
            48,
            computeQuoteBarHeightPx(contentHeightPx = 36, minBarHeightPx = 48)
        )
    }

    @Test
    fun barHeightGrowsWithEachRenderedLine() {
        val minBar = 48
        val lineHeight = 50
        val oneLine = computeQuoteBarHeightPx(contentHeightPx = lineHeight * 1, minBarHeightPx = minBar)
        val twoLines = computeQuoteBarHeightPx(contentHeightPx = lineHeight * 2, minBarHeightPx = minBar)
        val threeLines = computeQuoteBarHeightPx(contentHeightPx = lineHeight * 3, minBarHeightPx = minBar)
        val fiveLines = computeQuoteBarHeightPx(contentHeightPx = lineHeight * 5, minBarHeightPx = minBar)

        assertEquals(50, oneLine)
        assertEquals(100, twoLines)
        assertEquals(150, threeLines)
        assertEquals(250, fiveLines)
        assertTrue(twoLines > oneLine)
        assertTrue(threeLines > twoLines)
        assertEquals(lineHeight, threeLines - twoLines)
    }

    @Test
    fun barHeightClampsWithinContainerHeightConstraints() {
        assertEquals(
            120,
            computeQuoteBarHeightPx(
                contentHeightPx = 60,
                minBarHeightPx = 48,
                containerMinHeightPx = 120,
                containerMaxHeightPx = 400
            )
        )
        assertEquals(
            200,
            computeQuoteBarHeightPx(
                contentHeightPx = 350,
                minBarHeightPx = 48,
                containerMinHeightPx = 0,
                containerMaxHeightPx = 200
            )
        )
    }

    @Test
    fun placedGeometryMatchesMultiLineContentHeightAndHorizontalOffset() {
        val oneLine = computeQuotePlacedGeometry(
            containerMinWidthPx = 0,
            containerMaxWidthPx = 1000,
            hasBoundedWidth = true,
            containerMinHeightPx = 0,
            containerMaxHeightPx = Constraints.Infinity,
            hasBoundedHeight = false,
            barWidthPx = 6,
            gapPx = 32,
            minBarHeightPx = 48,
            contentWidthPx = 962,
            contentHeightPx = 50
        )
        val fourLines = computeQuotePlacedGeometry(
            containerMinWidthPx = 0,
            containerMaxWidthPx = 1000,
            hasBoundedWidth = true,
            containerMinHeightPx = 0,
            containerMaxHeightPx = Constraints.Infinity,
            hasBoundedHeight = false,
            barWidthPx = 6,
            gapPx = 32,
            minBarHeightPx = 48,
            contentWidthPx = 962,
            contentHeightPx = 200
        )

        assertEquals(6, oneLine.barWidthPx)
        assertEquals(38, oneLine.contentXPx)
        assertEquals(1000, oneLine.totalWidthPx)
        assertEquals(50, oneLine.barHeightPx)
        assertEquals(50, oneLine.totalHeightPx)

        assertEquals(6, fourLines.barWidthPx)
        assertEquals(38, fourLines.contentXPx)
        assertEquals(1000, fourLines.totalWidthPx)
        assertEquals(200, fourLines.barHeightPx)
        assertEquals(200, fourLines.totalHeightPx)
        assertTrue(fourLines.barHeightPx > oneLine.barHeightPx)
    }
}
