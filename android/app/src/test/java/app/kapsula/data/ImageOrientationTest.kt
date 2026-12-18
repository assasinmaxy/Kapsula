package app.kapsula.data

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageOrientationTest {

    @Test
    fun mapsAllExifOrientationsToDegreesAndFlips() {
        assertEquals(
            ImageTransform(degrees = 0, flipX = false, flipY = false),
            resolveImageTransform(ExifInterface.ORIENTATION_NORMAL)
        )
        assertEquals(
            ImageTransform(degrees = 0, flipX = true, flipY = false),
            resolveImageTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)
        )
        assertEquals(
            ImageTransform(degrees = 180, flipX = false, flipY = false),
            resolveImageTransform(ExifInterface.ORIENTATION_ROTATE_180)
        )
        assertEquals(
            ImageTransform(degrees = 0, flipX = false, flipY = true),
            resolveImageTransform(ExifInterface.ORIENTATION_FLIP_VERTICAL)
        )
        assertEquals(
            ImageTransform(degrees = 90, flipX = true, flipY = false),
            resolveImageTransform(ExifInterface.ORIENTATION_TRANSPOSE)
        )
        assertEquals(
            ImageTransform(degrees = 90, flipX = false, flipY = false),
            resolveImageTransform(ExifInterface.ORIENTATION_ROTATE_90)
        )
        assertEquals(
            ImageTransform(degrees = 270, flipX = true, flipY = false),
            resolveImageTransform(ExifInterface.ORIENTATION_TRANSVERSE)
        )
        assertEquals(
            ImageTransform(degrees = 270, flipX = false, flipY = false),
            resolveImageTransform(ExifInterface.ORIENTATION_ROTATE_270)
        )
    }

    @Test
    fun undefinedAndUnknownOrientationsAreIdentity() {
        val undefined = resolveImageTransform(ExifInterface.ORIENTATION_UNDEFINED)
        assertEquals(ImageTransform(degrees = 0, flipX = false, flipY = false), undefined)
        assertTrue(undefined.isIdentity)

        val unknown = resolveImageTransform(99)
        assertEquals(ImageTransform(degrees = 0, flipX = false, flipY = false), unknown)
        assertTrue(unknown.isIdentity)
    }

    @Test
    fun swapsDimensionsFor90And270DegreeOrientationsOnly() {
        val width = 4000
        val height = 3000

        // 90 / 270 rotations swap width and height
        assertEquals(3000 to 4000, orientedDimensions(width, height, ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(3000 to 4000, orientedDimensions(width, height, ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(3000 to 4000, orientedDimensions(width, height, ExifInterface.ORIENTATION_TRANSPOSE))
        assertEquals(3000 to 4000, orientedDimensions(width, height, ExifInterface.ORIENTATION_TRANSVERSE))
        assertTrue(resolveImageTransform(ExifInterface.ORIENTATION_ROTATE_90).swapsDimensions)
        assertTrue(resolveImageTransform(ExifInterface.ORIENTATION_ROTATE_270).swapsDimensions)

        // 0 / 180 orientations preserve width and height
        assertEquals(4000 to 3000, orientedDimensions(width, height, ExifInterface.ORIENTATION_NORMAL))
        assertEquals(4000 to 3000, orientedDimensions(width, height, ExifInterface.ORIENTATION_UNDEFINED))
        assertEquals(4000 to 3000, orientedDimensions(width, height, ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
        assertEquals(4000 to 3000, orientedDimensions(width, height, ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(4000 to 3000, orientedDimensions(width, height, ExifInterface.ORIENTATION_FLIP_VERTICAL))
        assertFalse(resolveImageTransform(ExifInterface.ORIENTATION_NORMAL).swapsDimensions)
        assertFalse(resolveImageTransform(ExifInterface.ORIENTATION_ROTATE_180).swapsDimensions)
    }
}
