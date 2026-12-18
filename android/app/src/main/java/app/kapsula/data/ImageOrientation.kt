package app.kapsula.data

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream

data class ImageTransform(
    val degrees: Int,
    val flipX: Boolean,
    val flipY: Boolean
) {
    val isIdentity: Boolean
        get() = degrees == 0 && !flipX && !flipY

    val swapsDimensions: Boolean
        get() = degrees == 90 || degrees == 270
}

fun resolveImageTransform(exifOrientation: Int): ImageTransform = when (exifOrientation) {
    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ImageTransform(degrees = 0, flipX = true, flipY = false)
    ExifInterface.ORIENTATION_ROTATE_180 -> ImageTransform(degrees = 180, flipX = false, flipY = false)
    ExifInterface.ORIENTATION_FLIP_VERTICAL -> ImageTransform(degrees = 0, flipX = false, flipY = true)
    ExifInterface.ORIENTATION_TRANSPOSE -> ImageTransform(degrees = 90, flipX = true, flipY = false)
    ExifInterface.ORIENTATION_ROTATE_90 -> ImageTransform(degrees = 90, flipX = false, flipY = false)
    ExifInterface.ORIENTATION_TRANSVERSE -> ImageTransform(degrees = 270, flipX = true, flipY = false)
    ExifInterface.ORIENTATION_ROTATE_270 -> ImageTransform(degrees = 270, flipX = false, flipY = false)
    ExifInterface.ORIENTATION_NORMAL,
    ExifInterface.ORIENTATION_UNDEFINED -> ImageTransform(degrees = 0, flipX = false, flipY = false)
    else -> ImageTransform(degrees = 0, flipX = false, flipY = false)
}

fun orientedDimensions(width: Int, height: Int, exifOrientation: Int): Pair<Int, Int> {
    val transform = resolveImageTransform(exifOrientation)
    return if (transform.swapsDimensions) height to width else width to height
}

fun readExifOrientation(rawBytes: ByteArray): Int {
    return try {
        val exif = ExifInterface(ByteArrayInputStream(rawBytes))
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: Throwable) {
        ExifInterface.ORIENTATION_NORMAL
    }
}

fun applyImageOrientation(bitmap: Bitmap, exifOrientation: Int): Bitmap {
    val transform = resolveImageTransform(exifOrientation)
    if (transform.isIdentity) return bitmap

    val matrix = Matrix().apply {
        if (transform.degrees != 0) {
            postRotate(transform.degrees.toFloat())
        }
        if (transform.flipX || transform.flipY) {
            postScale(
                if (transform.flipX) -1f else 1f,
                if (transform.flipY) -1f else 1f
            )
        }
    }

    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}
