package app.kapsula.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
/** Soft brick red for the "delete" zone. */
private val DeleteZoneColor = Color(0xFFF2C6BE)
private val DeleteZoneContent = Color(0xFF6B1F17)

/**
 * Horizontal swipe container. A short left swipe reveals an amber zone that toggles
 * favorite; dragging further reveals a brick-red zone that deletes. The row snaps
 * back after releasing, so an accidental drag never removes anything.
 */
@Composable
fun SwipeRevealRow(
    allowFavorite: Boolean,
    isFavorite: Boolean,
    onAction: (SwipeAction) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val offset = remember { Animatable(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { rowSize = it }
    ) {
        // Revealed zone strip, drawn behind the sliding card.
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
                        .background(DeleteZoneColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = DeleteZoneContent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(SwipeMetrics.FAVORITE_ZONE_FRACTION)
                        .fillMaxHeight()
                        .background(FavoriteZoneColor),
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
                        .background(DeleteZoneColor),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = DeleteZoneContent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(allowFavorite, rowSize.width) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val limit = SwipeMetrics.maxSwipePx(size.width.toFloat(), allowFavorite)
                            val next = (offset.value + dragAmount).coerceIn(-limit, 0f)
                            scope.launch { offset.snapTo(next) }
                        },
                        onDragEnd = {
                            val action = SwipeMetrics.resolveAction(offset.value, size.width.toFloat(), allowFavorite)
                            scope.launch {
                                offset.animateTo(0f, tween(durationMillis = 180))
                            }
                            if (action != SwipeAction.NONE) onAction(action)
                        },
                        onDragCancel = {
                            scope.launch { offset.animateTo(0f, tween(durationMillis = 180)) }
                        }
                    )
                }
                .graphicsLayer { translationX = offset.value }
        ) {
            content()
        }
    }
}
