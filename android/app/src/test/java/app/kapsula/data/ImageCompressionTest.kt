package app.kapsula.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageCompressionTest {

    @Test
    fun doesNotUpscaleImagesWithinMaxDimension() {
        assertEquals(1600 to 1200, computeScaledDimensions(1600, 1200))
        assertEquals(2048 to 1536, computeScaledDimensions(2048, 1536))
        assertEquals(1080 to 2048, computeScaledDimensions(1080, 2048))
    }

    @Test
    fun scalesLandscapeAndPortraitToMax2048OnLongestSide() {
        assertEquals(2048 to 1536, computeScaledDimensions(4000, 3000))
        assertEquals(1536 to 2048, computeScaledDimensions(3000, 4000))
        assertEquals(2048 to 2048, computeScaledDimensions(3500, 3500))
    }

    @Test
    fun qualityScheduleStepsFrom85DownTo70() {
        assertEquals(listOf(85, 80, 75, 70), jpegQualitySchedule())
    }

    @Test
    fun stopsAtFirstQualityWithin2MbBudget() {
        val tried = mutableListOf<Int>()
        val result = compressWithQualitySteps(maxBytes = 1000) { quality ->
            tried.add(quality)
            when (quality) {
                85 -> ByteArray(1500)
                80 -> ByteArray(1200)
                75 -> ByteArray(900)
                else -> ByteArray(700)
            }
        }
        assertEquals(listOf(85, 80, 75), tried)
        assertEquals(900, result.size)
    }

    @Test
    fun returnsQuality70EvenIfStillAboveBudget() {
        val tried = mutableListOf<Int>()
        val result = compressWithQualitySteps(maxBytes = 500) { quality ->
            tried.add(quality)
            ByteArray(800 + quality)
        }
        assertEquals(listOf(85, 80, 75, 70), tried)
        assertEquals(870, result.size)
    }
}
