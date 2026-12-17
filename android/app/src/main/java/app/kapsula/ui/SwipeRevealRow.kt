package app.kapsula.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Warm amber for the "favorite" zone. */
private val FavoriteZoneColor = Color(0xFFF3D9A4)
private val FavoriteZoneContent = Color(0xFF5B4210)
/** Warm errorContainer tones matching the v1.2 delete zone. */
private val DeleteZoneColor = Color(0xFFF7DDD9)
private val DeleteZoneColorDark = Color(0xFF5A221C)
private val DeleteZoneContent = Color(0xFF3E0E0A)
private val DeleteZoneContentDark = Color(0xFFF8DBD7)

/**
 * Horizontal swipe container. A short left swipe reveals the amber favorite zone
 * (toggled on release, as in v1.3); dragging further holds the row open on the warm
 * red delete zone. The gesture itself never deletes anything: the delete action runs
 * only when the trash icon is tapped ([SwipeAction.DELETE]). Tapping the card or
 * swiping back closes the row.
 */
@Composable
fun SwipeRevealRow(
    allowFavorite: Boolean,
    isFavorite: Boolean,
    onAction: (SwipeAction) -> Unit,
    modifier: Modifier = Modifier,
    // Changing this key resets the reveal state when a row is recycled for another item.
    resetKey: Any? = null,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    var rowSize by remember(resetKey) { mutableStateOf(IntSize.Zero) }
    val offset = remember(resetKey) { Animatable(0f) }
    var revealed by remember(resetKey) { mutableStateOf(false) }
    val isDark = isSystemInDarkTheme()
    val deleteZoneColor = if (isDark) DeleteZoneColorDark else DeleteZoneColor
    val deleteZoneContent = if (isDark) DeleteZoneContentDark else DeleteZoneContent

    fun closeRow() {
        revealed = false
        scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { rowSize = it }
    ) {
        // Revealed zone strip, drawn behind the sliding card. Zones are buttons.
        Row(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(KapsulaDimens.cornerMedium))
        ) {
            if (allowFavorite) {
                Spacer(Modifier.weight(1f - SwipeMetrics.DELETE_ZONE_FRACTION - SwipeMetrics.FAVORITE_ZONE_FRACTION))
                Box(
                    modifier = Modifier
                        .weight(SwipeMetrics.DELETE_ZONE_FRACTION)
                        .fillMaxHeight()
                        .background(deleteZoneColor)
                        .clickable {
                            closeRow()
                            onAction(SwipeAction.DELETE)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = deleteZoneContent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(SwipeMetrics.FAVORITE_ZONE_FRACTION)
                        .fillMaxHeight()
                        .background(FavoriteZoneColor)
                        .clickable {
                            closeRow()
                            onAction(SwipeAction.FAVORITE)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = null,
                        tint = FavoriteZoneContent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(deleteZoneColor)
                        .clickable {
                            closeRow()
                            onAction(SwipeAction.DELETE)
                        },
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = deleteZoneContent,
                        modifier = Modifier
                            .size(20.dp)
                            .padding(end = KapsulaDimens.space3)
                    )
                }
            }
        }

        // Sliding card. The row is held open past the reveal threshold; the card
        // never disappears and no action fires from the gesture itself.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(allowFavorite, rowSize.width, resetKey) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val limit = SwipeMetrics.maxSwipePx(size.width.toFloat(), allowFavorite)
                            val next = (offset.value + dragAmount).coerceIn(-limit, 0f)
                            scope.launch { offset.snapTo(next) }
                        },
                        onDragEnd = {
                            val width = size.width.toFloat()
                            val action = SwipeMetrics.resolveAction(offset.value, width, allowFavorite)
                            when (action) {
                                SwipeAction.FAVORITE -> {
                                    // Favorite keeps the v1.3 behavior: fires on release.
                                    revealed = false
                                    scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
                                    onAction(SwipeAction.FAVORITE)
                                }
                                SwipeAction.DELETE -> {
                                    // Hold open: deletion only happens on trash icon tap.
                                    revealed = true
                                    val limit = SwipeMetrics.maxSwipePx(width, allowFavorite)
                                    scope.launch { offset.animateTo(-limit, tween(durationMillis = 120)) }
                                }
                                SwipeAction.NONE -> {
                                    revealed = false
                                    scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
                        }
                    )
                }
                .graphicsLayer { translationX = offset.value }
        ) {
            content()
            // While held open, taps on the card only close the reveal instead of
            // activating the content underneath.
            if (revealed) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .pointerInput(resetKey) {
                            detectTapGestures { closeRow() }
                        }
                )
            }
        }
    }
}
