package app.kapsula.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomPanTest {

    private val viewport = IntSize(1000, 2000)
    private val center = Offset(500f, 1000f)

    @Test
    fun zoomAtViewportCentreKeepsCentreFixed() {
        val next = zoomPan(Offset.Zero, 1f, 2f, center, Offset.Zero, viewport)
        assertEquals(Offset.Zero, next)
    }

    @Test
    fun zoomingAroundAPointKeepsThatContentPointUnderTheFingers() {
        // Pinch centred at (700, 1000): 200px right of the viewport centre.
        val centroid = Offset(700f, 1000f)
        val next = zoomPan(Offset.Zero, 1f, 2f, centroid, Offset.Zero, viewport)
        // The content point that was 200px right of centre must stay under the fingers:
        // screen = center + (content - center) * zoom + offset  =>  700 = 500 + 200*2 + offset.x
        assertEquals(-200f, next.x, 0.01f)
        assertEquals(0f, next.y, 0.01f)

        // Verify the mapping: content point (200px from centre at zoom 1) now appears at 700px.
        val contentX = 200f
        val screenX = center.x + contentX * 2f + next.x
        assertEquals(700f, screenX, 0.01f)
    }

    @Test
    fun furtherZoomAtSamePointKeepsItStable() {
        val centroid = Offset(300f, 1200f)
        val first = zoomPan(Offset.Zero, 1f, 2f, centroid, Offset.Zero, viewport)
        val second = zoomPan(first, 2f, 4f, centroid, Offset.Zero, viewport)
        // Content under the centroid before second zoom: (centroid - center - offset) / zoom
        val contentBefore = Offset(
            (centroid.x - center.x - first.x) / 2f,
            (centroid.y - center.y - first.y) / 2f
        )
        val screenAfter = Offset(
            center.x + contentBefore.x * 4f + second.x,
            center.y + contentBefore.y * 4f + second.y
        )
        assertEquals(centroid.x, screenAfter.x, 0.05f)
        assertEquals(centroid.y, screenAfter.y, 0.05f)
    }

    @Test
    fun zoomingBackToOneResetsPan() {
        val moved = zoomPan(Offset(-200f, 50f), 2f, 1f, center, Offset.Zero, viewport)
        assertEquals(Offset.Zero, moved)
    }

    @Test
    fun panIsAppliedAndClampedToImageBounds() {
        val panned = zoomPan(Offset.Zero, 2f, 2f, center, Offset(100f, 0f), viewport)
        assertEquals(100f, panned.x, 0.01f)

        // At 2x the horizontal limit is (1000 * (2-1))/2 = 500px.
        val clamped = zoomPan(Offset.Zero, 2f, 2f, center, Offset(5000f, 0f), viewport)
        assertEquals(500f, clamped.x, 0.01f)
        assertTrue(clamped.y == 0f)
    }
}
