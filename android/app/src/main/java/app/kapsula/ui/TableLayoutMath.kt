package app.kapsula.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object TablePreviewDefaults {
    val CellHorizontalPadding: Dp = 6.dp
    val CellVerticalPadding: Dp = 4.dp
    val DividerThickness: Dp = 1.dp
    val ScreenEdgeMargin: Dp = 8.dp
    const val TextMeasureSafetyBufferPx: Int = 2
}

internal object TableTestTags {
    const val PREVIEW_TABLE = "table_preview_box"
    const val EDITOR_TABLE = "table_editor_box"
    const val TABLE_OPTIONS_POPUP = "table_options_popup"
    const val ACTION_INSERT_TABLE = "table_action_insert"
    const val ACTION_ADD_COLUMN = "table_action_add_column"
    const val ACTION_REMOVE_COLUMN = "table_action_remove_column"
    const val ACTION_REMOVE_ROW = "table_action_remove_row"
    const val ACTION_ADD_ROW = "table_action_add_row"

    fun previewCell(row: Int, col: Int): String = "table_preview_cell_${row}_${col}"
    fun editorCell(row: Int, col: Int): String = "table_editor_cell_${row}_${col}"
}

internal data class TableCellFocus(
    val blockUid: String,
    val row: Int,
    val col: Int
)

/**
 * Computes the maximum allowed width of a single preview table column in pixels.
 * Caps columns at the available viewport/screen width minus a small safety margin
 * so overly long cells wrap to multiple lines instead of overflowing off-screen.
 */
internal fun computeMaxTableColumnWidthPx(
    containerMaxWidthPx: Int,
    hasBoundedWidth: Boolean,
    screenWidthPx: Int,
    marginPx: Int
): Int {
    val baseWidth = if (hasBoundedWidth && containerMaxWidthPx > 0) {
        containerMaxWidthPx
    } else {
        screenWidthPx.coerceAtLeast(1)
    }
    return (baseWidth - marginPx.coerceAtLeast(0)).coerceAtLeast(1)
}

/**
 * Computes uniform column widths in pixels for a preview table:
 * - Each column's width is driven by the widest cell in that column so every cell
 *   in the column (including the header) shares the exact same width.
 * - Minimum content width is at least one character ([minCharWidthPx]) plus padding.
 * - Maximum column width is capped at [maxColumnWidthPx] so wide text wraps cleanly.
 */
internal fun computeTableColumnWidthsPx(
    columnCount: Int,
    cellTextWidthsPx: List<List<Int>>,
    minCharWidthPx: Int,
    maxColumnWidthPx: Int,
    cellHorizontalPaddingTotalPx: Int,
    textSafetyBufferPx: Int = TablePreviewDefaults.TextMeasureSafetyBufferPx
): List<Int> {
    val cols = columnCount.coerceAtLeast(0)
    if (cols == 0) return emptyList()
    val safePad = cellHorizontalPaddingTotalPx.coerceAtLeast(0)
    val safeMinChar = minCharWidthPx.coerceAtLeast(1)
    val safeBuffer = textSafetyBufferPx.coerceAtLeast(0)
    val minColWidthPx = safeMinChar + safePad
    val effectiveMaxColWidthPx = maxColumnWidthPx.coerceAtLeast(minColWidthPx)

    return List(cols) { col ->
        val widestTextPx = cellTextWidthsPx.maxOfOrNull { row ->
            row.getOrElse(col) { 0 }.coerceAtLeast(0)
        } ?: 0
        val neededContentWidth = widestTextPx.coerceAtLeast(safeMinChar)
        val buffer = if (widestTextPx > 0) safeBuffer else 0
        (neededContentWidth + safePad + buffer).coerceIn(minColWidthPx, effectiveMaxColWidthPx)
    }
}
