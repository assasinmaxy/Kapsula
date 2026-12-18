package app.kapsula.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object QuoteBlockTestTags {
    const val ROW = "quote_block_row"
    const val BAR = "quote_block_bar"
    const val CONTENT = "quote_block_content"
}

internal object QuoteBlockDefaults {
    val BarWidth: Dp = 3.dp
    val BarCornerRadius: Dp = 2.dp
    val ContentGap: Dp = KapsulaDimens.space3
    val PreviewMinBarHeight: Dp = 24.dp
    val EditorMinBarHeight: Dp = 32.dp
}

internal data class QuoteContentSizeConstraints(
    val minWidthPx: Int,
    val maxWidthPx: Int,
    val minHeightPx: Int,
    val maxHeightPx: Int
)

internal data class QuotePlacedGeometry(
    val barWidthPx: Int,
    val barHeightPx: Int,
    val contentXPx: Int,
    val totalWidthPx: Int,
    val totalHeightPx: Int
)

/**
 * Computes child constraints for the quote text/editor slot after reserving
 * [barWidthPx] and [gapPx] from the parent container's width.
 */
internal fun computeQuoteContentConstraints(
    containerMaxWidthPx: Int,
    hasBoundedWidth: Boolean,
    containerMaxHeightPx: Int,
    hasBoundedHeight: Boolean,
    barWidthPx: Int,
    gapPx: Int
): QuoteContentSizeConstraints {
    val safeBar = barWidthPx.coerceAtLeast(0)
    val safeGap = gapPx.coerceAtLeast(0)
    val (minW, maxW) = if (hasBoundedWidth) {
        val available = (containerMaxWidthPx - safeBar - safeGap).coerceAtLeast(0)
        available to available
    } else {
        0 to Constraints.Infinity
    }
    val maxH = if (hasBoundedHeight) containerMaxHeightPx.coerceAtLeast(0) else Constraints.Infinity
    return QuoteContentSizeConstraints(
        minWidthPx = minW,
        maxWidthPx = maxW,
        minHeightPx = 0,
        maxHeightPx = maxH
    )
}

/**
 * Computes the height of the left quote bar so it spans every rendered line of
 * [contentHeightPx], while respecting [minBarHeightPx] and container height bounds.
 */
internal fun computeQuoteBarHeightPx(
    contentHeightPx: Int,
    minBarHeightPx: Int,
    containerMinHeightPx: Int = 0,
    containerMaxHeightPx: Int = Int.MAX_VALUE
): Int {
    val safeMaxH = containerMaxHeightPx.coerceAtLeast(0)
    val safeMinH = containerMinHeightPx.coerceIn(0, safeMaxH)
    val safeMinBar = minBarHeightPx.coerceAtLeast(0)
    val safeContent = contentHeightPx.coerceAtLeast(0)
    return maxOf(safeContent, safeMinBar, safeMinH).coerceAtMost(safeMaxH)
}

/**
 * Computes the placed geometry for the quote bar and content given measured
 * [contentWidthPx] and [contentHeightPx].
 */
internal fun computeQuotePlacedGeometry(
    containerMinWidthPx: Int,
    containerMaxWidthPx: Int,
    hasBoundedWidth: Boolean,
    containerMinHeightPx: Int,
    containerMaxHeightPx: Int,
    hasBoundedHeight: Boolean,
    barWidthPx: Int,
    gapPx: Int,
    minBarHeightPx: Int,
    contentWidthPx: Int,
    contentHeightPx: Int
): QuotePlacedGeometry {
    val safeBar = barWidthPx.coerceAtLeast(0)
    val safeGap = gapPx.coerceAtLeast(0)
    val effectiveMaxW = if (hasBoundedWidth) containerMaxWidthPx.coerceAtLeast(0) else Int.MAX_VALUE
    val effectiveMinW = containerMinWidthPx.coerceIn(0, effectiveMaxW)
    val effectiveMaxH = if (hasBoundedHeight) containerMaxHeightPx.coerceAtLeast(0) else Int.MAX_VALUE
    val effectiveMinH = containerMinHeightPx.coerceIn(0, effectiveMaxH)

    val barHeightPx = computeQuoteBarHeightPx(
        contentHeightPx = contentHeightPx,
        minBarHeightPx = minBarHeightPx,
        containerMinHeightPx = effectiveMinH,
        containerMaxHeightPx = effectiveMaxH
    )
    val totalHeightPx = maxOf(barHeightPx, contentHeightPx.coerceAtLeast(0))
        .coerceIn(effectiveMinH, effectiveMaxH)
    val totalWidthPx = (safeBar + safeGap + contentWidthPx.coerceAtLeast(0))
        .coerceIn(effectiveMinW, effectiveMaxW)

    return QuotePlacedGeometry(
        barWidthPx = safeBar,
        barHeightPx = barHeightPx,
        contentXPx = safeBar + safeGap,
        totalWidthPx = totalWidthPx,
        totalHeightPx = totalHeightPx
    )
}

/**
 * Renders a quote block with a left vertical bar whose height dynamically matches
 * all rendered lines of [content] (at least [minBarHeight]).
 */
@Composable
internal fun QuoteBlockRow(
    minBarHeight: Dp,
    modifier: Modifier = Modifier,
    barColor: Color = MaterialTheme.colorScheme.outline,
    barWidth: Dp = QuoteBlockDefaults.BarWidth,
    barCornerRadius: Dp = QuoteBlockDefaults.BarCornerRadius,
    contentGap: Dp = QuoteBlockDefaults.ContentGap,
    content: @Composable () -> Unit
) {
    Layout(
        content = {
            Box(
                modifier = Modifier
                    .testTag(QuoteBlockTestTags.BAR)
                    .background(barColor, RoundedCornerShape(barCornerRadius))
            )
            Box(
                modifier = Modifier.testTag(QuoteBlockTestTags.CONTENT),
                propagateMinConstraints = true
            ) {
                content()
            }
        },
        modifier = modifier.testTag(QuoteBlockTestTags.ROW)
    ) { measurables, constraints ->
        val barWidthPx = barWidth.roundToPx()
        val gapPx = contentGap.roundToPx()
        val minBarHeightPx = minBarHeight.roundToPx()

        val contentConstraints = computeQuoteContentConstraints(
            containerMaxWidthPx = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            containerMaxHeightPx = constraints.maxHeight,
            hasBoundedHeight = constraints.hasBoundedHeight,
            barWidthPx = barWidthPx,
            gapPx = gapPx
        )
        val contentPlaceable = measurables[1].measure(
            Constraints(
                minWidth = contentConstraints.minWidthPx,
                maxWidth = contentConstraints.maxWidthPx,
                minHeight = contentConstraints.minHeightPx,
                maxHeight = contentConstraints.maxHeightPx
            )
        )
        val geometry = computeQuotePlacedGeometry(
            containerMinWidthPx = constraints.minWidth,
            containerMaxWidthPx = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            containerMinHeightPx = constraints.minHeight,
            containerMaxHeightPx = constraints.maxHeight,
            hasBoundedHeight = constraints.hasBoundedHeight,
            barWidthPx = barWidthPx,
            gapPx = gapPx,
            minBarHeightPx = minBarHeightPx,
            contentWidthPx = contentPlaceable.width,
            contentHeightPx = contentPlaceable.height
        )
        val barPlaceable = measurables[0].measure(
            Constraints.fixed(
                width = geometry.barWidthPx,
                height = geometry.barHeightPx
            )
        )
        layout(geometry.totalWidthPx, geometry.totalHeightPx) {
            barPlaceable.placeRelative(0, 0)
            contentPlaceable.placeRelative(geometry.contentXPx, 0)
        }
    }
}
