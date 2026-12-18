package app.kapsula.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TableLayoutMathTest {

    @Test
    fun emptyCellsUseMinimumOneCharacterWidthPlusPadding() {
        val widths = computeTableColumnWidthsPx(
            columnCount = 3,
            cellTextWidthsPx = listOf(
                listOf(0, 0, 0),
                listOf(0, 0, 0)
            ),
            minCharWidthPx = 14,
            maxColumnWidthPx = 400,
            cellHorizontalPaddingTotalPx = 12
        )
        assertEquals(listOf(26, 26, 26), widths)
    }

    @Test
    fun columnWidthMatchesWidestCellAcrossHeaderAndBodyRows() {
        val widths = computeTableColumnWidthsPx(
            columnCount = 2,
            cellTextWidthsPx = listOf(
                listOf(20, 120),
                listOf(95, 30),
                listOf(40, 45)
            ),
            minCharWidthPx = 12,
            maxColumnWidthPx = 500,
            cellHorizontalPaddingTotalPx = 16,
            textSafetyBufferPx = 2
        )
        // Col 0 widest = 95 -> 95 + 16 + 2 = 113
        // Col 1 widest = 120 -> 120 + 16 + 2 = 138
        assertEquals(listOf(113, 138), widths)
    }

    @Test
    fun overlyWideColumnIsCappedAtMaxColumnWidthWhileNarrowColumnsStayCompact() {
        val widths = computeTableColumnWidthsPx(
            columnCount = 2,
            cellTextWidthsPx = listOf(
                listOf(30, 1200),
                listOf(24, 50)
            ),
            minCharWidthPx = 12,
            maxColumnWidthPx = 340,
            cellHorizontalPaddingTotalPx = 12,
            textSafetyBufferPx = 2
        )
        assertEquals(listOf(44, 340), widths)
        assertTrue(widths[0] < widths[1])
    }

    @Test
    fun zeroColumnsOrShortRowsHandledSafely() {
        assertEquals(
            emptyList<Int>(),
            computeTableColumnWidthsPx(
                columnCount = 0,
                cellTextWidthsPx = emptyList(),
                minCharWidthPx = 10,
                maxColumnWidthPx = 300,
                cellHorizontalPaddingTotalPx = 8
            )
        )
        val widths = computeTableColumnWidthsPx(
            columnCount = 2,
            cellTextWidthsPx = listOf(listOf(50)),
            minCharWidthPx = 12,
            maxColumnWidthPx = 300,
            cellHorizontalPaddingTotalPx = 10,
            textSafetyBufferPx = 0
        )
        // Col 0 has 50 + 10 = 60; Col 1 is missing -> falls back to minCharWidth (12) + 10 = 22.
        assertEquals(listOf(60, 22), widths)
    }

    @Test
    fun maxColumnWidthPrefersBoundedContainerWidthOtherwiseFallsBackToScreenWidth() {
        assertEquals(
            980,
            computeMaxTableColumnWidthPx(
                containerMaxWidthPx = 1000,
                hasBoundedWidth = true,
                screenWidthPx = 1080,
                marginPx = 20
            )
        )
        assertEquals(
            1060,
            computeMaxTableColumnWidthPx(
                containerMaxWidthPx = Int.MAX_VALUE,
                hasBoundedWidth = false,
                screenWidthPx = 1080,
                marginPx = 20
            )
        )
        assertEquals(
            1,
            computeMaxTableColumnWidthPx(
                containerMaxWidthPx = 10,
                hasBoundedWidth = true,
                screenWidthPx = 1080,
                marginPx = 50
            )
        )
    }
}
