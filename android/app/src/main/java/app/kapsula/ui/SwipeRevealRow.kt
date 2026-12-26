package app.kapsula.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Warm amber for the "favorite" zone. */
private val FavoriteZoneColor = Color(0xFFF3D9A4)
private val FavoriteZoneContent = Color(0xFF5B4210)
/** Dim/muted yellow for the favorite star indicator on note cards. */
internal val FavoriteStarColor = Color(0xFFD9B44A)
/** Warm errorContainer tones matching the v1.2 delete zone. */
private val DeleteZoneColor = Color(0xFFF7DDD9)
private val DeleteZoneColorDark = Color(0xFF5A221C)
private val DeleteZoneContent = Color(0xFF3E0E0A)
private val DeleteZoneContentDark = Color(0xFFF8DBD7)

internal object SwipeRevealTestTags {
    const val DELETE_ZONE = "swipe_delete_zone"
    const val FAVORITE_ZONE = "swipe_favorite_zone"
    const val DELETE_ICON = "swipe_delete_icon"
    const val FAVORITE_ICON = "swipe_favorite_icon"
    const val CARD_OVERLAY = "swipe_card_overlay"
    fun noteCard(id: String) = "swipe_note_card_$id"
    fun folderCard(id: String) = "swipe_folder_card_$id"
    fun favoriteCard(id: String) = "swipe_favorite_card_$id"
}

internal fun deleteButtonShape(allowFavorite: Boolean): RoundedCornerShape =
    if (allowFavorite) {
        RoundedCornerShape(
            topStart = KapsulaDimens.cornerMedium,
            bottomStart = KapsulaDimens.cornerMedium
        )
    } else {
        RoundedCornerShape(KapsulaDimens.cornerMedium)
    }

internal fun favoriteButtonShape(): RoundedCornerShape =
    RoundedCornerShape(
        topEnd = KapsulaDimens.cornerMedium,
        bottomEnd = KapsulaDimens.cornerMedium
    )

internal fun computeButtonSidePx(
    rowWidthPx: Int,
    rowHeightPx: Int,
    allowFavorite: Boolean
): Int {
    if (rowHeightPx <= 0) return 0
    if (rowWidthPx <= 0) return rowHeightPx
    val buttonCount = if (allowFavorite) 2 else 1
    val maxPerButtonPx = (rowWidthPx * 0.85f / buttonCount).roundToInt()
    return minOf(rowHeightPx, maxPerButtonPx)
}

internal fun computeRevealWidthPx(
    rowWidthPx: Int,
    rowHeightPx: Int,
    allowFavorite: Boolean
): Float {
    if (rowWidthPx <= 0) return 0f
    if (rowHeightPx <= 0) return SwipeMetrics.maxSwipePx(rowWidthPx.toFloat(), allowFavorite)
    val buttonCount = if (allowFavorite) 2 else 1
    return (computeButtonSidePx(rowWidthPx, rowHeightPx, allowFavorite) * buttonCount).toFloat()
}

/**
 * Horizontal swipe container. Swiping left past the threshold reveals and holds open
 * the action strip (favorite and delete zones); the gesture itself never triggers an
 * action. Actions run only when the user taps the star ([SwipeAction.FAVORITE]) or
 * trash ([SwipeAction.DELETE]) zone. Tapping the card or swiping back closes the row.
 */
@Composable
fun SwipeRevealRow(
    allowFavorite: Boolean,
    isFavorite: Boolean,
    onAction: (SwipeAction) -> Unit,
    modifier: Modifier = Modifier,
    // Changing this key resets the reveal state when a row is recycled for another item.
    resetKey: Any? = null,
    cardTag: String? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val offset = remember(resetKey) { Animatable(0f) }
    var revealed by remember(resetKey) { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) {
            revealed = false
            offset.snapTo(0f)
        }
    }
    val isDark = LocalKapsulaDarkTheme.current
    val deleteZoneColor = if (isDark) DeleteZoneColorDark else DeleteZoneColor
    val deleteZoneContent = if (isDark) DeleteZoneContentDark else DeleteZoneContent
    val buttonSidePx = computeButtonSidePx(rowSize.width, rowSize.height, allowFavorite)
    val buttonSideDp = with(density) { buttonSidePx.toDp() }
    val revealWidthPx = computeRevealWidthPx(rowSize.width, rowSize.height, allowFavorite)

    fun closeRow() {
        revealed = false
        scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { rowSize = it }
            .then(
                if (enabled) {
                    Modifier.pointerInput(allowFavorite, rowSize.width, rowSize.height, resetKey, enabled) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val width = size.width.toFloat()
                                val limit = maxOf(
                                    SwipeMetrics.maxSwipePx(width, allowFavorite),
                                    revealWidthPx
                                )
                                val next = (offset.value + dragAmount).coerceIn(-limit, 0f)
                                scope.launch { offset.snapTo(next) }
                            },
                            onDragEnd = {
                                val width = size.width.toFloat()
                                val shouldHoldOpen = if (revealed) {
                                    -offset.value >= revealWidthPx * 0.6f
                                } else {
                                    when (SwipeMetrics.resolveAction(offset.value, width, allowFavorite)) {
                                        SwipeAction.FAVORITE, SwipeAction.DELETE -> true
                                        SwipeAction.NONE -> false
                                    }
                                }
                                if (shouldHoldOpen) {
                                    // Hold open: actions only run when the revealed zone button is tapped.
                                    revealed = true
                                    scope.launch { offset.animateTo(-revealWidthPx, tween(durationMillis = 120)) }
                                } else {
                                    revealed = false
                                    scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
                                }
                            },
                            onDragCancel = {
                                revealed = false
                                scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        if (enabled) {
            // Revealed zone strip, drawn behind the sliding card. Buttons are square (side == row height).
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(KapsulaDimens.cornerMedium))
            ) {
                if (allowFavorite) {
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .width(buttonSideDp)
                            .fillMaxHeight()
                            .clip(deleteButtonShape(allowFavorite = true))
                            .background(deleteZoneColor)
                            .clickable(enabled = revealed) {
                                closeRow()
                                onAction(SwipeAction.DELETE)
                            }
                            .testTag(SwipeRevealTestTags.DELETE_ZONE),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = deleteZoneContent,
                            modifier = Modifier
                                .size(20.dp)
                                .testTag(SwipeRevealTestTags.DELETE_ICON)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(buttonSideDp)
                            .fillMaxHeight()
                            .clip(favoriteButtonShape())
                            .background(FavoriteZoneColor)
                            .clickable(enabled = revealed) {
                                closeRow()
                                onAction(SwipeAction.FAVORITE)
                            }
                            .testTag(SwipeRevealTestTags.FAVORITE_ZONE),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = null,
                            tint = FavoriteZoneContent,
                            modifier = Modifier
                                .size(20.dp)
                                .testTag(SwipeRevealTestTags.FAVORITE_ICON)
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .width(buttonSideDp)
                            .fillMaxHeight()
                            .clip(deleteButtonShape(allowFavorite = false))
                            .background(deleteZoneColor)
                            .clickable(enabled = revealed) {
                                closeRow()
                                onAction(SwipeAction.DELETE)
                            }
                            .testTag(SwipeRevealTestTags.DELETE_ZONE),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = deleteZoneContent,
                            modifier = Modifier
                                .size(20.dp)
                                .testTag(SwipeRevealTestTags.DELETE_ICON)
                        )
                    }
                }
            }
        }

        // Sliding card. Uses layout offset (rather than graphicsLayer) so hit-testing
        // bounds move with the card and never intercept taps on the revealed zones.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(if (enabled) offset.value.roundToInt() else 0, 0) }
                .then(if (cardTag != null) Modifier.testTag(cardTag) else Modifier)
        ) {
            content()
            // While held open, taps on the card only close the reveal instead of
            // activating the content underneath.
            if (enabled && revealed) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .testTag(SwipeRevealTestTags.CARD_OVERLAY)
                        .pointerInput(resetKey) {
                            detectTapGestures { closeRow() }
                        }
                )
            }
        }
    }
}
